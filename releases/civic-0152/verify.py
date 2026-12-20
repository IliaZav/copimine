"""Check the packed registry, resources and overlays against the previous JAR."""
import sys, zipfile, re, json, struct
from pathlib import Path
src=Path(__file__).resolve().parents[2]/'tools/fabric-26.4/recovery/player-services-0143/src/me/copimine/fabric/artifacts/Artifacts.java'
entries=re.findall(r'register\("([a-z0-9_]+)","([^"]+)",Ability\.([A-Z]+),(\d+),"([^"]+)"\);',src.read_text('utf8'))
assert len({row[0] for row in entries})==len(entries)==43
with zipfile.ZipFile(sys.argv[1]) as old, zipfile.ZipFile(sys.argv[2]) as jar:
    assert jar.testzip() is None
    assert len(set(jar.namelist()))==len(jar.namelist())
    assert json.loads(jar.read("fabric.mod.json"))["version"]=="0.15.2+26.4"
    items={Path(name).stem:name for name in jar.namelist() if name.startswith('assets/copimine/items/')}
    assert {name[9:] for name in items if name.startswith("artifact_") and name!="artifact_shop_counter"}=={row[0] for row in entries}
    for path in old.namelist():
        if path.startswith("assets/"):assert jar.read(path)==old.read(path),path
    models=set()
    textures=set()
    def model(key):
        if not key.startswith('copimine:') or key in models:return
        models.add(key)
        data=json.loads(jar.read('assets/copimine/models/'+key.split(':')[1]+'.json'))
        if 'parent' in data:model(data['parent'])
        for val in data.get("textures",{}).values():
            if isinstance(val,str) and val.startswith("copimine:"):
                texture="assets/copimine/textures/"+val.split(':')[1]+'.png'
                raw=jar.read(texture)
                assert raw.startswith(b'\x89PNG\r\n\x1a\n') and min(struct.unpack(">II",raw[16:24]))>=1
                textures.add(texture)
    for name in items.values():model(json.loads(jar.read(name))['model']['model'])
    for item,label,ability,seconds,description in entries:
        assert label and description and 0<=int(seconds)<=3600
        assert item.encode() in jar.read("me/copimine/fabric/artifacts/Artifacts.class")
    print(f"{len(items)} items, {len(entries)} artifacts, {len(models)} models, {len(textures)} textures, all original assets preserved")
