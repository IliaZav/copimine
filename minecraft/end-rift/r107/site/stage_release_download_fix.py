"""Create a separate review overlay for the registered release-file resolver.
Does not read production credentials, modify a live site, or perform a service restart.
"""
from pathlib import Path
import argparse, ast, hashlib, json
SRC=Path(__file__).resolve().parent
def sha(x):return hashlib.sha256(x).hexdigest()
def patch(launcher,domain,upgrade=False):
 start=launcher.index('@router.api_route("/files/{kind}/{filename}", methods=["GET", "HEAD"])')
 end=launcher.index('@router.get("/bans")',start)
 route='''@router.api_route("/files/{kind}/{filename}", methods=["GET", "HEAD"])
def launcher_file_download(kind: str, filename: str, request: Request):
    if kind not in VALID_KINDS or not SAFE_FILENAME_RE.fullmatch(filename):
        fail(404, "not_found", "Файл релиза не найден.")
    from .release_file_108 import resolve_release
    with request.app.state.database.transaction() as db:
        row=db.execute("SELECT kind,filename,sha256,storage_path FROM cm_launcher_releases WHERE kind=%s AND filename=%s ORDER BY is_active DESC,created_s DESC,id DESC LIMIT 1",(kind,filename)).fetchone()
    try:
        target, actual_sha=resolve_release(_releases_root(),kind,filename,row)
    except (OSError,ValueError,TypeError,KeyError):
        fail(404, "not_found", "Файл релиза не найден.")
    headers={"Cache-Control":"no-cache", "X-Content-Type-Options":"nosniff", "ETag":'"'+actual_sha+'"'}
    return FileResponse(target,filename=filename,media_type="application/octet-stream",headers=headers)


'''
 launcher=launcher[:start]+route+launcher[end:]
 if upgrade:
  needle='or version != "2.0.16":'
  if launcher.count(needle)!=1:raise ValueError("Unexpected launch-version baseline")
  launcher=launcher.replace(needle,'or version != "2.0.17":',1)
 # The old installer alias can be a different binary. The public primary download
 # should point to the manifest's actual active file rather than falsely promising its hash.
 a=domain.index('        setup_path = _releases_root() / "launcher" / "CopimineSetup-x64.exe"')
 b=domain.index('        config["launcherPortableUrl"] = portable_url',a)
 domain=domain[:a]+'        config["launcherUrl"] = portable_url\n'+domain[b:]
 ast.parse(launcher);ast.parse(domain);return launcher,domain
def main():
 ap=argparse.ArgumentParser();ap.add_argument("--baseline",type=Path,required=True);ap.add_argument("--output",type=Path,required=True);ap.add_argument("--upgrade-217",action="store_true");a=ap.parse_args()
 before={r:(a.baseline/r).read_bytes() for r in ("backend/launcher.py","backend/domain.py")}
 final=patch(*[x.decode("utf-8") for x in before.values()],upgrade=a.upgrade_217)
 rendered={k:v.encode("utf-8") for k,v in zip(before,final)}
 rendered["backend/release_file_108.py"]=(SRC/"release_file_108.py").read_bytes()
 a.output.mkdir(exist_ok=False)
 manifest={}
 for k,b in rendered.items():
  p=a.output/k;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b);manifest[k]={"before":sha(before[k]) if k in before else None,"after":sha(b)}
 (a.output/"REVIEWED-SHA256.json").write_text(json.dumps(manifest,indent=2))
if __name__=="__main__":main()
