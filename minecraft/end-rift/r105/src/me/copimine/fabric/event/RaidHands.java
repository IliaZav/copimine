package me.copimine.fabric.event;

import java.util.*;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import me.copimine.fabric.*;
import me.copimine.fabric.RiftMobs.*;
import me.copimine.fabric.event.LastSealController.*;
import static me.copimine.fabric.event.LastSealController.Family.*;

/** One reservation and one cooldown. Every arm retains its own breakable carrier, target,
 * movement checks, throw lease and release. Runs exclusively on the server thread. */
final class RaidHands {
    static final Map<LastSealController,List<Cast>> groups=new IdentityHashMap<>();
    static boolean overlapping;
    static LastSealController controller(){
        try{return (LastSealController)RiftEffects.SEAL.get(RiftService.get());}
        catch(IllegalAccessException ex){throw new IllegalStateException(ex);}
    }
    static boolean light(Family f){return f==SCATTER||f==ERUPTION;}
    static boolean tick(LastSealController c,ServerLevel w,Guardian g){
        boolean busy=c.tick(w,g);
        return busy&&!light(c.activeFamily());
    }
    // The vanilla director takes precedence during a physical strike. Continue the
    // independent terrain cast without replacing its warning, aim or contact clock.
    static GuardianDirector.Cast parallel(GuardianDirector d){
        var melee=d.active();
        if(melee==null||!melee.skill().physical())return melee;
        var r=RiftService.get();var g=r.bossMob();
        if(g==null||g.phase()!=3)return melee;
        var c=controller();
        if(c==null||!light(c.activeFamily()))return melee;
        overlapping=true;
        try{
            if(Boolean.getBoolean("copimine.test.iv")&&r.bossTick()-melee.start()==1)
                System.out.println("R105_CONCURRENT "+c.activeFamily()+" "+melee.skill());
            c.tick(r.bossWorld(),g);
        }finally{overlapping=false;}
        return melee;
    }
    static void setYRot(Guardian g,float v){if(!overlapping)g.setYRot(v);}
    static void setYHeadRot(Guardian g,float v){if(!overlapping)g.setYHeadRot(v);}
    static void setYBodyRot(Guardian g,float v){if(!overlapping)g.setYBodyRot(v);}
    static void resetCast(Guardian g,int id,int ticks){if(!overlapping)g.cast(id,ticks);}

    static LastSealTerrain.ThrowPlan towardCenter(Vec3 from,AABB box,Vec3 fallback,LastSealTerrain.ThrowSpace space){
        var a=RiftService.get().bossArena();
        var axis=new Vec3(a.x()-from.x,0,a.z()-from.z);
        double length=axis.length();
        if(length<.01)return null;
        axis=axis.normalize();
        LastSealTerrain.ThrowPlan best=null;
        double miss=Double.POSITIVE_INFINITY;
        for(double rise:LastSealTerrain.THROW_RISE)for(double speed:LastSealTerrain.THROW_SPEED){
            var plan=LastSealTerrain.simulate(from,box,axis.scale(speed).add(0,rise,0),space);
            if(plan==null)continue;
            double error=Math.abs(plan.distance()-length);
            if(error<miss){best=plan;miss=error;}
        }
        return best;
    }
    static boolean valid(RiftService r,ServerLevel w,ServerPlayer p){
        return p!=null&&p.level()==w&&p.isAlive()&&!p.isSpectator()&&!p.isCreative()&&!p.isPassenger()&&r.bossParticipant(p);
    }
    static boolean start(LastSealController c,ServerLevel w,Guardian g,ServerPlayer lead,Family family){
        if(family==SWEEP360||family==BEAM)return false;
        var r=RiftService.get();
        if(family==GRAB_THROW&&(!valid(r,w,lead)||!g.hasLineOfSight(lead)))return false;
        if(!PhaseFourRingSupport.preferred(c,w,g,lead,family))return false;
        if(family!=GRAB_THROW)return true;
        var first=c.cast;
        var arms=new ArrayList<Cast>(4);arms.add(first);
        groups.put(c,arms);
        var party=new ArrayList<>(r.bossPlayers());
        party.sort(Comparator.comparingDouble(p->p.distanceToSqr(g)));
        for(var p:party){
            if(arms.size()==4)break;
            if(!valid(r,w,p)||!c.eligible(family,p,g)||!g.hasLineOfSight(p)||
               arms.stream().anyMatch(x->x.target.equals(p.getUUID())))continue;
            double y=r.bossHazardFloor(p.getX(),p.getZ(),p.getY());
            if(!Double.isFinite(y))continue;
            var arm=new Cast();arm.family=family;arm.start=first.start;arm.warn=first.warn;
            arm.active=first.active;arm.recover=first.recover;arm.target=p.getUUID();
            arm.root=new Vec3(p.getX(),y,p.getZ());
            arm.direction=p.position().subtract(g.position()).multiply(1,0,1).normalize();
            var high=arm.root.add(KaguneGrip.hook(arm.direction,1));
            if(c.planThrow(w,p,g,high,arm.direction)==null)continue;
            var tip=c.carrier(w,arm.root.x,y,arm.root.z,21,0,arm.direction.x,arm.direction.z);
            if(tip==null)continue;
            arm.carriers.add(tip);arms.add(arm);c.warn(w,g,arm);
        }
        if(Boolean.getBoolean("copimine.test.iv"))System.out.println("R105_GRIP_START targets="+arms.size());
        return true;
    }
    static boolean gripping(boolean own,LastSealController c,Tentacle t){
        if(own||t==null)return own;
        var arms=groups.get(c);
        return arms!=null&&t.role()==21&&t.isPickable()&&arms.stream().anyMatch(x->x.carriers.contains(t));
    }
    static void advance(LastSealController c,ServerLevel w,Guardian g){
        var arms=groups.get(c);
        if(arms!=null){
            var r=RiftService.get();long now=r.bossTick();var lead=arms.getFirst();
            for(int i=1;i<arms.size();i++){
                var a=arms.get(i);
                c.tickThrowLease(w,a,now);
                if(a.grabRecoveryEnd!=0)continue;
                var tip=a.carriers.getFirst();
                var p=r.bossPlayer(a.target);
                if(!tip.isAlive()||!valid(r,w,p)){c.recoverGrab(a);continue;}
                if(a.held){c.tickHeld(w,g,a,now);continue;}
                if(now<a.start+a.warn)continue;
                if(now>=a.start+a.warn+a.active||!c.canBurst(a.root)||!tip.hasLineOfSight(p)||
                   !SealSpellShape.grab(p.position().subtract(a.root))){
                    c.recoverGrab(a);continue;
                }
                a.held=true;a.heldPlayer=a.target;a.holdStart=now;a.holdEnd=now+40;
                tip.gripStage(1);c.outcome(a,true,a.root);
            }
            if(lead.grabRecoveryEnd==0&&!valid(r,w,r.bossPlayer(lead.target)))c.recoverGrab(lead);
            if(lead.grabRecoveryEnd!=0)for(var a:arms){
                lead.grabRecoveryEnd=Math.max(lead.grabRecoveryEnd,a.grabRecoveryEnd);
                if(a.held||a.grabRecoveryEnd==0)lead.grabRecoveryEnd=Math.max(lead.grabRecoveryEnd,now+1);
            }
        }
        c.advance(w,g);
    }
    static void release(LastSealController c){
        var arms=groups.remove(c);
        if(arms==null)return;
        var lead=arms.getFirst();
        if(Boolean.getBoolean("copimine.test.iv"))
            System.out.println("R105_GRIP_END targets="+arms.size()+" contact="+arms.stream().filter(a->a.contact).count()+" thrown="+arms.stream().filter(a->a.thrown).count());
        for(int i=1;i<arms.size();i++){
            var a=arms.get(i);lead.thrown|=a.thrown;lead.contact|=a.contact;
            c.releaseHeld(a);
            for(var tip:a.carriers)tip.discard();
            a.carriers.clear();
        }
    }
    static List<ArenaFrame.Grip> grips(){
        var arms=groups.get(controller());if(arms==null)return List.of();
        var r=RiftService.get();var result=new ArrayList<ArenaFrame.Grip>(arms.size());
        for(int i=0;i<arms.size();i++){
            var a=arms.get(i);var tip=a.carriers.getFirst();
            var p=r.bossPlayer(a.target);
            result.add(new ArenaFrame.Grip(i,tip.getId(),p==null?-1:p.getId(),a.root,
                tip.isAlive()?tip.gripStage():5,(int)Math.max(0,r.bossTick()-(a.grabRecoveryEnd>0?a.grabRecoveryEnd-a.recover:a.held?a.holdStart:a.start))));
        }
        return result;
    }
}
