package me.copimine.fabric.event;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import me.copimine.fabric.*;
import me.copimine.fabric.anticheat.FixturePeer;
import java.nio.file.*;import java.util.*;

public final class Boss140Trial implements DedicatedServerModInitializer {
 final PersonalWaveReviewServer f=new PersonalWaveReviewServer(); final RiftService r=RiftService.get();
 final ArrayList<PersonalWaveReviewServer.Peer> peers=new ArrayList<>(); final boolean newer=Boolean.getBoolean("r139.new");
 PersonalWaveReviewServer.Peer outsider;
 final Map<UUID,List<GuardianHull.Lease>> hullPackets=new HashMap<>();
 boolean anchorHullTest;int hullChecks;
 int stage,at,active,warning,armorHits,bareHits,misses,lastArmor=-1,lastBare=-1; boolean done,knockTest,damageTest;Vec3 seat; float armorPeak,barePeak;
 void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
 void step(int n,int now){stage=n;at=now;System.out.println("BOSS_QA_STAGE="+n+" now="+now);}
 void inspectHull(PersonalWaveReviewServer.Peer q,Object packet){if(packet instanceof ClientboundBundlePacket b){for(var p:b.subPackets())inspectHull(q,p);return;}if(packet instanceof ClientboundCustomPayloadPacket a&&a.payload() instanceof GuardianHull.Lease lease)hullPackets.computeIfAbsent(q.p.getUUID(),k->new ArrayList<>()).add(lease);}
 void capture(PersonalWaveReviewServer.Peer q){for(Object p:q.c.outboundMessages())inspectHull(q,p);}
 void tp(PersonalWaveReviewServer.Peer q,Vec3 p){q.p.connection.teleport(p.x,p.y,p.z,0,0);capture(q);f.drain(q);q.p.setDeltaMovement(Vec3.ZERO);}
 void registerHull(PersonalWaveReviewServer.Peer q){q.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(GuardianHull.ID.id()))));}
 void h(boolean b,String why){hullChecks++;ok(b,why);}
 /** Uses the actual native world entity query and movement resolution, not fabricated collision shape. */
 double probeAxis(ServerLevel w,me.copimine.fabric.RiftMobs.Guardian g,PersonalWaveReviewServer.Peer peer,boolean top,boolean expect){
   var p=peer.p;var b=g.getBoundingBox();double half=p.getBbWidth()*.5;double gap=.40;
   Vec3 orig=p.position(),start=top?new Vec3(g.getX(),b.maxY+gap,g.getZ()):new Vec3(b.maxX+half+gap,b.minY+.13,g.getZ());
   tp(peer,start);var nativeBox=p.getBoundingBox();Vec3 want=top?new Vec3(0,-.90,0):new Vec3(-.90,0,0);
   h(!nativeBox.intersects(b)&&nativeBox.expandTowards(want).intersects(b),"unrepresentative hull fixture "+nativeBox+" / "+b);
   var colliders=w.getEntityCollisions(p,nativeBox.expandTowards(want));boolean actual=colliders.stream().anyMatch(x->x.bounds().equals(b));
   h(actual==expect,"native entity collider for "+p.getGameProfile().name()+" cast="+g.cast()+" top="+top+" expected="+expect+" actual="+actual+" shapes="+colliders.size());
   var resolved=Entity.collideBoundingBox(p,want,nativeBox,w,colliders);double step=top?-resolved.y:-resolved.x;
   h(Math.abs(step-(expect?gap:.90))<.015,"native resolution wrong: "+step+" top="+top+" expected="+expect);
   p.move(MoverType.SELF,want);double actualStep=top?start.y-p.getY():start.x-p.getX();
   h(Math.abs(actualStep-step)<.02,"world movement not hull-clipped "+actualStep+" expected="+step);
   tp(peer,orig);return step;
 }
 void outgoingPush(ServerLevel w,me.copimine.fabric.RiftMobs.Guardian g,PersonalWaveReviewServer.Peer peer,boolean anchored)throws Exception{
   var p=peer.p;var original=p.position();var box=g.getBoundingBox();var oldG=g.position();
   tp(peer,new Vec3(box.maxX-.16,g.getY()+.1,g.getZ()));h(p.getBoundingBox().intersects(box),"passive shove overlap absent");
   h(g.canBeCollidedWith(p)&&p.isPushable(),"native participant collision context absent");g.setDeltaMovement(Vec3.ZERO);p.setDeltaMovement(Vec3.ZERO);
   var m=LivingEntity.class.getDeclaredMethod("doPush",Entity.class);m.setAccessible(true);m.invoke(g,p);
   double outgoing=p.getDeltaMovement().horizontalDistance(),incoming=g.getDeltaMovement().horizontalDistance();
   h(outgoing>.019&&outgoing<.08,"actual guardian outgoing shove lost "+outgoing);h((anchored&&incoming<1e-8)||(!anchored&&incoming>.019),"incorrect guardian receiver push "+incoming+" anchored="+anchored);h(g.position().distanceToSqr(oldG)<1e-8,"push moved directly");
   System.out.println("BOSS_QA_HULL_OUTGOING anchored="+anchored+" sourcePushable="+g.isPushable()+" outgoing="+outgoing+" incoming="+incoming);
   g.setDeltaMovement(Vec3.ZERO);tp(peer,original);
 }
 void naked(ServerPlayer p){for(var s:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))p.setItemSlot(s,ItemStack.EMPTY);}
 void uncool(ServerPlayer p)throws Exception{var c=LivingEntity.class.getDeclaredField("damageCooldownTime");c.setAccessible(true);c.setInt(p,0);p.setInvulnerableTime(0);} void heal(ServerPlayer p){p.setHealth(p.getMaxHealth());p.getFoodData().setFoodLevel(20);}
 public void onInitializeServer(){ok(Files.exists(Path.of("loopback-fixture.marker")),"isolated only"); ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){int now=s.getTickCount();if(done||now<25)return;try{
  for(int i=0;i<peers.size();i++){var q=peers.get(i);if(stage==3&&FirstSealBeam.start>=0){int age=(int)(r.bossTick()-FirstSealBeam.start);var prev=FirstSealBeam.struck.get(q.p.getUUID());if(prev!=null&&i<2&&prev!=(i==0?lastArmor:lastBare)){float loss=q.p.getMaxHealth()-q.p.getHealth();if(i==0){armorHits++;lastArmor=prev;armorPeak=Math.max(armorPeak,loss);}else{bareHits++;lastBare=prev;barePeak=Math.max(barePeak,loss);}ok(age>=40,"beam hurt in warning");}}
   FixturePeer.respond(q.p,q.c,false);capture(q);f.drain(q);q.p.doTick();ok(q.p.isAlive(),"fixture died");heal(q.p);}
  if(outsider!=null){FixturePeer.respond(outsider.p,outsider.c,false);capture(outsider);f.drain(outsider);outsider.p.doTick();heal(outsider.p);}
  if(stage==0){f.build(s);step(1,now);return;}
  if(stage==1){if(now-at<50)return;for(int i=0;i<Integer.getInteger("copimine.test.wave2.members",3);i++){var peer=f.connect(s,"PrismPeer"+i,new Vec3(i*2+.5,63,8.5));f.kit(peer.p);peer.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(Protocol.State.ID.id(),me.copimine.fabric.finalrift.FractureFrame.ID.id(),GuardianGeyserFrame.TYPE.id(),InfernoFrame.ID.id(),OverloadSceneFrame.ID.id(),me.copimine.fabric.hud.GuardianHudFrame.ID.id()))));registerHull(peer);peers.add(peer);}step(2,now);return;}
  var q=peers.getFirst();var w=f.w;
  if(stage==2){if(now-at<75)return;ok(r.boss(q.p,1)==1,"start I");s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 62");step(3,now);return;}
  if(stage==4){if(now-at<8)return;ok(r.boss(q.p,3)==1,"start III");step(5,now);return;}if(stage==6){if(now-at<8)return;System.out.println("BOSS_QA_III_PASS nativeWristLinks=18 actualLash=true cleanup=true");ok(r.boss(q.p,4)==1,"start IV");outsider=f.connect(s,"HullGuest",new Vec3(.5,63,18.5));f.kit(outsider.p);registerHull(outsider);step(7,now);return;}
  if(stage==8){if(now-at<8)return;done=true;System.out.println("BOSS_QA_HULL_PASS checks="+hullChecks+" nativeWorldMovement=true participantAndGuest=true cast16Excluded=true anchoredOutgoingPreserved=true leasesScoped=true");System.out.println("BOSS_QA_PASS");s.halt(false);return;}var g=r.bossMob();if(g==null){ok(now-at<1200,"missing Guardian");return;}
  if(stage==3){
   if(!r.bossVulnerable(g)){ok(now-at<1800,"P1 opening never vulnerable");return;}
   if(!damageTest){
    damageTest=true;
    // Real native damage event for each phase, in identical legal signed roster and armor states.
    var p=q.p;double[] mult=newer?new double[]{1.25,1.25,1.4375,1.30}:new double[]{1,1,1.25,1};
    for(int phase=0;phase<4;phase++){
     g.phase(phase);double expected=6*mult[phase];ok(Math.abs(ForgeRest.outgoing(6,g)-expected)<1e-8,"phase scalar "+phase);ok(ForgeRest.outgoing(6,p)==6,"foreign actor scaled");
     f.kit(p);heal(p);uncool(p);float a=p.getHealth();ok(r.bossDamage(p,g,6),"armored native rejected");float al=a-p.getHealth();
     naked(p);heal(p);uncool(p);a=p.getHealth();ok(r.bossDamage(p,g,6),"bare native rejected");float bl=a-p.getHealth();
     ok(al>0&&bl>al&&bl<20,"armor/native health invalid "+al+"/"+bl);
     System.out.println("BOSS_QA_NATIVE_DAMAGE phase="+(phase+1)+" scalar="+mult[phase]+" armored="+al+" bare="+bl);
    }
    g.phase(0);f.kit(q.p);heal(q.p);if(peers.size()>1)naked(peers.get(1).p);
   }
   if(FirstSealBeam.start<0){
    if(warning>0&&active>0){
     if(newer)ok(!PrismAnchor.held(g)&&g.isPushable(),"anchor stuck after release");
     Vec3 b=g.position();g.move(MoverType.SELF,new Vec3(.22,0,0));ok(g.position().distanceToSqr(b)>.001,"legitimate movement after release denied");
     ok(warning>=30&&active>=350&&armorHits>=3&&(peers.size()==1||bareHits>=3),"real beam samples missing "+warning+"/"+active+" and hits "+armorHits+"/"+bareHits);
     System.out.println("BOSS_QA_PRISM_PASS warningTicks="+warning+" liveTicks="+active+" armorHits="+armorHits+" bareHits="+bareHits+" armorMax="+armorPeak+" bareMax="+barePeak+" release=true");
     if(!newer){done=true;System.out.println("BOSS_QA_PASS");s.halt(false);return;}
     ok(r.stop(q.p)==1,"stop I");step(4,now);return;
    }
    // Keep party within arena, well spaced; real director schedules beam.
    ok(now-at<2200,"P1 beam never started");if(now%40==0)for(int i=0;i<peers.size();i++){double a=i*2.094;tp(peers.get(i),new Vec3(Math.sin(a)*8+.5,63,Math.cos(a)*8+.5));}return;
   }
   int age=(int)(r.bossTick()-FirstSealBeam.start);
   if(age<40){warning++;ok(FirstSealBeam.struck.isEmpty(),"beam damage during tell");}else active++;
   if(seat==null){seat=g.position();if(newer){var a=r.bossArena();ok(Math.abs(g.getX()-a.x())<1e-8&&Math.abs(g.getZ()-a.z())<1e-8,"core not exact "+g.position());}System.out.println("BOSS_QA_SEAT="+seat);}
   if(newer)ok(g.position().distanceToSqr(seat)<1e-8&&PrismAnchor.held(g),"anchor drift tick "+age+" pos "+g.position());
   if(!anchorHullTest&&age>=5){anchorHullTest=true;h(PrismAnchor.held(g)&&g.phase()==0&&g.cast()==1&&!g.isPushable(),"actual prism anchor not held");h(GuardianHull.solid(g,q.p)&&g.canBeCollidedWith(q.p),"phase I anchored hull lost");double side=probeAxis(w,g,q,false,true),top=probeAxis(w,g,q,true,true);outgoingPush(w,g,q,true);System.out.println("BOSS_QA_HULL_ANCHOR side="+side+" top="+top+" castAge="+age);}
   if(!knockTest&&age>=8){
    knockTest=true;Vec3 old=g.position();tp(q,old.add(3.0,0,0));float hp=g.getHealth();boolean hurt=g.hurtServer(w,w.damageSources().playerAttack(q.p),5);ok(hurt&&g.getHealth()<hp,"legal incoming hit lost "+hp+" / "+g.getHealth());
    g.knockback(4,.3,1,w.damageSources().playerAttack(q.p),1f);g.push(2,1,-1);g.push(new Vec3(1,.4,0));g.move(MoverType.SELF,new Vec3(1,.3,0));
    double disp=g.position().distanceTo(old),vel=g.getDeltaMovement().length();if(newer)ok(disp<1e-8&&vel<1e-8,"native push moved anchor "+disp+"/"+vel);
    System.out.println("BOSS_QA_ANCHOR_CONTACT incomingAccepted=true displacement="+disp+" velocity="+vel);
    if(!newer){g.snapTo(old.x,old.y,old.z,g.getYRot(),g.getXRot());g.setDeltaMovement(Vec3.ZERO);}
   }
   if(FinalBeam.aim!=null){
    Vec3 a=FirstSealBeam.socket(g,FirstSealBeam.yaw,age),dir=FinalBeam.direction(),b=FirstSealBeam.clipped(r,g,a,dir);
    double len=a.distanceTo(b);if(len>6 && age<432){
     for(int i=0;i<Math.min(2,peers.size());i++){var p=peers.get(i);double d=Math.min(len-1,5.2+i*2.5);Vec3 pos=a.add(dir.scale(d)).add(0,-p.p.getBbHeight()*.5,0);
      if(pos.y>=62.8&&pos.y<70){tp(p,pos);p.p.setInvulnerableTime(0);}}
     if(peers.size()>2){var perp=new Vec3(-dir.x,0,-dir.z).normalize();var off=seat.add(perp.scale(11));tp(peers.get(2),new Vec3(off.x,63,off.z));if(age>55)ok(!FirstSealBeam.struck.containsKey(peers.get(2).p.getUUID()),"outside beam hit");}
    }
   }
   return;
  }

  if(stage==5){if(!r.bossVulnerable(g)){ok(now-at<1200,"III opening");return;}
   var fld=ForgeRest.class.getDeclaredField("links");fld.setAccessible(true);var els=(Display.ItemDisplay[][])fld.get(null);int living=0;for(var cord:els)for(var el:cord)if(el!=null&&el.isAlive())living++;
   if(living==0){ok(now-at<1400,"idle chain invisible");return;}ok(living==18,"idle links "+living);ok(g.fireImmune()&&!g.displayFireAnimation(),"boss fire");
   int authentic=0;
   for(int cast=8;cast<=11;cast++){
    int peak=KilnMotion.impact(cast);g.cast(cast,90);g.setYRot(0);ForgeChains.oldForward=0;ForgeChains.hit.clear();ForgeChains.bodyHit.remove(q.p.getUUID());
    for(int t=peak-13;t<peak-2;t++)ForgeChains.lash(r,g,cast,t);
    for(int t=peak-2;t<=peak+4;t++){var cords=ForgeChains.cords;var rope=cords[0].nodes.size()>=4?cords[0]:cords[1];if(rope.nodes.size()<4){ForgeChains.lash(r,g,cast,t);continue;}
     var pnt=rope.nodes.get(rope.nodes.size()/2);tp(q,pnt.add(0,-.9,0));q.p.setInvulnerableTime(0);heal(q.p);float hp=q.p.getHealth();ForgeChains.lash(r,g,cast,t);
     if(ForgeChains.hit.contains(q.p.getUUID())&&q.p.getHealth()<hp){float once=q.p.getHealth();q.p.setInvulnerableTime(0);ForgeChains.lash(r,g,cast,t);ok(q.p.getHealth()==once,"duplicate chain hit");authentic++;System.out.println("BOSS_QA_CHAIN_HIT cast="+cast+" actualHealthLoss="+(hp-once)+" repeatSafe=true");break;}
    }
   }
   ok(authentic>=2,"native swept chain contacts "+authentic);ok(r.stop(q.p)==1,"abort III");step(6,now);return;
  }

  if(stage==7){
   if(!r.bossVulnerable(g)||g.cast()!=0){ok(now-at<1800,"phase IV ordinary hull unavailable");return;}
   h(g.phase()==3&&r.bossParticipant(q.p)&&!r.bossParticipant(outsider.p),"genuine roster not isolated");
   List<GuardianHull.Lease> local=hullPackets.getOrDefault(q.p.getUUID(),List.of()).stream().filter(x->x.id()==g.getId()&&x.generation()==r.bossGeneration()).toList();
   if(local.isEmpty()){ok(now-at<1800,"no genuine participant hull lease packet");return;}
   h(local.stream().allMatch(x->x.life()==28)&&hullPackets.getOrDefault(outsider.p.getUUID(),List.of()).isEmpty(),"incorrect recipient lease/lifetime");
   // Keep all non-tested peer entities out of the swept side/top geometry.
   for(int i=1;i<peers.size();i++)tp(peers.get(i),new Vec3(.5+i*4,63,-14.5));
   tp(outsider,new Vec3(.5,63,18.5));
   h(g.isPushable()&&GuardianHull.solid(g,q.p)&&!GuardianHull.solid(g,outsider.p),"ordinary participant hull policy changed");
   double side=probeAxis(w,g,q,false,true),top=probeAxis(w,g,q,true,true);
   double gs=probeAxis(w,g,outsider,false,false),gt=probeAxis(w,g,outsider,true,false);
   outgoingPush(w,g,q,false);
   g.cast(35,40);h(GuardianHull.solid(g,q.p),"cast35 lost body");double c35=probeAxis(w,g,q,false,true);g.cast(5,40);h(GuardianHull.solid(g,q.p),"cast5 lost body");double c5=probeAxis(w,g,q,true,true);
   g.cast(16,40);h(!GuardianHull.solid(g,q.p)&&!g.canBeCollidedWith(q.p),"cast16 wrongly solid");double exs=probeAxis(w,g,q,false,false),ext=probeAxis(w,g,q,true,false);g.cast(0,0);
   h(r.stop(q.p)==1,"stop IV");System.out.println("BOSS_QA_HULL_IV side="+side+" top="+top+" guestSide="+gs+" guestTop="+gt+" cast35="+c35+" cast5="+c5+" cast16Side="+exs+" cast16Top="+ext+" leasePackets="+local.size()+" guestLeasePackets=0");step(8,now);return;
  }
 }catch(Throwable e){e.printStackTrace();done=true;System.out.println("BOSS_QA_FAIL "+e);s.halt(false);}}
}
