"""Run exact current Minecraft build with authorized old modular factory fixtures in separate loopback worlds."""
import json,os,shutil,socket,subprocess,secrets,sys,sqlite3
from pathlib import Path
root=Path(os.environ["COPIMINE_R115_QA_ROOT"]).resolve()
mod=Path(os.environ["COPIMINE_R115_JAR"]).resolve()
jdk=Path(os.environ["JAVA_HOME"])/"bin"
lab=root/"lab"; source=Path(__file__).resolve().parents[2]
cp=[p for d in ("versions","libraries","api") for p in sorted((lab/d).rglob("*.jar"))]
qa=root/("brew116-workers-"+secrets.token_hex(4));qa.mkdir()
src=source/"r102/tests"
names=("MatrixHeadless","CapacityMatrix","FactoryBatchMatrix","ColdRemaining","Plumbing104Trial","Hopper105Trial","ForkCapacity107","Inline110Trial","ModularPlantTrial","Quality109Trial","NineBranches109")
files=[]
for n in names:
 p=next(src.rglob(n+".java"));files.append(p)
# Actual signed fixture, no auth bypass in production. Native synthetic peers in isolated loopback only.
old=next(p for p in files if p.stem=="MatrixHeadless");m=old.read_text(encoding="utf-8")
m=m.replace('var channel=new io.netty.channel.embedded.EmbeddedChannel(conn);','''var channel=new io.netty.channel.embedded.EmbeddedChannel(conn);
        try{var f=net.minecraft.network.Connection.class.getDeclaredField("address");f.setAccessible(true);f.set(conn,new java.net.InetSocketAddress("127.0.0.1",45000+p.getId()%1000));}catch(Exception e){throw new AssertionError(e);}''')
m=m.replace('p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());','try{me.copimine.fabric.anticheat.FixturePeer.join(p,channel);}catch(Exception e){throw new AssertionError(e);}')
m=m.replace("public final class MatrixHeadless implements DedicatedServerModInitializer {","""public final class MatrixHeadless implements DedicatedServerModInitializer {
 static final java.util.Map<java.util.UUID,io.netty.channel.embedded.EmbeddedChannel> CHANNELS=new java.util.HashMap<>();
 static void drain(ServerPlayer p){
   var c=CHANNELS.get(p.getUUID());if(c==null)return;
   net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket correction=null;
   for(Object msg;(msg=c.readOutbound())!=null;){
    try{
     if(msg instanceof net.minecraft.network.protocol.common.ClientboundKeepAlivePacket k)p.connection.handleKeepAlive(new net.minecraft.network.protocol.common.ServerboundKeepAlivePacket(k.getId()));
     else if(msg instanceof net.minecraft.network.protocol.common.ClientboundPingPacket k)p.connection.handlePong(new net.minecraft.network.protocol.common.ServerboundPongPacket(k.getId()));
     else if(msg instanceof net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket)p.connection.handleChunkBatchReceived(new net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket(16f));
     else if(msg instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket at)correction=at;
    }finally{io.netty.util.ReferenceCountUtil.release(msg);}
   }
   if(correction!=null){var ch=correction.change();var pos=ch.position();p.connection.resetPosition();p.connection.handleAcceptTeleportPacket(new net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket(correction.id(),pos.x,pos.y,pos.z,ch.yRot(),ch.xRot()));}
 }

""")
m=m.replace("return p;","CHANNELS.put(p.getUUID(),channel);return p;")
helper=qa/"MatrixHeadless.java";helper.write_text(m,encoding="utf-8");files=[helper if p==old else p for p in files]
# Current catalog contract: Кола is a liquid; Girion is the existing tablet.
# Retain the old physical enclosed path fixture, but pay for a tablet rather than an obsolete form.
old=next(p for p in files if p.stem=="ModularPlantTrial")
m=old.read_text(encoding="utf-8")
m=m.replace('final boolean wheelMode=', 'static final String[] TABLET_ING={"slime_block","chorus_fruit","turtle_scute","emerald"}; final boolean wheelMode=')
m=m.replace("CapacityMatrix.ING","TABLET_ING").replace('"kola"','"girion"')
# Independent route to the evaporator rather than a liquid-only barrel between vat and tray.
m=m.replace('if(wheelMode){\n    set(w,v.below()', 'if(boxed){for(int i=1;i<=4;i++)set(w,v.north(3).west(i),"lightning_rod");for(int i=4;i<=7;i++)set(w,v.north(i).west(4),"lightning_rod");}\n  if(wheelMode){\n    set(w,v.below()')
m=m.replace('st.circuit.rootFeeds(1)&&!st.circuit.rootFeeds(2)&&!st.circuit.rootFeeds(4)','st.circuit.rootFeeds(1)&&st.circuit.rootFeeds(2)&&!st.circuit.rootFeeds(4)')
# Cut the actual stage-to-press product connection after a paid powder receipt.
m=m.replace('set(w,link,"air")','set(w,tray.south(3),"air")').replace('set(w,link,"lightning_rod");restored=tick','set(w,tray.south(3),"lightning_rod");restored=tick')

# Golem may only open relief when actual pressure warrants it; never force pressure artificially.
m=m.replace('boolean actuator;', 'boolean actuator, reliefNeeded;')
m=m.replace('if(wheelMode&&ws!=null&&st.wheel!=null&&st.wheel.pos().equals(ws.workPos)', 'if(wheelMode&&BrewLabModule.wantsAutoValve(st,w.getGameTime(),true))reliefNeeded=true; if(wheelMode&&ws!=null&&st.wheel!=null&&st.wheel.pos().equals(ws.workPos)')
m=m.replace('if(wheelMode)ck(actuator,"bound worker never used exterior wheel");','if(wheelMode&&reliefNeeded)ck(actuator,"bound worker never used exterior wheel when actual pressure required it");')
m=m.replace('" wheel="+actuator+', '" reliefNeeded="+reliefNeeded+" wheel="+actuator+')
# Current tablet route is vat -> evaporator -> press; barrel remains a separate liquid branch.
m=m.replace('st.circuit.feeds(1,2)&&st.circuit.feeds(2,4)&&!st.circuit.feeds(4,2)','st.circuit.feeds(2,4)&&!st.circuit.rootFeeds(4)')
# Test a paid powder queue across interruption without requiring the obsolete boundsProblem flag.
# A dose already in the press may finish while the input connection is cut; the upstream powder must stay.
m=m.replace('long stamp;String prev','long stamp;float cutPowder;String prev')
m=m.replace('cut=tick;set(w,tray.south(3),"air");','cut=tick;cutPowder=st.powderFill;set(w,tray.south(3),"air");')
m=m.replace('tick<cut+110&&st.boundsProblem!=null){suspended=true;ck(st.powderStamp==stamp||st.pressStamp==stamp,"cut lost batch");}','tick<cut+110&&tick>=cut+25){suspended=true;ck(st.powderFill+0.001f>=cutPowder,"powder crossed cut pipe");ck(st.powderStamp==stamp||st.pressStamp==stamp,"cut lost batch");}')
helper=qa/"ModularPlantTrial.java";helper.write_text(m,encoding="utf-8");files=[helper if p==old else p for p in files]
# Quality test explicitly awaits AuthModule login: use real registration in its fixture.
old=next(p for p in files if p.stem=="Quality109Trial");m=old.read_text(encoding="utf-8")
m=m.replace('boolean stop;int tick;','boolean stop;int tick;boolean[] authRequested=new boolean[3];')
m=m.replace('s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 160");','')
m=m.replace('if(!AuthModule.isAuthenticated(p[2]))return;','for(int j=0;j<3;j++){if(!AuthModule.isAuthenticated(p[j])){if(!authRequested[j]){String pw=System.getenv("CM_TEST_PASSWORD");s.getCommands().performPrefixedCommand(p[j].createCommandSourceStack(),"register "+pw+" "+pw);authRequested[j]=true;}return;}}if(tick==0)s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 160");')
# Physical solid floor and native keepalive/teleport acknowledgments rather than suspended bots.
m=m.replace('p[i]=MatrixHeadless.connect(s,"GradeLab"+i,new BlockPos(145+i*3,166,145));p[i].setNoGravity(true);','var near=new BlockPos(145+i*3,166,145);s.overworld().setChunkForced(near.getX()>>4,near.getZ()>>4,true);s.overworld().setBlockAndUpdate(near,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());p[i]=MatrixHeadless.connect(s,"GradeLab"+i,near);p[i].setOnGround(true);')
m=m.replace('for(int j=0;j<3;j++){if(!AuthModule.isAuthenticated(p[j]))','for(var q:p)MatrixHeadless.drain(q);if(s.getTickCount()%1200==0)System.out.println("QUALITY109_PROGRESS tick="+tick+" auth="+java.util.Arrays.stream(p).map(AuthModule::isAuthenticated).toList());for(int j=0;j<3;j++){if(!AuthModule.isAuthenticated(p[j]))')
helper=qa/"Quality109Trial.java";helper.write_text(m,encoding="utf-8");files=[helper if p==old else p for p in files]
# R107 automatic casing-mounted gauges deliberately superseded old per-maker registration.
# Add a physically disconnected copper/clock control while checking both legitimate casing clocks attach.
old=next(p for p in files if p.stem=="Plumbing104Trial");m=old.read_text(encoding="utf-8")
m=m.replace('ItemFrame frame,otherFrame;','ItemFrame frame,otherFrame,foreignFrame;')
# Clear only this disposable fixture's known building volume, independent of random terrain.
m=m.replace('for(int x=-9;x<=9;x++)for(int z=-9;z<=6;z++)b(w,v.offset(x,-1,z),"stone_bricks");','for(int x=-10;x<=10;x++)for(int z=-10;z<=8;z++)for(int y=0;y<4;y++)b(w,v.offset(x,y,z),"air");for(int x=-9;x<=9;x++)for(int z=-9;z<=6;z++)b(w,v.offset(x,-1,z),"stone_bricks");')
m=m.replace('UseBlockCallback.EVENT.invoker().interact(who,w,InteractionHand.MAIN_HAND,h);who.getMainHandItem().useOn(new UseOnContext(who,InteractionHand.MAIN_HAND,h));','var callback=UseBlockCallback.EVENT.invoker().interact(who,w,InteractionHand.MAIN_HAND,h);var result=who.getMainHandItem().useOn(new UseOnContext(who,InteractionHand.MAIN_HAND,h));System.out.println("R121_FRAME_NATIVE support="+w.getBlockState(a)+" target="+w.getBlockState(a.relative(face))+" callback="+callback+" vanilla="+result+" stack="+who.getMainHandItem().getCount()+" distance="+who.distanceToSqr(Vec3.atCenterOf(a)));')
m=m.replace('frame=placeFrame(w,p,back,Direction.SOUTH);otherFrame=placeFrame(w,other,v.north(),Direction.WEST);','frame=placeFrame(w,p,back,Direction.SOUTH);otherFrame=placeFrame(w,other,v.north(),Direction.WEST);b(w,v.offset(8,0,3),"copper_block");foreignFrame=placeFrame(w,other,v.offset(8,0,3),Direction.SOUTH);')
m=m.replace('ck(FactoryFittings.instruments(w,s).size()==1,"only the owned clock can register: "+FactoryFittings.instruments(w,s));','var meters=FactoryFittings.instruments(w,s);ck(foreignFrame!=null&&meters.size()==2&&meters.stream().noneMatch(m->m.backing().equals(v.offset(8,0,3))),"auto gauges on two verified casing faces only: "+meters);')
helper=qa/"Plumbing104Trial.java";helper.write_text(m,encoding="utf-8");files=[helper if p==old else p for p in files]
# R121 actual overlay packet under powered redstone (two opposite manual settings, same locked route).
old=next(p for p in files if p.stem=="Inline110Trial");m=old.read_text(encoding="utf-8")
m=m.replace('snap(s,"PHYSICAL_REPEATER_SHUT");w.setBlockAndUpdate(tee.south(2),Blocks.AIR.defaultBlockState());','snap(s,"PHYSICAL_REPEATER_SHUT");int held=s.branch.qty(s,east)+s.branch.qty(s,north);knob(w,false,false);if(!BrewHint121Trial.lastHint(p,"Кран перекрыт редстоуном · без сигнала: закрыт").contains("закрыт")||s.circuit.rootFeeds(StillCircuit.node(s.topo,north))||s.branch.qty(s,east)+s.branch.qty(s,north)!=held)fail("powered status false or ledger changed");')
m=m.replace('else if(n==190)', 'else if(n==150){int held=s.branch.qty(s,east)+s.branch.qty(s,north);knob(w,false,false);if(!BrewHint121Trial.lastHint(p,"Кран перекрыт редстоуном · без сигнала: открыт").contains("открыт")||s.circuit.rootFeeds(StillCircuit.node(s.topo,north))||s.branch.qty(s,east)+s.branch.qty(s,north)!=held)fail("powered reopen status false or ledger changed");System.out.println("R121_BREW_REDSTONE_HINT PASS effectiveClosed=true manualClosedOpen=true paidLedgerUnchanged=true");} else if(n==160){w.setBlockAndUpdate(tee.south(2),Blocks.AIR.defaultBlockState());} else if(n==190)')
helper=qa/"Inline110Trial.java";helper.write_text(m,encoding="utf-8");files=[helper if p==old else p for p in files];files.append(source/"r121/tests/BrewHint121Trial.java")
fixture=source/"r109/tests/FixturePeer.java"
classes=qa/"classes";classes.mkdir()
subprocess.run([str(jdk/"javac.exe"),"--release","25","-proc:none","-encoding","UTF-8","-cp",os.pathsep.join(map(str,[mod,*cp])),"-d",str(classes),*map(str,files),str(fixture)],check=True)
scenario=sys.argv[1]
known={"hints":("BrewHint121Trial",1,"","R121_BREW_HINT_NATIVE PASS","deniedNoDebit=true"),"inline":("Inline110Trial",2,"","EDGE110_DONE","issues=[]"),"hopper":("Hopper105Trial",2,"","HOP105_LEDGER","issues=[]"),"enclosed":("ModularPlantTrial",1,"enclosed","MODULAR_SETTLE","failure=[]"),"enclosedValve":("ModularPlantTrial",1,"enclosedValve","MODULAR_SETTLE","failure=[]"),"quality":("Quality109Trial",1,"","QUALITY109_FINISH","errors=[]"),"plumbing":("Plumbing104Trial",1,"","PLUMB104_END","failures=[]"),"nine":("NineBranches109",2,"","NINE109_VERIFIED","issues=[]")}
name,boots,scene,pass_marker,no_errors=known[scenario]
(classes/"fabric.mod.json").write_text(json.dumps({"schemaVersion":1,"id":"brew116_worker_fixture","version":"0.1.0","environment":"server","entrypoints":{"server":["me.copimine.fabric.brew."+name]}}),encoding="utf-8")
fixturejar=qa/"fixture.jar";subprocess.run([str(jdk/"jar.exe"),"cf",str(fixturejar),"-C",str(classes),"."],check=True)
trial=root/("brew116-worker-"+scenario+"-"+secrets.token_hex(4));print("LAB",trial.name,flush=True)
(trial/"mods").mkdir(parents=True);(trial/"loopback-fixture.marker").touch()
config=trial/"config/copimine";config.mkdir(parents=True)
if scenario=="quality":
    with sqlite3.connect(trial/"auth-fixture.db") as db:
        db.execute("create table authme(username text primary key,realname text not null,password text,isLogged integer,hasSession integer)")
    (config/"auth.properties").write_text("enabled=true\nallowRegistration=true\njdbcUrl=jdbc:sqlite:auth-fixture.db\ntable=authme\n")
else:
    (config/"auth.properties").write_text("enabled=false\n")
shutil.copy(lab/"eula.txt",trial);shutil.copy(root/"handoff104j-codex/config/copimine/alchemy.json",config/"alchemy.json")
shutil.copy(mod,trial/"mods/CopiMine.jar");shutil.copy(fixturejar,trial/"mods/test-only.jar")
with socket.socket() as sock:sock.bind(("127.0.0.1",0));port=sock.getsockname()[1]
props=next((root/"source/R61").rglob("run-phase3-native.sh")).read_text().split("<<EOFPROP\n")[1].split("EOFPROP")[0].replace("$port",str(port))
assert "server-ip=127.0.0.1" in props
if scenario=="plumbing":props=props+"\nlevel-seed=121\n"
(trial/"server.properties").write_text(props);(trial/"fixture.bin").write_bytes(secrets.token_bytes(32))
runtime=[p for d in ("versions","libraries") for p in sorted((lab/d).rglob("*.jar"))]
cmd=[str(jdk/"java.exe"),"-Dcopimine.ac.testMode=true","-Dcopimine.play.path=fixture.bin","-XX:ActiveProcessorCount=4","-Xms256m","-Xmx1500m","-Djava.net.preferIPv4Stack=true","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=9","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=9","-Dminecraft.api.discovery.host=http://127.0.0.1:9","-Dfabric.gameJarPath="+str(next((lab/"versions").rglob("*.jar"))),"-cp",os.pathsep.join(map(str,runtime)),"net.fabricmc.loader.impl.launch.knot.KnotServer","nogui"]
env={k:v for k,v in os.environ.items() if not k.startswith("COPIMINE_")};env["COPIMINE_FEED_PORT"]="0";env["MATRIX_SCENE"]=scene;env["CM_TEST_PASSWORD"]=secrets.token_urlsafe(16)
for boot in range(1,boots+1):
 env["COPIMINE_COLD_BOOT"]=str(boot)
 path=trial/f"boot{boot}.log"
 with path.open("wb") as log:
    proc=subprocess.Popen(cmd,cwd=trial,env=env,stdout=log,stderr=subprocess.STDOUT,stdin=subprocess.PIPE)
    try:rc=proc.wait(timeout=400)
    except subprocess.TimeoutExpired:proc.terminate();proc.wait(timeout=20);raise
 txt=path.read_text(encoding="utf-8",errors="replace")
 for line in txt.splitlines():
    if env["CM_TEST_PASSWORD"] not in line and any(v in line for v in ("HOP105_","EDGE110_","R121_BREW_","R121_FRAME_NATIVE","MODULAR_SETTLE","QUALITY109_FINISH","QUALITY109_PROFILE","PLUMB104_END","NINE","AssertionError","FAIL","MODULAR_FATAL","VerifyError")):print(line)
 assert rc==0
 if boot==boots:
    assert pass_marker in txt and no_errors in txt
    if scenario=="inline":assert "R121_BREW_REDSTONE_HINT PASS" in txt
