"""Run a real Fabric client-side mixin transformation in an isolated profile, before opening a window. No credentials."""
import json,os,zipfile,subprocess,re,shutil,sys,tempfile
from pathlib import Path
src,release,lab,jdk=map(lambda s:Path(s).resolve(),sys.argv[1:5]); lab.mkdir(exist_ok=True)
for mod in (src/"mods").glob("*.jar"):
    if mod.name.lower().startswith("copimine-"):continue
    dest=lab/"mods"/mod.name;dest.parent.mkdir(exist_ok=True)
    if not dest.exists(): os.link(mod,dest)
dst=lab/"mods"/"CopiMine.jar"
if not dst.exists(): shutil.copyfile(release,dst)
assert dst.read_bytes()==release.read_bytes()
cp=[]
for c in [src/"versions/26.4-fabric-0.20.1/26.4-fabric-0.20.1.json",src/"versions/26.4/26.4.json"]:
    for b in json.loads(c.read_text(encoding="utf-8-sig"))["libraries"]:
        allow=True
        if 'rules' in b:
            allow=False
            for rule in b['rules']:
                filt=rule.get('os',{})
                if filt.get('name','windows')=='windows' and filt.get('arch','x86_64') in ('x86_64','x64','amd64'):allow=rule['action']=='allow'
        if not allow or ('natives-' in b['name'] and not b['name'].endswith('natives-windows')):continue
        row=b['name'].split(':');g,a,v=row[:3]; artifact=b.get('downloads',{}).get('artifact',{}).get('path')
        p=src/'libraries'/(artifact if artifact else (g.replace('.','/')+'/'+a+'/'+v+'/'+a+'-'+v+('-'+row[3] if len(row)>3 else '')+'.jar'))
        if not p.exists(): raise SystemExit("missing library "+str(p))
        if p not in cp:cp.append(p)
game=src/"versions/26.4/26.4.jar";cp.append(game);cpstr=os.pathsep.join(map(str,cp))
with tempfile.TemporaryDirectory() as temp:
    tmp=Path(temp); java=tmp/'Smoke.java'
    java.write_text("""package qa;
import java.util.Arrays;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
public final class Smoke implements PreLaunchEntrypoint{
 public void onPreLaunch(){try{
  Class<?> c=Class.forName("me.copimine.fabric.dungeon.BuilderScreen",false,getClass().getClassLoader());
  if(!c.getDeclaredMethod("init").getReturnType().equals(void.class))throw new AssertionError("lifecycle");
  if(Arrays.stream(c.getDeclaredMethods()).noneMatch(m -> m.getName().contains("openStudio"))) throw new AssertionError("studio handler not injected");
  Class<?> studio=Class.forName("me.copimine.fabric.dungeon.StudioScreen",false,getClass().getClassLoader());
  studio.getDeclaredMethod("acceptOpenSnapshot"); studio.getDeclaredMethod("requestMainPreview",boolean.class);studio.getDeclaredMethod("renderGuide",net.minecraft.client.gui.GuiGraphicsExtractor.class);
  Class<?> viewer=Class.forName("me.copimine.fabric.dungeon.ZoneViewer",false,getClass().getClassLoader()); viewer.getDeclaredMethods();
  Class<?> client=Class.forName("me.copimine.fabric.dungeon.StudioClient",false,getClass().getClassLoader());client.getDeclaredMethods();
  for(String name:Arrays.asList("me.copimine.client.RuneFloorVisual","me.copimine.client.CoreVoxelVisual","me.copimine.client.RiftStructures$SealRenderer","me.copimine.client.RiftStructures$CoreRenderer")){
    Class<?> visual=Class.forName(name,false,getClass().getClassLoader());
    if(Arrays.stream(visual.getDeclaredMethods()).noneMatch(m -> m.getName().equals("submit")))throw new AssertionError("renderer missing "+name);
  }
  Class<?> core=Class.forName("me.copimine.client.RiftStructures$CoreRenderer",false,getClass().getClassLoader());
  if(Arrays.stream(core.getDeclaredMethods()).noneMatch(m -> m.getName().contains("vanillaReceiverOwnsVisual")))throw new AssertionError("core injection missing");
  Class<?> grip=Class.forName("me.copimine.client.LivingGrip",false,getClass().getClassLoader());
  grip.getDeclaredMethod("adapt",java.util.List.class,me.copimine.fabric.RiftMobs.Guardian.class,int.class,net.minecraft.world.phys.Vec3.class,boolean.class);
  for(String name:Arrays.asList("me.copimine.client.PhaseFourMotion","me.copimine.client.PhaseFourCueClock","me.copimine.client.SealBodySweepClient")){
    Class.forName(name,false,getClass().getClassLoader()).getDeclaredMethods();
  }
  System.out.println("R120_KNOTCLIENT_CUE_AND_SIGNED_RAILS studio+seal+core+phase4");System.out.flush();Runtime.getRuntime().halt(0);
 }catch(Throwable failure){failure.printStackTrace();System.err.flush();Runtime.getRuntime().halt(13);}}}""")
    subprocess.run([jdk/'bin/javac.exe','--release','25','-proc:none','-d',str(tmp),'-cp',cpstr+os.pathsep+str(dst),str(java)],check=True)
    with zipfile.ZipFile(lab/'mods/qa-studio-smoke.jar','w') as z:
        z.write(tmp/'qa/Smoke.class','qa/Smoke.class')
        z.writestr('fabric.mod.json',json.dumps({'schemaVersion':1,'id':'qa_studio_smoke','version':'1.0','environment':'client','entrypoints':{'preLaunch':['qa.Smoke']}}))
args=["-Xmx1500m","-XX:ActiveProcessorCount=4","-Djava.awt.headless=true","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=9","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=9","-Dfabric.gameJarPath="+str(game),"-cp",cpstr,"net.fabricmc.loader.impl.launch.knot.KnotClient","--version","26.4","--gameDir",str(lab),"--assetsDir",str(src/'assets'),"--assetIndex","26","--accessToken","offline","--username","LabPlayer"]
arg=lab/'client.args';arg.write_text('\n'.join('"'+str(a).replace('\\','/')+'"' for a in args),encoding='utf-8')
log=lab/'client-smoke.log'
with log.open('wb') as fp:
    res=subprocess.run([jdk/'bin/java.exe','@'+str(arg)],cwd=lab,stdout=fp,stderr=subprocess.STDOUT,timeout=160)
txt=log.read_text(encoding="utf-8",errors="replace")
print("client-exit",res.returncode);print('\n'.join(x[:450] for x in txt.splitlines() if any(q in x for q in ["R120_KNOTCLIENT", "InjectionError","InvalidInjection","Mixin apply","Exception in thread","Could not", "Caused by:","missing dependency","mod resolution","Incompatible mods found!","requires version","A potential solution"]) )[-4500:])
sys.exit(0 if res.returncode==0 and "R120_KNOTCLIENT_CUE_AND_SIGNED_RAILS" in txt else 1)
