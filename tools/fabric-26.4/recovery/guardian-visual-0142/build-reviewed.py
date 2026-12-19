#!/usr/bin/env python3
"""Seal IV and Guardian HUD source-only composer. No deploy or network."""
import argparse, hashlib, json, os, subprocess, tempfile
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT=Path(__file__).resolve().parent
BASE='27e871c6f9a7a658b1cee8466f97e11ddb252eb7261e1749058651d23d5761e2'
PINS={'client.jar':'14299f656b8cd21c26192296a43617c345479f7223e7e58b5383c90e3c459bb3',
      'server.jar':'1b7108022d738aa558ae4834cc361f9fc0082f63b9d4962f21b191866e62465d'}
OLD,NEW='0.14.1+26.4','0.14.2+26.4'
C,F='me/copimine/client/','me/copimine/fabric/'
REPLACE={'decor':{C+'SealArenaRevealMesh',C+'SealVictoryMesh'},'limbs':set(),'bars':set()}
ADD={'decor':set(),
     'limbs':{C+n for n in ('LastSealLimbRender','LastSealLimbMesh','mixin/LastSealLimbRendererMixin','mixin/LastSealGripRailMixin')},
     'bars':{C+'hud/'+n for n in ('GuardianHudClient','GuardianHud','GuardianHudModel','mixin/EventHudGuardianMixin','mixin/VanillaBossRowsAccessor','mixin/GuardianDecorObserverMixin')}
          |{F+'hud/'+n for n in ('GuardianHudProtocol','GuardianHudFrame','mixin/GuardianHudSnapshotMixin')}}
MIXINS={
 'copimine.last-seal-limbs.client.mixins.json':('limbs','client','me.copimine.client.mixin',('LastSealGripRailMixin','LastSealLimbRendererMixin')),
 'copimine.guardianhud.client.mixins.json':('bars','client','me.copimine.client.hud.mixin',('EventHudGuardianMixin','VanillaBossRowsAccessor','GuardianDecorObserverMixin')),
 'copimine.guardianhud.server.mixins.json':('bars','server','me.copimine.fabric.hud.mixin',('GuardianHudSnapshotMixin',))
}
TEXTURE='assets/copimineclient/textures/entity/last_seal_limb.png'
ENTRY={'main':'me.copimine.fabric.hud.GuardianHudProtocol','client':'me.copimine.client.hud.GuardianHudClient'}

def require(ok,msg):
 if not ok: raise SystemExit(msg)
def sha(p):
 with p.open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
def family(n):return n.removesuffix('.class').split('$',1)[0]
def metadata(before,scopes):
 m=json.loads(before)
 require(m.get('id')=='copimine_rift' and m.get('version')==OLD,'Wrong baseline Fabric identity')
 for file,(group,side,pkg,classes) in MIXINS.items():
  if group in scopes:
   require(all(file not in str(x) for x in m['mixins']),'Duplicate Mixin')
   m['mixins'].append({'config':file,'environment':side})
 if 'bars' in scopes:
  for side,entry in ENTRY.items():
   group=m['entrypoints'][side]
   require(entry not in group,'Duplicate entrypoint')
   group.append(entry)
 m['version']=NEW
 return (json.dumps(m,ensure_ascii=False,indent=2)+'\n').encode()
def assets(scopes):
 by={}
 for scope in sorted(scopes):
  root=ROOT/'pieces'/scope/'resources'
  src={p.relative_to(root).as_posix():p for p in root.rglob('*') if p.is_file()}
  expect={n for n,(s,*_) in MIXINS.items() if s==scope}
  if scope=='limbs':expect.add(TEXTURE)
  require(src.keys()==expect,f'{scope} resource allowlist differs: {src.keys()^expect}')
  for n,p in src.items():
   require(not p.is_symlink() and p.stat().st_size<=64*1024,'Invalid small scoped resource')
   data=p.read_bytes()
   if n==TEXTURE:
    require(data[:8]==b'\x89PNG\r\n\x1a\n' and int.from_bytes(data[16:20],'big')==int.from_bytes(data[20:24],'big')==64,'Wrong atlas dimensions')
   else:
    _,side,pkg,want=MIXINS[n]
    m=json.loads(data)
    valid_groups={side, 'mixins', 'injectors', 'required','compatibilityLevel','package','minVersion'}
    known=[*m.get('mixins',[]),*m.get(side,[])]
    require(set(m)<=valid_groups and len(set(known))==len(known)==len(want)
       and set(known)==set(want) and m['package']==pkg and m['required'] is True
       and m['compatibilityLevel']=='JAVA_25' and m['injectors'].get('defaultRequire')==1,
       f'Mixin scope differs: {n} {set(known)}')
   by[n]=data
 return by
def main(a):
 pin={a.base:BASE}|{a.runtime/n:h for n,h in PINS.items()}
 for n,h in pin.items():require(n.is_file() and sha(n)==h,f'Unexpected pinned file {n.name}')
 require(not a.output.exists() and a.output.suffix=='.jar','Choose a new jar output')
 require(a.piece is None or a.output.name.endswith('.test.jar'),'Scoped QA subset needs .test.jar')
 groups=set(a.piece or REPLACE); extra=assets(groups)
 replace=set.union(set(),*(REPLACE[g] for g in groups))
 add=set.union(set(),*(ADD[g] for g in groups))
 libs=[sorted((a.runtime/'libraries'/g).rglob('*.jar')) for g in ('fabric','mojang','compile-api')]
 require(all(libs),'Missing official Fabric, Mojang or compile API classpath')
 cp=os.pathsep.join(map(str,[a.base,a.runtime/'client.jar',*(p for xs in libs for p in xs)]))
 a.output.parent.mkdir(exist_ok=True,parents=True)
 with tempfile.TemporaryDirectory(prefix='.guardian-compile.',dir=a.output.parent) as tmp:
  tmp=Path(tmp); output=tmp/'release.jar'; compiled={}
  for group in sorted(groups):
   src=ROOT/'pieces'/group/'src'
   files=sorted(src.rglob('*.java'))
   allowed=REPLACE[group]|ADD[group]
   require({p.relative_to(src).as_posix().removesuffix('.java') for p in files}==allowed,f'{group} Java allowlist differs')
   require(all(not p.is_symlink() for p in files),'Unpinned source link')
   classes=tmp/group; debug=[]
   subprocess.run([a.runtime/'jdk/bin/javac','--release','25','-encoding','UTF-8','-proc:none',
                   *debug,'-cp',cp,'-d',classes,*files],check=True)
   made={p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob('*.class')}
   require({family(x) for x in made}==allowed and all(f+'.class' in made for f in allowed),'Wrong compiled family')
   require(not made.keys()&compiled.keys(),'Duplicate compiled entry')
   compiled.update(made)
  with ZipFile(a.base) as src, ZipFile(output,'w',compression=ZIP_DEFLATED) as out:
   names=src.namelist(); before=set(names)
   require(len(names)==len(before),'Duplicate baseline entry')
   overrides={n for n in before if n.endswith('.class') and family(n) in replace}
   require(before&compiled.keys()==overrides and not before&extra.keys(),'Unexpected override')
   manifest=metadata(src.read('fabric.mod.json'),groups)
   for info in src.infolist():
    n=info.filename
    payload=manifest if n=='fabric.mod.json' else compiled[n] if n in overrides else src.read(n)
    out.writestr(info,payload)
   for n,b in sorted((compiled|extra).items()):
    if n not in before:
     info=ZipInfo(n,(1980,1,1,0,0,0));info.compress_type=ZIP_DEFLATED;out.writestr(info,b)
  with ZipFile(a.base) as src, ZipFile(output) as out:
   names=out.namelist()
   kept=before-overrides-{'fabric.mod.json'}
   require(len(names)==len(set(names)) and out.testzip() is None,'Corrupt result')
   require(all(src.read(n)==out.read(n) for n in kept),'Unscoped files changed')
   require(set(names)-before==(compiled.keys()-before)|extra.keys(),'Unexpected additions')
   require(json.loads(out.read('fabric.mod.json'))['version']==NEW,'Wrong result manifest')
  output.rename(a.output)
 print('COPIMINE_0142_VISUAL_BUILD_PASS',','.join(sorted(groups)),len(kept),'retained',
       len(overrides),'overrides',len(set(compiled)-before)+len(extra),'additions')
 print(sha(a.output),a.output)
if __name__=='__main__':
 p=argparse.ArgumentParser(description=__doc__)
 for name in ('runtime','base','output'):p.add_argument('--'+name,required=True,type=lambda s:Path(s).resolve())
 p.add_argument('--piece',action='append',choices=tuple(REPLACE))
 main(p.parse_args())
