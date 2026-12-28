package me.copimine.fabric.event;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.InteractionHand;
import me.copimine.endevent.domain.EventPhase;

public final class PracticeUpperRoute implements DedicatedServerModInitializer {
 boolean upperWasFullyHot,askedReset;int resetAt;
 int vaultTicks, stalledHits, retake;
 static Object field(Object v,String name)throws Exception{
  var f=(v instanceof Class<?> c?c:v.getClass()).getDeclaredField(name);f.setAccessible(true);return f.get(v instanceof Class<?>?null:v);
 }
 static void check(boolean b,String t){if(!b)throw new AssertionError(t);}
 final PersonalWaveReviewServer f=new PersonalWaveReviewServer();
 PersonalWaveReviewServer.Peer q;
 int maxForge=0, fourth=-1, unlocked=-1;int stage=0,from=0;boolean done;
 void geometry(ServerLevel w,RiftService r)throws Exception{
  var dir=r.dir().resolve("arena-phase-bridge");
  var plan=ArenaPhaseBridge.load(dir,r.arena());
  for(int x=122;x<=132;x++)for(int z=123;z<=132;z++)w.getChunk(x,z);
  for(int x=1944;x<2048;x++)for(int y=72;y<=73;y++){
   var pos=new BlockPos(x,y,2048);
   check(w.getBlockState(pos).getCollisionShape(w,pos).isEmpty()&&w.getBlockState(new BlockPos(x,71,2048)).isFaceSturdy(w,new BlockPos(x,71,2048),Direction.UP),"blocked passage "+pos);
  }
  var cons=ArenaPhaseBridge.class.getDeclaredConstructor(ArenaPhaseBridge.Plan.class,long.class,Path.class);cons.setAccessible(true);
  var b=cons.newInstance(plan,71L,dir);
  var flag=b.getClass().getDeclaredField("ready");flag.setAccessible(true);flag.set(b,true);
  var prepare=b.getClass().getDeclaredMethod("prepare",ServerLevel.class);prepare.setAccessible(true);prepare.invoke(b,w);
  var remove=b.getClass().getDeclaredMethod("remove",ServerLevel.class,int.class,int.class,boolean.class);remove.setAccessible(true);
  for(int section=1;section<=8;section++)for(int t=0;t<14;t++)remove.invoke(b,w,section,192,false);
  for(var c:plan.cells())check(w.getBlockState(c.pos()).isAir(),"incomplete collapse");
  var restore=b.getClass().getDeclaredMethod("restore",ServerLevel.class);restore.setAccessible(true);restore.invoke(b,w);
  for(var c:plan.cells())check(w.getBlockState(c.pos()).equals(c.before()),"restore mismatch");
  var center=FinalRoomPortal.center;var gate=FinalRoomPortal.gate;
  check(!FinalRoomPortal.openIfReady(w,center,gate),"portal before gate");
  for(var pos:plan.gates())w.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
  check(FinalRoomPortal.openIfReady(w,center,gate),"portal");
  int count=0;for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
   var pos=center.offset(x,0,z);check(w.getBlockState(pos).is(Blocks.END_PORTAL),"bad portal cell");
   w.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());count++;
  }
  for(var pos:plan.gates())w.setBlockAndUpdate(pos,Blocks.IRON_BLOCK.defaultBlockState());
  System.out.println("MAP_NATIVE GEOMETRY cutAndRestore="+plan.cells().size()+" portal="+count+" approach=104");
 }
 public void onInitializeServer(){if(!Files.isRegularFile(Path.of("private-practice-upper-test.marker")))return;ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){
  if(done||s.getTickCount()<25)return;
  try{
   var w=s.overworld();var r=RiftService.get();int t=s.getTickCount();
   check("127.0.0.1".equals(s.getLocalIp())&&Files.exists(Path.of("loopback-fixture.marker")),"lab only");
   check(t<14500,"timeout "+stage+" "+r.statusLine()+" hall="+HallRun.hall+" stage="+(q==null?-1:HallRun.stage(q.p)));
   if(stage==0){
    check(HallRun.enabled&&DungeonRiftEntry.mapped(w),"route not loaded");
    geometry(w,r);
    f.w=w;q=f.connect(s,"RouteTester",new Vec3(1945.5,72,2023.5));f.kit(q.p);q.p.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(new net.fabricmc.fabric.impl.networking.RegistrationPayload(net.fabricmc.fabric.impl.networking.RegistrationPayload.REGISTER,List.of(ArenaFrame.ID.id(),me.copimine.fabric.Protocol.State.ID.id(),me.copimine.fabric.SealSceneFrame.ID.id(),me.copimine.fabric.SealVictoryFrame.ID.id(),me.copimine.fabric.SealTentacleStrikeFrame.TYPE.id(),me.copimine.ivabyss.VaultFrame.ID.id(),me.copimine.ivabyss.AbyssFrame.ID.id(),me.copimine.fabric.OverloadSceneFrame.ID.id(),me.copimine.fabric.InfernoFrame.ID.id(),me.copimine.fabric.GuardianGeyserFrame.TYPE.id(),me.copimine.fabric.HealSeverWire.Frame.TYPE.id()))));stage=1;
    s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 90");
    return;
   }
   f.drain(q);q.p.doTick();var p=q.p;check(p.isAlive(),"tester died");
   if(stage==1||stage==2){
    for(var mob:List.copyOf(HallRun.sentries))if(mob.isAlive())mob.hurtServer(w,w.damageSources().playerAttack(p),100);
    if(HallRun.stage(p)==1&&stage==1){stage=2;p.connection.teleport(1945.5,72,2074.5,0,0);}
    if(HallRun.stage(p)==2&&stage==2){
     check(HallRun.hasShard(p),"no personal shard");
     stage=3;from=t;p.connection.teleport(2047.5,72,2048.5,0,0);
    }
    return;
   }
   if(stage==3&&t-from>30){
    int slot=-1;
    for(int i=0;i<9;i++)if(HallRun.own(p,p.getInventory().getItem(i)))slot=i;
    check(slot>=0,"shard slot");p.getInventory().setSelectedSlot(slot);
    var a=DungeonRiftEntry.plan.altar();
    var hit=new BlockHitResult(Vec3.atCenterOf(a),Direction.UP,a,false);
    var use=UseBlockCallback.EVENT.invoker().interact(p,w,InteractionHand.MAIN_HAND,hit);
    check(HallRun.stage(p)==3&&!HallRun.hasShard(p),"pledge "+use);
    p.connection.teleport(2053.5,72,2048.5,0,0);stage=4;from=t;return;
   }
   if(stage==4&&t-from==85){check(DungeonRiftEntry.charge>0,"not charging");p.connection.teleport(2056.5,72,2048.5,0,0);}
   if(stage==4&&t-from==100){check(DungeonRiftEntry.charge==0&&!r.active(),"not reset");p.connection.teleport(2053.5,72,2048.5,0,0);}
   if(stage==4&&r.active()){
    check(t-from>=300&&HallRun.stage(p)==4&&r.state().official,"ritual bypass");
    stage=5;from=t;System.out.println("MAP_NATIVE RITUAL holds=200 reset=true "+r.statusLine());
   }
   if(stage==5&&t-from>75){
    check(r.phase()!=EventPhase.RECOVERY_REQUIRED&&r.wave()==1,"wave not started "+r.statusLine());
    System.out.println("MAP_NATIVE PASS halls=2 admission=1 wave=1 official=true");stage=6;from=t;
    check(r.boss(p,2)==1&&!r.state().official,"public practice not accepted");NativeUpperForgeObserver.load();System.out.println("R104I_ROUTED_PRACTICE_START userPublicPractice=true originalParticipant="+r.bossParticipant(p));
    s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 260");
   }
   if(stage==6){
    if(askedReset){if(t-resetAt<75)return;var m=ColdUpperProbe.read(w);System.out.println("R104I_ROUTED_PRACTICE_FINAL "+m+" phase="+r.phase()+" wal="+Files.exists(ColdUpperProbe.WAL));check(m.orig()==9113&&m.hot()==0&&m.pMatch()==33&&m.shut()==35&&m.portal()==0&&m.frames()==12&&!Files.exists(ColdUpperProbe.WAL),"final practice geometry not restored");System.out.println("R104I_ROUTED_PRACTICE_PASS restored=9113 neighbors=33 gates=35 dormant=9 frames=12");done=true;s.halt(false);return;}
    if(!upperWasFullyHot&&FurnaceLease.leased&&t%20==0&&NativeUpperForgeObserver.total(NativeUpperForgeObserver.count(w,true))==9113){upperWasFullyHot=true;System.out.println("R104I_ROUTED_FULL upper=9113");}
    if(upperWasFullyHot&&r.bossMob()!=null&&r.bossMob().phase()==3&&r.arena().radius()==58&&r.bossVulnerable(r.bossMob())&&t%30==0){var m=ColdUpperProbe.read(w);if(m.air()==9113){System.out.println("R104I_ROUTED_PRACTICE_IV_OPEN "+m);int k=r.stop(p);System.out.println("R104I_ROUTED_PUBLIC_STOP result="+k+" phase="+r.phase());askedReset=true;resetAt=t;return;}}

    check(r.phase()!=EventPhase.RECOVERY_REQUIRED,"unexpected recovery "+r.statusLine());
    var actor=r.bossMob();
    if(actor!=null&&actor.phase()==3&&r.bossVulnerable(actor))vaultTicks++;
    p.setHealth(p.getMaxHealth());p.getFoodData().setFoodLevel(20);
    if(t%250==0)System.out.println("MAP_NATIVE BOSS tick="+t+" phase="+r.phase()+" radius="+r.bossArena().radius()+" player="+p.position()+" actor="+(r.bossMob()==null?"none":r.bossMob().phase()+"/"+r.bossMob().cast()+"/"+r.bossMob().getHealth()+"/"+r.bossMob().position()));
    if(r.phase()==EventPhase.UNLOCKED){
     if(unlocked<0){unlocked=t;p.connection.teleport(2112.5,72,2048.5,0,0);}
     if(t-unlocked<60)return;
     check(FinalRoomPortal.complete&&fourth>0&&me.copimine.fabric.world.WorldModule.endOpen(),"physical victory portal failed");
     check(VictoryGateRuntime.nativeOpened==35,"gate count "+VictoryGateRuntime.nativeOpened);
     for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)check(w.getBlockState(FinalRoomPortal.center.offset(x,0,z)).is(Blocks.END_PORTAL),"bad portal");
     System.out.println("MAP_NATIVE VICTORY PASS portal=9 gates=35 official="+r.state().official+" radius="+r.bossArena().radius());
     stage=7;from=t;
     p.connection.teleport(2116.5,72.05,2048.5,0,0);
     return;
    }
    var g=r.bossMob();if(g==null)return;
    if(g.phase()==3&&fourth<0)fourth=t;
    if(g.phase()==3){
     var scene=(SealSceneDirector)field(r,"sealScene");
     if(scene.running()&&scene.age()>=443&&scene.age()<448){
      var proofs=(Map<?,?>)field(RoundStageHooks.class,"PROOFS");
      var stageInfo=proofs.get(field(r,"presentation"));
      var decor=(me.copimine.fabric.SealSceneFractureFrame)field(stageInfo,"decor");
      var frame=scene.frame();
      var land=new Vec3(frame.landX(),frame.landY(),frame.landZ());
      System.out.println("MAP_PROOF age="+scene.age()+" stale="+(w.getGameTime()-decor.tick())+" land="+land+" valid="+((java.lang.reflect.Method)field(RoundStageHooks.class,"LANDABLE")).invoke(null,w,g,land));
      for(var spot:decor.anchors()){
       var at=new BlockPos(spot.x(),spot.y(),spot.z());
       var supported=((java.lang.reflect.Method)field(RoundStageHooks.class,"SUPPORTED")).invoke(null,w,at.above(),g);
       if(!at.equals(supported))System.out.println("MAP_ANCHOR_BAD "+at+" world="+w.getBlockState(at)+" found="+supported);
      }
     }
    }
    if(t%200==0)System.out.println("R104_COMBAT_DIAG phase="+g.phase()+" hp="+g.getHealth()+" canHit="+r.bossVulnerable(g)+" member="+r.bossParticipant(p)+" immunity="+g.isInvulnerable()+" distance="+p.distanceTo(g)+" rayAndReach="+WalkToTarget.canStrike(w,p,g)+" gameTick="+t+" from="+from+" actorPos="+g.position());
    if(!r.bossVulnerable(g))return;
    if(g.phase()==2&&t-from<3600)return;
    if(g.phase()==3&&vaultTicks<1050){
     check(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,ArenaFrame.ID),"vault payload missing");
     // The separate, optional positioning witness measures the actual before/after health
     // around ArenaResonance.sectors. Alternate adjacent safe/unsafe spaces without any pickups.
     return;
    }
    if(g.phase()==3&&t-fourth<1100)return;
    p.getInventory().setSelectedSlot(0);
    if(retake>0&&g.phase()<=2){
     WalkToTarget.recenter(w,p,r.bossArena(),t);retake--;if(retake==0)WalkToTarget.routes.remove(p.getUUID());return;
    }
    WalkToTarget.walk(w,p,g,t);
    if(t%12==0&&WalkToTarget.canStrike(w,p,g)){
     float before=g.getHealth();boolean landed=g.hurtServer(w,w.damageSources().playerAttack(p),65f);
     if(g.getHealth()<before-.001)stalledHits=0;else if(++stalledHits>=6&&g.phase()<=2){System.out.println("R104_QA_REPOSITION legalHit="+landed+" unchangedHealth="+before+" at="+p.position());stalledHits=0;retake=84;WalkToTarget.retreats.remove(p.getUUID());}
    }
   }
   if(stage==7){
    if(p.level()!=w){System.out.println("MAP_NATIVE CROSS "+p.level().dimension().identifier());done=true;s.halt(false);}
    else check(t-from<240,"no end traversal");
   }
  }catch(Throwable e){e.printStackTrace();System.out.println("MAP_NATIVE FAIL "+e);done=true;s.halt(false);}
 }
}
