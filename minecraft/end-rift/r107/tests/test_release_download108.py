"""File resolver contracts, synthetic release directory only."""
from pathlib import Path
import hashlib,importlib.util
import pytest
ROOT=Path(__file__).resolve().parents[1]
def imp(name):
 spec=importlib.util.spec_from_file_location(name,ROOT/"site"/(name+".py"))
 mod=importlib.util.module_from_spec(spec);spec.loader.exec_module(mod);return mod
r=imp("release_file_108")
def make(tmp_path,hashed=True):
 root=tmp_path;folder=root/"mod";folder.mkdir()
 body=b"reviewed artifact";sha=hashlib.sha256(body).hexdigest();name="CopiMine-fixture.jar"
 target=folder/((sha[:12]+"-" if hashed else "")+name)
 target.write_bytes(body)
 row={"kind":"mod","filename":name,"sha256":sha,"storage_path":str(target)}
 return root,target,row
@pytest.mark.parametrize("hashed",[False,True])
def test_registered(tmp_path,hashed):
 root,p,row=make(tmp_path,hashed)
 assert r.resolve_release(root,"mod",row["filename"],row)==(p,row["sha256"])
@pytest.mark.parametrize("kind,name", [("mod","../escape"),("misc","safe.jar"),("mod",".."),("mod","unregistered.jar")])
def test_invalid(tmp_path,kind,name):
 root,p,row=make(tmp_path)
 with pytest.raises((ValueError,OSError)):r.resolve_release(root,kind,name,None)
def test_no_arbitrary_other_file(tmp_path):
 root,p,row=make(tmp_path)
 other=root/"outside.jar";other.write_bytes(p.read_bytes())
 with pytest.raises(ValueError):r.resolve_release(root,"mod",row["filename"],{**row,"storage_path":str(other)})
def test_mismatched_sha_and_mutation(tmp_path):
 root,p,row=make(tmp_path)
 assert r.resolve_release(root,"mod",row["filename"],row)[0]==p
 p.write_bytes(b"tampered contents")
 with pytest.raises(ValueError):r.resolve_release(root,"mod",row["filename"],row)
def test_legacy_setup_truthful_sha(tmp_path):
 p=tmp_path/"launcher"/r.LEGACY_SETUP;p.parent.mkdir();p.write_bytes(b"old legacy installer")
 assert r.resolve_release(tmp_path,"launcher",r.LEGACY_SETUP,None)==(p,hashlib.sha256(p.read_bytes()).hexdigest())
def test_symlink_rejected(tmp_path):
 root,p,row=make(tmp_path)
 original=root/"other.jar";p.rename(original)
 try:p.symlink_to(original)
 except OSError:pytest.skip("filesystem does not permit creating symlinks")
 with pytest.raises(ValueError):r.resolve_release(root,"mod",row["filename"],row)
def test_noncanonical_basename(tmp_path):
 root,p,row=make(tmp_path)
 other=p.parent/"unregistered.bin";other.write_bytes(p.read_bytes())
 with pytest.raises(ValueError):r.resolve_release(root,"mod",row["filename"],{**row,"storage_path":str(other)})
def test_patch_prioritizes_active_registry():
 stage=imp("stage_release_download_fix")
 l="""@router.api_route("/files/{kind}/{filename}", methods=["GET", "HEAD"])
def legacy():pass
@router.get("/bans")
def rest(): pass
"""
 d="""def homepage():
        setup_path = _releases_root() / "launcher" / "CopimineSetup-x64.exe"
        config["launcherUrl"] = alias
        config["launcherPortableUrl"] = portable_url
"""
 a,b=stage.patch(l,d)
 assert "ORDER BY is_active DESC" in a and "resolve_release" in a
 assert 'config["launcherUrl"] = portable_url' in b and "setup_path" not in b

def test_upgrade217_is_strict():
 stage=imp("stage_release_download_fix")
 l='''def launcher_play(version):
    if version != "2.0.16": return False
    return True
@router.api_route("/files/{kind}/{filename}", methods=["GET", "HEAD"])
def legacy():pass
@router.get("/bans")
def rest(): pass
'''
 # Match production expression (version AND validation fields) exactly.
 l=l.replace('if version !=','if False or version !=')
 d='''def homepage():
        setup_path = _releases_root() / "launcher" / "CopimineSetup-x64.exe"
        config["launcherUrl"] = alias
        config["launcherPortableUrl"] = portable_url
'''
 a,b=stage.patch(l,d,upgrade=True)
 assert 'or version != "2.0.17":' in a and 'or version != "2.0.16":' not in a
 with pytest.raises(ValueError):stage.patch(l.replace("2.0.16","2.0.18"),d,upgrade=True)
