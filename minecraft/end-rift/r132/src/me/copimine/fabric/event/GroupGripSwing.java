package me.copimine.fabric.event;
import me.copimine.fabric.KaguneGrip;
import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
/** R127 hardened: guards empty carrier list (fixes NoSuchElementException on chunk/entity discard); zero visual changes. */
final class GroupGripSwing{
 record Arc(long hold,double reach){}
 private static final java.util.Map<java.util.UUID,Arc> arcs=new java.util.HashMap<>();
 static void clear(){arcs.clear();}
 static void abandon(java.util.UUID id){
   if(id==null)return;
   arcs.remove(id);
   WallThrowPlanner.pending.remove(id);
   WallThrowPlanner.reserved.remove(id);
 }
 static double arc(LastSealController lc,ServerLevel w,ServerPlayer p,LastSealController.Cast c,Vec3 end,Vec3 heading){
   Arc old=arcs.get(p.getUUID());if(old!=null&&old.hold==c.holdStart)return old.reach;
   if(arcs.size()>40)arcs.clear();
   for(double amp:new double[]{2.65,2.25,1.9,1.55,1.2,.95,.65}){
     boolean ok=true;Vec3 base=p.position();
     for(int i=0;i<=12;i++){double k=i/12.;Vec3 q=end.add(heading.scale(-amp*k)).add(0,.35*k,0);AABB bb=p.getBoundingBox().move(q.subtract(base));
       if(!lc.throwVolume(w,bb)||!w.noCollision(p,bb)){ok=false;break;}}
     if(ok){arcs.put(p.getUUID(),new Arc(c.holdStart,amp));if(Boolean.getBoolean("copimine.test.iv"))System.out.println("IV_GRIP_ARC player="+p.getId()+" amplitude="+amp);return amp;}
   }
   arcs.put(p.getUUID(),new Arc(c.holdStart,.45));return .45;
 }
 static double ease(double u){u=Math.clamp(u,0.,1.);return u*u*(3-2*u);}
 static Vec3 foot(LastSealController lc,ServerLevel w,Guardian g,LastSealController.Cast c,ServerPlayer p,long tick){
   var age=Math.max(0,tick-c.holdStart);
   if(!WallThrowPlanner.enabled())return c.root.add(KaguneGrip.hook(c.direction,age/32.));
   if(age<=22)return c.root.add(KaguneGrip.hook(c.direction,age/22.));
   Vec3 end=c.root.add(KaguneGrip.hook(c.direction,1.0));Vec3 heading=WallThrowPlanner.reserve(lc,w,p,g,end,c.direction).multiply(1,0,1).normalize();
   if(heading.lengthSqr()<.1)return end;
   double k=age<31?ease((age-22.)/9.):1-Math.pow(Math.clamp((age-31.)/9.,0.,1.),2);
   return end.add(heading.scale(-arc(lc,w,p,c,end,heading)*k)).add(0,.35*k,0);
 }
 static double ageGain(long age){return age>=22?.56:.46;}
 static void held(LastSealController lc,ServerLevel w,Guardian g,LastSealController.Cast c,long t){
   if(c==null)return;
   var r=RiftService.get();
   if(lc==null||r==null||c.heldPlayer==null||g==null||!g.isAlive()||g!=r.bossMob()
         ||g.level()!=w||g.phase()!=3||r.phase()!=me.copimine.endevent.domain.EventPhase.BOSS_ACTIVE||t<c.holdStart){
     abandon(c.heldPlayer);
     if(lc!=null)lc.recoverGrab(c);
     return;
   }
   ServerPlayer p=r.bossPlayer(c.heldPlayer);
   if(p==null||p.level()!=w||!r.bossParticipant(p)||!p.isAlive()||p.isSpectator()||p.isCreative()||t>=c.holdEnd+40L){
     abandon(c.heldPlayer);
     lc.recoverGrab(c);return;
   }
   if(t>=c.holdEnd){var id=p.getUUID();boolean thrown=lc.throwHeld(c,p,g);arcs.remove(id);if(!thrown)abandon(id);lc.recoverGrab(c,thrown);return;}
   if(c.carriers!=null&&!c.carriers.isEmpty()){
     var tip=c.carriers.getFirst();
     if(tip!=null&&t>=c.holdEnd-8&&tip.gripStage()!=3)tip.gripStage(3);
   }
   Vec3 desired=foot(lc,w,g,c,p,t),v=desired.subtract(p.position()).scale(ageGain(t-c.holdStart)),motion=v.add(0,.06,0);
   AABB box=p.getBoundingBox().expandTowards(motion);
   if(v.lengthSqr()>2.2||!lc.throwVolume(w,box)||!w.noCollision(p,box)){abandon(c.heldPlayer);lc.recoverGrab(c);return;}
   p.setDeltaMovement(motion);p.resetFallDistance();p.syncVelocity=true;
 }
}
