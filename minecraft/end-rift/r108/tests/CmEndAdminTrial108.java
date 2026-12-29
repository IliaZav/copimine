package me.copimine.fabric.event;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.RiftMobs.*;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
public final class CmEndAdminTrial108 implements DedicatedServerModInitializer {
 final PersonalWaveReviewServer f=new PersonalWaveReviewServer();
 PersonalWaveReviewServer.Peer q;boolean done;
 int stage=0,from,wave=1,phase=1,sceneFrames,victoryFrames;
 BlockPos original,moved;
 static void ck(boolean ok,String name){if(!ok)throw new AssertionError(name);}
 void cmd(MinecraftServer s,String c){
    s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack(),c);
    for(Object msg:q.c.outboundMessages())if(msg instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket cp)System.out.println("CMEND_COMMAND "+c+" => "+cp.content().getString());
 }
 void look(MinecraftServer s,BlockPos a,boolean existing){
   var p=q.p;double y=(existing?a.getY():a.getY()+1);
   p.connection.teleport(a.getX()+.5,y,a.getZ()+2.5,180,35);
   p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,new Vec3(a.getX()+.5,a.getY()+(existing?.5:.95),a.getZ()+.5));
 }
 void connect(MinecraftServer s,RiftService r){
   f.w=s.overworld();var a=r.arena().core();
   q=f.connect(s,"CmAdmin108",new Vec3(a.getX()+.5,a.getY(),a.getZ()+2.5));f.kit(q.p);
   q.p.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(new net.fabricmc.fabric.impl.networking.RegistrationPayload(net.fabricmc.fabric.impl.networking.RegistrationPayload.REGISTER,CmEndTrial108.registeredChannels())));
   s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"op CmAdmin108");
 }
 void sniff(){for(Object message:q.c.outboundMessages())if(message instanceof ClientboundCustomPayloadPacket cp){
   if(cp.payload() instanceof me.copimine.fabric.SealSceneFrame)sceneFrames++;
   if(cp.payload() instanceof me.copimine.fabric.SealVictoryFrame)victoryFrames++;
 }}
 void success(MinecraftServer s){done=true;s.halt(false);}
 @Override public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){
  if(done||s.getTickCount()<25)return;
  try{
   ck("127.0.0.1".equals(s.getLocalIp())&&Files.exists(Path.of("loopback-fixture.marker")),"lab only");
   var r=RiftService.get();var w=s.overworld();int t=s.getTickCount();ck(t<18000,"admin timeout stage="+stage+" "+r.statusLine());
   if(stage==0){
    CmEndCommands.routeEnabled();ck(DungeonRiftEntry.mapped(w),"route not loaded");
    for(int x=125;x<=130;x++)for(int z=125;z<=130;z++)w.getChunk(x,z);
    connect(s,r);original=r.arena().core();
    if("1".equals(System.getenv("CMEND_ADMIN_COLD"))){
      ck(original.equals(new BlockPos(2049,72,2048))&&CmEndCommands.planned(1)==10,"relocated core/count lost on restart");
      stage=90;from=t;return;
    }
    look(s,original,true);System.out.println("CMEND_PICK "+q.p.pick(12.0,1.0f,false)+" at="+q.p.position()+" core="+w.getBlockState(original));cmd(s,"cmend core set 10");ck(r.phase()==EventPhase.COLLECTING && !r.active(),"set before admin jump");
    s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 160");
    stage=1;from=t;return;
   }
   sniff();f.drain(q);q.p.doTick();ck(q.p.isAlive(),"fixture player died");q.p.setHealth(q.p.getMaxHealth());q.p.getFoodData().setFoodLevel(20);
   if(stage==1 && t-from>25){
     cmd(s,"cmend wave "+wave);ck(r.active()&&r.wave()==wave&&!r.state().official&&r.state().roster.size()==1,"native jump wave "+wave+" "+r.statusLine());
     System.out.println("CMEND_ADMIN_WAVE "+wave+" PASS");stage=2;from=t;return;
   }
   if(stage==2 && t-from>30){
     if(wave<7){cmd(s,"cmend stop");ck(!r.active(),"stop failed");wave++;stage=1;from=t;return;}
     // Reset from a genuinely active rehearsal; no stale pledges or visible altar/runes survive.
     cmd(s,"cmend core delete");ck(!r.active()&&r.state()==null&&DungeonRiftEntry.stages.isEmpty()&&!CmEndCommands.routeEnabled(),"delete active event");
     ck(!w.getBlockState(original).is(net.minecraft.world.level.block.Blocks.LODESTONE),"deleted altar remains");
     cmd(s,"cmend wave 1");ck(!r.active(),"deleted core allowed admin start");
     System.out.println("CMEND_ADMIN_DELETE PASS active reset, start refused until new core");
     // Choose a neighbouring real floor tile by raycast.
     var target=original.east();look(s,target.below(),false);cmd(s,"cmend core set 10");
     ck(r.arena().core().equals(target)&&r.arena().radius()==34&&r.phase()==EventPhase.COLLECTING,"gaze relocation core "+r.arena().core());
     moved=target;System.out.println("CMEND_GAZE_RELOCATE PASS radius=34");
     stage=3;from=t;return;
   }
   if(stage==3&&t-from>30){
     cmd(s,"cmend phase "+phase);
     ck(r.active()&&(phase==4?r.phase()==EventPhase.BOSS_CINEMATIC:r.state().bossPhase==phase-1)&&!r.state().official&&r.state().roster.size()==1,"phase jump "+phase+" "+r.statusLine());
     System.out.println("CMEND_ADMIN_PHASE "+phase+" PASS");
     stage=4;from=t;return;
   }
   if(stage==4&&t-from>330){
     if(phase<4){ck(r.bossMob()!=null,"boss model missing phase="+phase);cmd(s,"cmend stop");ck(!r.active(),"stop boss phase");phase++;stage=3;from=t;return;}
     // Phase IV must use the existing transformation presentation, not a new mechanic.
     if(r.phase()==EventPhase.BOSS_ACTIVE&&r.bossMob()!=null&&r.bossMob().phase()==3&&r.bossVulnerable(r.bossMob())){
       ck(sceneFrames>0,"admin jump skipped last seal animation payload");
       System.out.println("CMEND_LAST_SEAL_PREVIEW PASS sceneFrames="+sceneFrames);
       stage=5;from=t;
     }
     return;
   }
   if(stage==5){
    if(r.phase()==EventPhase.BOSS_FINISH){stage=6;from=t;System.out.println("CMEND_BOSS_FINISH START");return;}
    var g=r.bossMob();if(g==null)return;
    if(r.bossVulnerable(g)&&t%7==0){
      var at=g.position().add(2.2,0,0);
      if(w.noBlockCollision(q.p,q.p.getBoundingBox().move(at.subtract(q.p.position()))))q.p.connection.teleport(at.x,at.y,at.z,90,0);
      if(q.p.distanceTo(g)<4)g.hurtServer(w,w.damageSources().playerAttack(q.p),140f);
    }
    return;
   }
   if(stage==6&&!r.active()){
     ck(victoryFrames>0,"practice victory animation missing");
     ck(r.phase()!=EventPhase.UNLOCKED,"practice unexpectedly unlocked real End");
     System.out.println("CMEND_VICTORY_PREVIEW PASS frames="+victoryFrames+" realUnlock=false");
     cmd(s,"cmend stop");ck(!r.active(),"final stop");if(w.getBlockState(moved).is(net.minecraft.world.level.block.Blocks.LODESTONE))look(s,moved,true);else look(s,moved.below(),false);cmd(s,"cmend core set 10");
     ck(r.arena().core().equals(moved),"persistent assigned altar");
     success(s);return;
   }
   if(stage==90&&t-from>40){
     var cores=w.getEntitiesOfClass(Core.class,new AABB(original).inflate(3),c->c.entityTags().contains("copimine.cmend.idle_core"));
     ck(r.phase()==EventPhase.COLLECTING&&!r.active()&&cores.size()==1&&DungeonRiftEntry.plan.altar().equals(original),"cold core/model/route inconsistent");
     System.out.println("CMEND_COLD_PERSIST PASS");
     cmd(s,"cmend core delete");ck(!CmEndCommands.routeEnabled()&&!r.active()&&DungeonRiftEntry.stages.isEmpty(),"cold delete failed");
     success(s);
   }
  }catch(Throwable ex){System.out.println("CMEND_ADMIN FAIL "+ex);ex.printStackTrace(System.out);success(s);}
 }
}
