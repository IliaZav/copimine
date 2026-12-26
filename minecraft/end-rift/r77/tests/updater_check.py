from pathlib import Path
import os,json,sys,hashlib,shutil,httpx
from copimine_launcher.api_client import CopimineApiClient
from copimine_launcher.updater import ModUpdater,sha256_file
target=Path("isolated-r75")
mods=target/'mods'
mods.mkdir(parents=True,exist_ok=True)
api=CopimineApiClient(transport=httpx.HTTPTransport(local_address=os.getenv('COPIMINE_SOURCE_IP'),retries=2))
updater=ModUpdater(api)
old=json.loads(Path('release75/previous.json').read_text(encoding="utf-8"))
m=api.get_manifest()
new_sha=sha256_file(Path('CopiMine-R75.jar'))
assert m['mod']['sha256']==new_sha
assert all(m[k]['sha256']==old[k]['sha256'] for k in ('voicechat','launcher'))
oldfile=mods/old['mod']['file']
shutil.copy(Path('CopiMine-R74.jar'),oldfile)
assert sha256_file(oldfile)==old['mod']['sha256']
marker=mods/'keep.txt'
marker.write_text('keep')
first=updater.check_and_apply(m,target)
second=updater.check_and_apply(m,target)
assert first['ok'] and second['ok'] and not second['modsUpdated'] and not oldfile.exists()
assert marker.read_text()=='keep'
assert all(sha256_file(mods/m[k]['file'])==m[k]['sha256'] for k in ('voicechat','mod'))
print(json.dumps(dict(first=first['modsUpdated'],second=second['modsUpdated'],verifiedSHA=new_sha,markerPreserved=True,oldRemoved=True,voiceVerified=True)))
