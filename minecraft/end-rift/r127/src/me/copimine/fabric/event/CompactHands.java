package me.copimine.fabric.event;
import java.util.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.*;import net.minecraft.world.entity.*;import me.copimine.fabric.RiftMobs.Guardian;
/** R127 hardened IV close grip: fixes stale ready/boss state across practice re-runs and tick resets; zero visual changes. */
public final class CompactHands{
 public static final int CAST=35; static long generation=Long.MIN_VALUE,ready,start;static Guardian boss;static UUID target;static float yaw;static LastSealController.Cast grip;static boolean released;
 static boolean valid(RiftService r,ServerLevel w,ServerPlayer p){return p!=null&&p.level()==w&&p.isAlive()&&!p.isSpectator()&&!p.isCreative()&&r.bossParticipant(p);}
 static Vec3 palm(Guardian g,int age){double[] v=BakedPalm.XYZ[Math.clamp(age,0,100)];double a=Math.toRadians(yaw);return g.position().add(v[0]*Math.cos(a)-v[2]*Math.sin(a),v[1],v[0]*Math.sin(a)+v[2]*Math.cos(a));}
 static void clear(LastSealController lc){if(grip!=null&&grip.held&&lc!=null)lc.releaseHeld(grip);grip=null;target=null;boss=null;released=false;}
 public static void endTick(Guardian g){if(g==null||g.phase()!=3||!(g.level() instanceof ServerLevel w))return;var r=RiftService.get();if(r==null||r.state()==null||r.bossMob()!=g)return;var lc=RaidHands.controller();if(lc==null)return;boolean close=grip!=null&&boss==g;boolean ring=lc.cast!=null&&lc.cast.family==LastSealController.Family.RING_WAVES;if(!close&&!ring)return;
 var c=close?grip.root:lc.cast.root;var box=g.getBoundingBox().move(c.subtract(g.position()));if(!w.noBlockCollision(g,box)||w.containsAnyLiquid(box))return;g.setPos(c.x,c.y,c.z);g.setDeltaMovement(Vec3.ZERO);}
 static boolean tick(LastSealController lc,ServerLevel w,Guardian g){var r=RiftService.get();if(r==null||r.state()==null||g==null){clear(lc);return false;}long t=r.bossTick();
 if(g.phase()!=3||r.phase()!=me.copimine.endevent.domain.EventPhase.BOSS_ACTIVE){clear(lc);return false;}
 if(lc.cast!=null&&lc.cast.family==LastSealController.Family.RING_WAVES){
   var center=lc.cast.root;var box=g.getBoundingBox().move(center.subtract(g.position()));if(w.noBlockCollision(g,box)&&!w.containsAnyLiquid(box)){
      r.holdBoss(g);g.setPos(center.x,center.y,center.z);g.setDeltaMovement(Vec3.ZERO);g.getNavigation().stop();g.getMoveControl().setWantedPosition(center.x,center.y,center.z,0);
   }else{lc.cleanup();}return false;
 }
 // Reset cooldown & stale references when generation changes, boss entity changes, or bossTick restarts!
 if(generation!=r.state().generation||(boss!=null&&boss!=g)||(ready>t+600L)){clear(lc);generation=r.state().generation;ready=t+30;}
 if(grip==null){if(t<ready||lc.active()||t%4!=0)return false;ServerPlayer p=r.bossPlayers().stream().filter(x->valid(r,w,x)&&x.distanceToSqr(g)<=5.2*5.2&&g.hasLineOfSight(x)).min(Comparator.comparingDouble(g::distanceToSqr)).orElse(null);if(p==null)return false;
  Vec3 v=p.position().subtract(g.position()).multiply(1,0,1);if(v.lengthSqr()<.04)return false;grip=new LastSealController.Cast();grip.family=LastSealController.Family.GRAB_THROW;grip.direction=v.normalize();grip.target=target=p.getUUID();grip.root=g.position();grip.start=start=t;grip.warn=10;grip.active=40;grip.recover=30;released=false;boss=g;yaw=(float)Math.toDegrees(Math.atan2(-v.x,v.z));g.cast(CAST,80);ready=t+10+40+48+LastSealController.Family.GRAB_THROW.cooldown;if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_HAND_START target="+p.getId());}
 int age=(int)(t-start);if(age<0||age>=80){clear(lc);g.cast(0,0);return false;}
 var p=r.bossPlayer(target);if(!valid(r,w,p)){clear(lc);g.cast(0,0);return false;}
 var holdBox=g.getBoundingBox().move(grip.root.subtract(g.position()));if(!w.noBlockCollision(g,holdBox)||w.containsAnyLiquid(holdBox)){clear(lc);g.cast(0,0);return false;}g.setPos(grip.root.x,grip.root.y,grip.root.z);r.holdBoss(g);g.setYRot(yaw);g.setYBodyRot(yaw);g.setYHeadRot(yaw);lc.tickThrowLease(w,grip,t);
 var hand=palm(g,age);
 if(!grip.held&&!released&&age>=10&&age<=12){
  if(g.hasLineOfSight(p)&&p.getBoundingBox().inflate(.30).contains(hand)&&r.bossClear(g,g.getEyePosition(),hand)){grip.held=true;grip.heldPlayer=target;grip.holdStart=t;grip.holdEnd=start+50;if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_HAND_CONTACT target="+p.getId()+" hand="+hand);}
 }
 if(grip.held){if(age>=50){boolean ok=lc.throwHeld(grip,p,g);if(!ok)lc.releaseHeld(grip);released=true;if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_HAND_RELEASE nativeThrow="+ok);}
 else{Vec3 v=hand.subtract(p.position().add(0,p.getBbHeight()*.6,0)).scale(HandThrowFollow.gain(age));AABB motion=p.getBoundingBox().expandTowards(v);
 if(v.lengthSqr()>2.2||!r.bossClear(g,g.getEyePosition(),hand)||!lc.throwVolume(w,motion)||!w.noCollision(p,motion)){lc.releaseHeld(grip);released=true;}
 else{p.setDeltaMovement(v);p.resetFallDistance();p.syncVelocity=true;}}}
 return true;}
}
