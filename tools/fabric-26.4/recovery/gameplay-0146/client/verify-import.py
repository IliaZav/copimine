import hashlib, json, pathlib, sys, zipfile
original, jar, output=map(pathlib.Path,sys.argv[1:])
read=lambda p: json.loads(p.read_bytes())
src=read(original/'kagune.bbmodel')
with zipfile.ZipFile(jar) as z:
    out=json.loads(z.read('assets/copimine/scene/seal_grip_kagune.json'))
    assert z.read('assets/copimineclient/textures/entity/end_rift_tentacle_hd.png') == (original/'skins/kagune_texture.png').read_bytes()
el={a['uuid']:a for a in src['elements']}
gr={a['uuid']:a for a in src['groups']}
assert len(el)==len(out['elements'])==len(gr)==len(out['groups'])==6
owners={}; parents={}
def visit(group,parent):
    name=gr[group['uuid']]['name'];parents[name]=parent
    for ch in group.get('children',[]):
        if type(ch)==str: owners[ch]=name
        else: visit(ch,name)
for g in src['outliner']: visit(g,None)
for e in out['elements']:
    s=el[e['uuid']]
    for key in ('from','to','origin','rotation'):
        assert e[key]==s.get(key,[0,0,0]),(key,e['uuid'])
    assert owners[e['uuid']]==e['bone']
    assert set(e['faces'])==set(s['faces'])
    for k,f in e['faces'].items():
        assert f['uv']==s['faces'][k]['uv'] and f['rotation']==s['faces'][k].get('rotation',0)
for g in out['groups']:
    assert g['name']==gr[g['uuid']]['name'] and g['origin']==gr[g['uuid']]['origin']
    assert g['rotation']==gr[g['uuid']]['rotation'] and g['parent']==parents[g['name']]
assert list(src['resolution'].values())==out['texture']['uv_size']
clips={}
for p in sorted((original/'animations').glob('*.json')):
    for name,val in read(p)['animations'].items():
        assert name not in clips and set(val['bones']).issubset({a['name'] for a in gr.values()})
        clips[name]=val
assert set(clips)=={a['name'] for a in src['animations']} and len(clips)==12
output.write_text(json.dumps({'artist':'kagune.rar','bone_order':[g['name'] for g in out['groups']],
                'animations':clips},separators=(',',':'),sort_keys=True)+'\n')
print('ARTIST_IMPORT_IDENTITY_PASS source_cube_geometry=6 hierarchy=6 face_uv=36 byte_identical_png=true clip_source=12')
print('ARTIST_CLIPS_SHA256',hashlib.sha256(output.read_bytes()).hexdigest())
