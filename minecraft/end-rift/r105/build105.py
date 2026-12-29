"""JDK25. Supply R104j from the verified handoff. No proprietary inputs in git."""
from pathlib import Path
import tempfile,hashlib,zipfile,subprocess,os,sys
r=Path(__file__).resolve().parent
h=Path(os.environ.get('CM_HANDOFF','handoff104j-codex'))
base=next((h/'candidate').glob('*R104j*.jar'))
assert hashlib.sha256(base.read_bytes()).hexdigest()=='ed22b93814591077906bef984e4c5ed60fc1f862d7d80ddbff242e83f2fc2dfb'
cp=[p for d in ('versions','libraries','api') for p in sorted((Path('lab')/d).rglob('*.jar'))]
def path(*args):return os.pathsep.join(map(str,args))
def compile(out,sources,*extra):
 subprocess.run(['javac','--release','25','-encoding','UTF-8','-proc:none','-d',str(out),'-cp',path(out,*extra,base,*cp),*map(str,sources)],check=True)
if __name__=='__main__':
 with tempfile.TemporaryDirectory() as work:
  tools=Path(work)/'tools';out=Path(work)/'classes'
  compile(tools,[r/'tools/Bind105.java'])
  subprocess.run(['java','-cp',path(tools,*cp),'Bind105',base,out],check=True)
  e=r/'src/me/copimine/fabric/event'; b=e.parent/'brew'; ac=e.parent/'anticheat'
  compile(out,[e/(x+'.java') for x in ('PortalStage','RefugeFloor','ObserverScope','AbyssalSpecials','RaidHands','SealClock','ArenaFrame','ArenaResonance','ForgeChains','KilnPlate','CalderaDuel')]+[b/(x+'.java') for x in ('BrewGraph','FactoryHoppers','BranchSlots','BrewWire','BrewGolemManager')]+[ac/(x+'.java') for x in ('LaunchAccess','BlacklistRules','AntiCheatWire','AntiCheatConfig','ServerCheatGuard','ServerAntiCheat')])
  compile(out,[r/'client'/(x+'.java') for x in ('LivingGrip','ArtistWave','AbyssalSpecialRenderer','ArenaSpectacle','Sovereign','Procession','SealShotFraming','PhaseFourRingFx','InfernalCourt','me/copimine/client/PhaseFourFx')]+[r/'client/me/copimine/client/brew'/(x+'.java') for x in ('BrewSteamState','BrewLabClient')]+[r/'client/me/copimine/client/anticheat'/(x+'.java') for x in ('ClientGuiScaleDefault','ClientModScanner','ClientAntiCheat')],Path('map74/client-api.jar'))
  files={f.relative_to(out).as_posix():f.read_bytes() for f in out.rglob('*.class')}
  dest=Path('CopiMine-R105.jar')
  with zipfile.ZipFile(base) as z,zipfile.ZipFile(dest.with_suffix('.partial'),'w') as new:
   for item in z.infolist():
    data=z.read(item)
    new.writestr(item,files.pop(item.filename,data))
   for name in sorted(files):new.writestr(zipfile.ZipInfo(name,(2026,12,28,0,0,0)),files[name],compress_type=8)
   new.comment=z.comment
  dest.with_suffix('.partial').replace(dest)
  print('R105',hashlib.sha256(dest.read_bytes()).hexdigest())
