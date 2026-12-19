#!/usr/bin/env python3
"""Package known .class files against the unchanged 0.14.6 game mod for review."""
from pathlib import Path
import argparse, copy, hashlib, zipfile

ALLOWED = frozenset('''
me/copimine/client/ArtistTentacleRig$Bone
me/copimine/client/ArtistTentacleRig$Clip
me/copimine/client/ArtistTentacleRig$Corner
me/copimine/client/ArtistTentacleRig$Rig
me/copimine/client/ArtistTentacleRig$Sink
me/copimine/client/ArtistTentacleRig
me/copimine/client/SealBodySweepClient
me/copimine/client/SealTentacleStrikeClient$Lease
me/copimine/client/SealTentacleStrikeClient$Mark
me/copimine/client/SealTentacleStrikeClient
me/copimine/fabric/SealBodySweepFrame
me/copimine/fabric/SealBodySweepPose
me/copimine/fabric/SealTentacleStrikePose$Box
me/copimine/fabric/SealTentacleStrikePose$Joint
me/copimine/fabric/SealTentacleStrikePose$Sweep
me/copimine/fabric/SealTentacleStrikePose
me/copimine/fabric/SealTentacleStrikeWire
me/copimine/fabric/event/SealBodySweepController$Lease
me/copimine/fabric/event/SealBodySweepController
me/copimine/fabric/event/mixin/SealTentacleStrikeSlotMixin
'''.split())

def digest(path):
    with Path(path).open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    for arg in ('base','classes','output'): parser.add_argument(arg,type=Path)
    args=parser.parse_args()
    sha='54428400a23e517804e04cc7ac53fc70dc575b42fa4b480e30a3e469f0baa309'
    if digest(args.base)!=sha: raise ValueError('wrong official base digest')
    if args.output.exists(): raise ValueError('refusing to overwrite an artifact')
    expected={n+'.class' for n in ALLOWED}
    patch={p.relative_to(args.classes).as_posix():p.read_bytes() for p in args.classes.rglob('*.class')}
    if set(patch)!=expected: raise ValueError((expected-set(patch),set(patch)-expected))
    with zipfile.ZipFile(args.base) as prior:
        names=prior.namelist()
        if len(set(names))!=len(names): raise ValueError('duplicated base ZIP entries')
        with zipfile.ZipFile(args.output,'x',compression=zipfile.ZIP_DEFLATED) as out:
            for i in prior.infolist():
                out.writestr(copy.copy(i),patch.get(i.filename,prior.read(i)))
            for name in sorted(patch.keys()-set(names)):
                info=zipfile.ZipInfo(name,(1980,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED
                out.writestr(info,patch[name])
        with zipfile.ZipFile(args.output) as result:
            if result.testzip() is not None or len(result.namelist())!=len(set(result.namelist())): raise ValueError('invalid overlay container')
            changed={name for name in result.namelist() if name not in names or result.read(name)!=prior.read(name)}
            if not changed <= expected or any(result.read(n)!=patch[n] for n in patch): raise ValueError('invalid overlay payload')
    print(f'BODY_LAYER_PASS paths={len(changed)} digest={digest(args.output)}')
    for path in sorted(changed): print(path)
if __name__=='__main__': main()
