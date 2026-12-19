#!/usr/bin/env python3
"""Deterministic .14.4 audit candidate on proven .14.3 R7. No downloads or deployment."""
from pathlib import Path
import argparse,hashlib,json,subprocess,tempfile,zipfile

ROOT=Path(__file__).resolve().parent
PIN='376d96b13cfa13e6b4857c37e100bb9298779575b6403dc0c01bc12c330e501c'
VANILLA_SHA1='4c2bf9e253762186ec9d85a4583ace96caa2a82e'
CLASS_NAMES={'me/copimine/fabric/economy/ArAppearance.class','me/copimine/fabric/mixin/ArMintAppearanceMixin.class','me/copimine/fabric/mixin/ArStackAppearanceMixin.class'}
EXTRA_ALLOW={
 'me/copimine/fabric/dungeon/DungeonModule.class',
 'me/copimine/fabric/dungeon/DungeonModule$1.class',
 'me/copimine/fabric/dungeon/DungeonModule$Selection.class',
 'me/copimine/fabric/artifacts/ShopPowers.class',
 'me/copimine/fabric/artifacts/ShopPowers$1.class',
 'me/copimine/fabric/artifacts/ShopPowers$Flight.class',
 'me/copimine/fabric/economy/EconomyModule$1.class',
 'me/copimine/fabric/economy/EconomyModule$Account.class',
 'me/copimine/fabric/economy/EconomyModule$Cash.class',
 'me/copimine/fabric/economy/EconomyModule$Database.class',
 'me/copimine/fabric/economy/EconomyModule$Draft.class',
 'me/copimine/fabric/economy/EconomyModule$DriverShim.class',
 'me/copimine/fabric/economy/EconomyModule.class',
 'me/copimine/fabric/mixin/OreDropMixin.class',

}

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--base',type=Path,required=True);p.add_argument('--vanilla-client',type=Path,required=True)
p.add_argument('--javac',type=Path,required=True);p.add_argument('--classpath',required=True)
p.add_argument('--output',type=Path,required=True);p.add_argument('--extra-source',type=Path,action='append',default=[])
p.add_argument('--manifest',type=Path,required=True)
a=p.parse_args()

def sha(x):return hashlib.sha256(x).hexdigest()
def out_bytes(z,n,b):
 i=zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;i.external_attr=0o644<<16
 z.writestr(i,b,compresslevel=9)

assert sha(a.base.read_bytes())==PIN, 'incorrect prerequisite (exact R7 required)'
assert hashlib.sha1(a.vanilla_client.read_bytes()).hexdigest()==VANILLA_SHA1, 'incorrect official 26.4 client'
assert all(x.name in ('DungeonModule.java','ShopPowers.java','OreDropMixin.java','EconomyModule.java') for x in a.extra_source), 'out-of-scope change'
with tempfile.TemporaryDirectory() as d:
 classes=Path(d)
 subprocess.run([str(a.javac),'-J-XX:ActiveProcessorCount=2','-J-XX:TieredStopAtLevel=1','--release','25','-proc:none','-encoding','UTF-8','-cp',str(a.base)+':'+a.classpath,'-d',str(classes),*map(str,sorted((ROOT/'src').rglob('*.java'))+a.extra_source)],check=True)
 compiled={f.relative_to(classes).as_posix():f.read_bytes() for f in classes.rglob('*.class')}
 extra_class_names=set(compiled)-CLASS_NAMES
 assert set(compiled)>=CLASS_NAMES and extra_class_names<=EXTRA_ALLOW,extra_class_names
 changes=[]; news=[]; untouched=0
 with zipfile.ZipFile(a.base) as z, zipfile.ZipFile(a.vanilla_client) as vanilla, zipfile.ZipFile(a.output,'w') as w:
  assert all(k in z.namelist() for k in extra_class_names), 'extra patch introduced a new registered class'
  patch=dict(compiled)
  manifest=json.loads(z.read('fabric.mod.json'))
  assert manifest['version']=='0.14.3+26.4';manifest['version']='0.14.4+26.4'
  manifest['mixins'].append('copimine.ar-appearance.mixins.json')
  patch['fabric.mod.json']=(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n').encode()
  conf='copimine.ar-appearance.mixins.json';patch[conf]=(ROOT/'resources'/conf).read_bytes()
  v='assets/minecraft/items/diamond_ore.json';patch['assets/copimine/items/ar_note.json']=vanilla.read(v)
  for loc,denom in [('en_us','Value: %s АР'),('ru_ru','Номинал: %s АР')]:
   ident=f'assets/copimine/lang/{loc}.json'; lang=json.loads(z.read(ident)); expected=set(lang)|{'item.copimine.ar_note','tooltip.copimine.ar_note_value'}
   lang['item.copimine.ar_note']='АР';lang['tooltip.copimine.ar_note_value']=denom
   assert set(lang)==expected
   patch[ident]=(json.dumps(lang,ensure_ascii=False,indent=2)+'\n').encode()
  assert len(z.namelist())==len(set(z.namelist()))
  for n in z.namelist():
   old=z.read(n);new=patch.pop(n,old)
   if old==new:untouched+=1
   else:changes.append({'name':n,'old':sha(old),'new':sha(new)})
   out_bytes(w,n,new)
  for n,b in sorted(patch.items()):
   out_bytes(w,n,b);news.append({'name':n,'sha256':sha(b)})
  assert set(x['name'] for x in changes)<={'fabric.mod.json','assets/copimine/items/ar_note.json','assets/copimine/lang/en_us.json','assets/copimine/lang/ru_ru.json'}|EXTRA_ALLOW
  assert set(x['name'] for x in news)==CLASS_NAMES|{conf}
with zipfile.ZipFile(a.base) as old, zipfile.ZipFile(a.output) as new:
 preserve=['me/copimine/fabric/economy/ArNote.class','me/copimine/fabric/economy/BankTransfers.class']
 if not any(x.name=='OreDropMixin.java' for x in a.extra_source):preserve.append('me/copimine/fabric/mixin/OreDropMixin.class')
 if not any(x.name=='EconomyModule.java' for x in a.extra_source):preserve.append('me/copimine/fabric/economy/EconomyModule.class')
 for n in preserve:
  assert old.read(n)==new.read(n),n
report={'base':PIN,'jar':sha(a.output.read_bytes()),'unchanged':untouched,'changes':changes,'additions':news}
a.manifest.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print('AR_REVIEW_CANDIDATE_ASSEMBLY_PASS',report['jar'],f'{untouched} unchanged / {len(changes)} overrides / {len(news)} additions')
