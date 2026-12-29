"""Resolve only exact registered launcher artifacts, plus the single legacy setup alias."""
from functools import lru_cache
import hashlib
from pathlib import Path
import re, stat

KINDS={"launcher","mod","voicechat"}
NAME=re.compile(r"[A-Za-z0-9._+-]{1,160}")
SHA=re.compile(r"[0-9a-f]{64}")
LEGACY_SETUP="CopimineSetup-x64.exe"

def _identity(p):
    s=p.lstat()
    if not stat.S_ISREG(s.st_mode):raise ValueError("not a regular file")
    return (s.st_dev,s.st_ino,s.st_size,s.st_mtime_ns,s.st_ctime_ns)

@lru_cache(maxsize=64)
def _hash_checked(path, identity):
    # Trusted release storage is immutable by SHA and written atomically by the uploader.
    # Cache only observations of exact file identity, not of its name alone.
    p=Path(path)
    if _identity(p)!=identity:raise ValueError("file changed")
    with p.open("rb") as f:actual=hashlib.file_digest(f,"sha256").hexdigest()
    if _identity(p)!=identity:raise ValueError("file changed")
    return actual

def resolve_release(root,kind,filename,row):
    if kind not in KINDS or not isinstance(filename,str) or not NAME.fullmatch(filename) or filename in {".",".."}:raise ValueError("invalid name")
    root=Path(root).resolve(strict=True)
    raw_dir=root/kind
    if raw_dir.is_symlink():raise ValueError("unexpected storage symlink")
    folder=raw_dir.resolve(strict=True)
    if folder.parent!=root:raise ValueError("invalid storage")
    if row is None:
        if kind!="launcher" or filename!=LEGACY_SETUP:raise ValueError("unregistered release")
        target=folder/filename;expected=None
    else:
        expected=str(row["sha256"] or "").lower()
        if not SHA.fullmatch(expected) or row["filename"]!=filename or row["kind"]!=kind:raise ValueError("wrong release row")
        target=Path(row["storage_path"])
        if not target.is_absolute() or target.parent!=folder:raise ValueError("storage outside release kind")
        if target.name not in {filename,expected[:12]+"-"+filename}:raise ValueError("unexpected storage basename")
    if target.is_symlink() or target.resolve(strict=True).parent!=folder:raise ValueError("unsafe target")
    ident=_identity(target)
    actual=_hash_checked(str(target),ident)
    if expected is not None and actual!=expected:raise ValueError("release SHA mismatch")
    return target,actual
