"""Generate a private, offline building guide from a local Minecraft Java client archive."""
import sys, json, zipfile, base64, re
from pathlib import Path
from functools import lru_cache

here=Path(__file__).resolve().parent
jar=Path(sys.argv[1]) if len(sys.argv)>1 else here.parent/'event-2612/map74/client-api.jar'
db=json.loads((here/'blocks.json').read_text(encoding="utf-8"))
assets={'icons':json.loads((here/'icons.json').read_text()),'blocks':db,'models':{},'states':{},'textures':{}}
def uri(kind,data):
    return 'data:'+kind+';base64,'+base64.b64encode(data).decode()
assets['pressureScale']=uri('image/png',(here/'pressure_scale.png').read_bytes())
assets['plantGuide']=(here/'PLAYER-GUIDE-RU.md').read_text(encoding='utf-8')
assets['brewRecipes']=json.loads((here/'brew-recipes.json').read_text(encoding='utf-8'))
def read(path):
    return json.loads(z.read('assets/minecraft/'+path+'.json'))
def clean(n):
    return n.removeprefix('minecraft:')
@lru_cache(None)
def resolve(n):
    m=read('models/'+clean(n))
    p=resolve(m['parent']) if 'parent' in m else {}
    return {'textures':{**p.get('textures',{}),**m.get('textures',{})},'elements':m.get('elements',p.get('elements',[]))}
def texture(n):
    key=clean(n)
    if key not in assets['textures']:
        assets['textures'][key]=uri('image/png',z.read('assets/minecraft/textures/'+key+'.png'))
def collect(n):
    key=clean(n)
    if key in assets['models']:return
    m=resolve(key)
    data=json.loads(json.dumps(m['elements']))
    for el in data:
        for face in el['faces'].values():
            name=face['texture']
            while isinstance(name,str) and name.startswith('#'):name=m['textures'][name[1:]]
            if isinstance(name,dict):name=name['sprite']
            face['texture']=clean(name)
            texture(name)
    assets['models'][key]=data
with zipfile.ZipFile(jar) as z:
    for name in db:
        if name in ('chest','copper_chest'):
            wood='block/spruce_planks' if name=='chest' else 'block/cut_copper';band='block/dark_oak_planks' if name=='chest' else 'block/exposed_copper';pin='block/iron_block'
            for tex in (wood,band,pin):texture(tex)
            def cub(lo,hi,tex):return {'from':lo,'to':hi,'faces':{f:{'texture':tex,'uv':[0,0,16,16]} for f in ('up','down','north','south','east','west')}}
            mid='block/workshop_'+name
            assets['models'][mid]=[cub([1,0,1],[15,9,15],wood),cub([1,9,1],[15,10,15],band),cub([1,10,1],[15,14,15],wood),cub([7,7,0],[9,12,1],pin)]
            assets['states'][name]={'variants':{'':{'model':mid}}}
            continue
        state=read('blockstates/'+name)
        assets['states'][name]=state
        entries=list(state.get('variants',{}).values())+[p['apply'] for p in state.get('multipart',[])]
        for p in entries:
            for v in (p if isinstance(p,list) else [p]):collect(v['model'])
    for i in [3,6,9,11]:texture('particle/big_smoke_'+str(i))
    texture('item/water_bucket')
    texture('item/lever') if 'assets/minecraft/textures/item/lever.png' in z.namelist() else None
def file(n):return (here/n).read_text(encoding='utf-8')
def bundle():
    doc=file('page.html')
    css=file('style.css')
    for f in ('latin','cyrillic','tiny5-latin'):
        css=css.replace('@'+f+'@',uri('font/woff2',(here/(f+'.woff2')).read_bytes()))
    doc=doc.replace('/*CSS*/',css)
    for tag,code in [('THREE',file('three.min.js')),('DATA','const DB='+json.dumps(assets,separators=(',',':'),ensure_ascii=False)+';'),('APP',file('scene.js')+'\n'+file('app.js')+'\n'+file('sim.js'))]:
        doc=doc.replace('/*'+tag+'*/',code.replace('</script','<\\/script'))
    out=here/'CopiMine.html'
    out.write_text(doc,encoding='utf-8',newline='\n')
    print(len(db),'blocks',len(assets['models']),'models',len(assets['textures']),'textures',out.stat().st_size,'bytes')
if __name__=='__main__':bundle()
