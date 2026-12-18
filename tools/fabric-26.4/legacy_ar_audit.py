#!/usr/bin/env python3
"""Aggregate exact CopiMine item IDs without exporting NBT data.

Exit 0 only for complete coverage and zero legacy item instances. Exit 2 means
instances exist. Exit 3 means unknown coverage: never treat it as zero.
No item contents, identifiers, save paths, or positions are printed.
"""
from collections import Counter
import argparse
import os
from pathlib import Path, PurePosixPath
import re
import stat
import struct
import tarfile
import zlib

ITEM=b"copimine:ar_note"
MAX_NBT=64*1024*1024
MAX_REGION=256*1024*1024
MAX_COLLECTION=4_000_000
KINDS=("player","container","entity")
REGION=re.compile(r"r\.-?\d+\.-?\d+\.mca\Z")


class Unsupported(Exception):
    pass


def data_kind(name):
    parts=PurePosixPath(name).parts
    if not parts:return None
    base=parts[-1]
    parents=parts[:-1]
    if ("playerdata" in parents or any(a=="players" and b=="data" for a,b in zip(parents,parents[1:]))):
        if base.endswith(".dat_old") or base.endswith(".dat.bak"): return "historical"
        if base.endswith(".dat"):return "player"
        # Migration/reset copies may deliberately append a suffix to the vanilla
        # UUID.dat name. Try their NBT too rather than silently ignoring them.
        if re.fullmatch(r"[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}\.dat[.-][A-Za-z0-9_.-]+",base,re.I):
            return "player_supplemental"
        return "unsupported"
    if base.endswith((".mca",".mcr",".mcc")):
        if parents and parents[-1]=="poi" and base.endswith(".mca"):return "metadata"
        if not REGION.fullmatch(base):return "unsupported"
        if parents and parents[-1]=="entities":return "entity"
        if parents and parents[-1]=="region":return "container"
        return "unsupported"
    return None


def inflate(payload,mode):
    if mode==3:
        if len(payload)>MAX_NBT: raise Unsupported("nbt_limit")
        return payload
    if mode==4:raise Unsupported("lz4_requires_supported_reader")
    if mode not in (1,2):raise Unsupported("unknown_compression")
    try:
        zi=zlib.decompressobj(31 if mode==1 else 15)
        result=zi.decompress(payload,MAX_NBT+1)
        if len(result)>MAX_NBT or zi.unconsumed_tail:raise Unsupported("nbt_limit")
        if not zi.eof or zi.unused_data:raise Unsupported("compressed_stream")
        return result
    except zlib.error as ex:raise Unsupported("compressed_stream") from ex


class Reader:
    def __init__(self,data):
        self.data=memoryview(data)
        self.at=0
        self.limit=MAX_COLLECTION
        self.stacks=0
        self.units=0

    def take(self,n):
        if n<0 or self.at+n>len(self.data):raise Unsupported("nbt_bounds")
        out=self.data[self.at:self.at+n]
        self.at+=n
        return out

    def int(self,n,signed=False):
        return int.from_bytes(self.take(n),"big",signed=signed)

    def string(self):
        return self.take(self.int(2))

    def length(self):
        n=self.int(4,True)
        if not 0<=n<=MAX_COLLECTION:raise Unsupported("nbt_collection")
        return n

    def value(self,tag,depth):
        self.limit-=1
        if self.limit<0 or depth>128:raise Unsupported("nbt_complexity")
        if tag in (1,2,3,4,5,6):
            self.take((0,1,2,4,8,4,8)[tag])
        elif tag in (7,11,12):
            self.take(self.length()*{7:1,11:4,12:8}[tag])
        elif tag==8:self.string()
        elif tag==9:
            child,n=self.int(1),self.length()
            if child>12 or child==0 and n:raise Unsupported("list_tag")
            if child in (1,2,3,4,5,6):
                self.take(n*(0,1,2,4,8,4,8)[child])
            else:
                for _ in range(n):self.value(child,depth+1)
        elif tag==10:
            identity=None
            units=None
            count_seen=False
            while (child:=self.int(1)):
                field=self.string()
                if child==8 and field==b"id":
                    if identity is not None:raise Unsupported("multiple_ids")
                    identity=self.string()==ITEM
                elif field==b"count" or field==b"Count":
                    if count_seen:raise Unsupported("multiple_counts")
                    count_seen=True
                    if child in (1,2,3,4):
                        units=self.int((0,1,2,4,8)[child],True)
                    else:self.value(child,depth+1)
                else:self.value(child,depth+1)
            if identity:
                if count_seen and (units is None or units<1):raise Unsupported("invalid_ar_count")
                self.stacks+=1
                self.units+=1 if units is None else units
        else:raise Unsupported("unknown_nbt_tag")

    def read(self):
        if self.int(1)!=10:raise Unsupported("nbt_root")
        self.string()
        self.value(10,0)
        if self.at!=len(self.data):raise Unsupported("nbt_trailing")
        return self.stacks,self.units


def read_region(data):
    if len(data)<8192 or len(data)%4096:raise Unsupported("region_size")
    sectors={0,1}
    for i in range(0,4096,4):
        offset,span=struct.unpack_from(">I",data,i)[0]>>8,data[i+3]
        if offset==0 and span==0:continue
        if offset<2 or span<1 or (offset+span)*4096>len(data):raise Unsupported("region_sectors")
        if any(s in sectors for s in range(offset,offset+span)):raise Unsupported("region_overlap")
        sectors.update(range(offset,offset+span))
        begin=offset*4096
        length=struct.unpack_from(">I",data,begin)[0]
        if not 2<=length<=span*4096-4:raise Unsupported("region_chunk_size")
        mode=data[begin+4]
        if mode&128:raise Unsupported("external_chunk")
        yield Reader(inflate(memoryview(data)[begin+5:begin+4+length],mode)).read()


class Audit:
    def __init__(self):
        self.files=Counter()
        self.decoded=Counter()
        self.stacks=Counter()
        self.units=Counter()
        self.skips=Counter()
        self.bad=Counter()

    def file(self,kind,stream):
        self.files[kind]+=1
        lim=MAX_NBT if kind=="player" else MAX_REGION
        data=stream.read(lim+1)
        if len(data)>lim:raise Unsupported("file_limit")
        if kind=="player":
            if data.startswith(b"\x1f\x8b"):data=inflate(data,1)
            elif data.startswith(b"\x78"):data=inflate(data,2)
            records=[Reader(data).read()]
        else:records=read_region(data)
        for stacks,units in records:
            self.decoded[kind]+=1
            self.stacks[kind]+=stacks
            self.units[kind]+=units

    def archive(self,path):
        seen=set()
        try:
            with tarfile.open(path,"r|*") as archive:
                for member in archive:
                    p=PurePosixPath(member.name)
                    if p.is_absolute() or ".." in p.parts:
                        self.bad["unsafe_archive_path"]+=1
                        continue
                    if member.issym() or member.islnk():
                        self.bad["archive_link"]+=1
                        continue
                    if member.isdir():continue
                    kind=data_kind(member.name)
                    if kind in (*KINDS,"player_supplemental"):
                        if not member.isfile() or p in seen:
                            self.bad["nonregular_or_duplicate"]+=1
                            continue
                        seen.add(p)
                        if kind=="player_supplemental":
                            self.skips["scanned_supplemental_player"]+=1
                            kind="player"
                        try:
                            with archive.extractfile(member) as f:self.file(kind,f)
                        except Unsupported as ex:self.bad[str(ex)]+=1
                        except (OSError,ValueError,TypeError):self.bad["archive_member_io"]+=1
                    elif kind=="unsupported":self.bad["unsupported_inventory_file"]+=1
                    elif kind:self.skips[kind]+=1
        except (tarfile.TarError,OSError,EOFError):
            self.bad["archive_io"]+=1

    def walk(self,path):
        def error(_):self.bad["world_walk_io"]+=1
        if path.is_symlink() or not path.is_dir():raise Unsupported("world_root_missing_or_link")
        result={}
        for directory,dirs,files in os.walk(path,followlinks=False,onerror=error):
            for d in list(dirs):
                if (Path(directory)/d).is_symlink():
                    self.bad["world_link"]+=1
                    dirs.remove(d)
            for name in files:
                f=Path(directory)/name
                kind=data_kind(f.relative_to(path).as_posix())
                try:
                    st=f.lstat()
                    if stat.S_ISLNK(st.st_mode):self.bad["world_link"]+=1
                    elif kind in (*KINDS,"player_supplemental"):
                        if kind=="player_supplemental":
                            self.skips["scanned_supplemental_player"]+=1
                            kind="player"
                        if not stat.S_ISREG(st.st_mode):self.bad["world_nonregular"]+=1
                        else:result[f]=(kind,st.st_dev,st.st_ino,st.st_size,st.st_mtime_ns,st.st_ctime_ns)
                    elif kind=="unsupported":self.bad["unsupported_inventory_file"]+=1
                    elif kind:self.skips[kind]+=1
                except OSError:self.bad["world_stat_io"]+=1
        return result

    def world(self,path):
        before=self.walk(path)
        for f,(kind,*snap) in before.items():
            try:
                fd=os.open(f,os.O_RDONLY|os.O_NOFOLLOW)
                with os.fdopen(fd,"rb") as stream:
                    st=os.fstat(stream.fileno())
                    if [st.st_dev,st.st_ino,st.st_size,st.st_mtime_ns,st.st_ctime_ns]!=snap:
                        self.bad["saved_files_changed"]+=1
                        continue
                    self.file(kind,stream)
            except Unsupported as ex:self.bad[str(ex)]+=1
            except OSError:self.bad["world_member_io"]+=1
        skipped=self.skips.copy()
        after=self.walk(path)
        self.skips=skipped
        if before!=after:self.bad["saved_files_changed"]+=1


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    source=parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--archive",type=Path)
    source.add_argument("--world",type=Path)
    opt=parser.parse_args()
    audit=Audit()
    try:
        if opt.archive:
            if opt.archive.is_symlink():raise Unsupported("archive_link")
            audit.archive(opt.archive)
        else:audit.world(opt.world)
    except Unsupported as ex:audit.bad[str(ex)]+=1
    except (OSError,ValueError):audit.bad["input_error"]+=1
    for kind in KINDS:
        print(kind,"files",audit.files[kind],"records",audit.decoded[kind],
                "ar_stacks",audit.stacks[kind],"ar_units",audit.units[kind])
        if audit.decoded[kind]==0:audit.bad["coverage_missing_"+kind]+=1
    print("ignored_historical_player_backups",audit.skips["historical"],
          "ignored_poi_indexes",audit.skips["metadata"],
          "scanned_supplemental_player",audit.skips["scanned_supplemental_player"])
    for kind,n in sorted(audit.bad.items()):print("gap",kind,n)
    state="INCOMPLETE" if audit.bad else "PRESENT" if sum(audit.stacks.values()) else "ZERO"
    print("aggregate",state)
    return 3 if audit.bad else 2 if sum(audit.stacks.values()) else 0


if __name__=="__main__":
    raise SystemExit(main())
