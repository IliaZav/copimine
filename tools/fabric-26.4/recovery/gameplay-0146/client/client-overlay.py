import json,os,pathlib,sys,zipfile
root=pathlib.Path(__file__).parent
before,after=map(pathlib.Path,sys.argv[1:])
assert before!=after
classes=pathlib.Path(os.environ.get('COPIMINE_LAYER_CLASSES',root/'classes'))
updates={}
for f in (classes/'me/copimine/client').rglob('*.class'):
 if f.stem.split('$')[0] in ('ArtistTentacleRig','KaguneArtistClips','LastSealLimbRender','SealTentacleStrikeClient','LastSealLimbClockMixin'):
  updates[f.relative_to(classes).as_posix()]=f.read_bytes()
for f in (root/'resources').rglob('*'):
 if f.is_file(): updates[f.relative_to(root/'resources').as_posix()]=f.read_bytes()
with zipfile.ZipFile(before) as zin,zipfile.ZipFile(after,'w',compression=zipfile.ZIP_DEFLATED) as zout:
 mod=json.loads(zin.read('fabric.mod.json'))
 assert 'me.copimine.fabric.SealTentacleStrikeWire' in mod['entrypoints']['main']
 if 'me.copimine.client.SealTentacleStrikeClient' not in mod['entrypoints']['client']:
    mod['entrypoints']['client'].append('me.copimine.client.SealTentacleStrikeClient')
 updates['fabric.mod.json']=(json.dumps(mod,indent=2,ensure_ascii=False)+'\n').encode()
 for item in zin.infolist():
  zout.writestr(item,updates.pop(item.filename,None) or zin.read(item))
 for name,data in sorted(updates.items()):
  item=zipfile.ZipInfo(name,(1980,1,1,0,0,0));item.compress_type=zipfile.ZIP_DEFLATED
  zout.writestr(item,data)
