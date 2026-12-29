package me.copimine.fabric.event;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.*;
import me.copimine.fabric.*;
import me.copimine.fabric.RiftMobs.*;
import me.copimine.fabric.event.LastSealController.*;
import static me.copimine.fabric.event.LastSealController.Family.*;

/** One reservation and one cooldown. Every arm retains its own breakable carrier, target,
 * movement checks, throw lease and release. Also hosts cascading R=58 eruptions and
 * arbitrates Phase IV arena-scale specials. Runs exclusively on the server thread. */
final class RaidHands {
    static final Map<LastSealController,List<Cast>> groups=new IdentityHashMap<>();
    static final Map<LastSealController,List<CascadeZone>> cascadeZones=new IdentityHashMap<>();
    static final Set<Cast> cascaded=Collections.newSetFromMap(new IdentityHashMap<>());
    static boolean overlapping;

    static final class CascadeZone {
        final Vec3 pos;
        final Tentacle carrier;
        final long strikeTick;
        final Set<UUID> hit;
        boolean fired;
        CascadeZone(Vec3 pos, Tentacle carrier, long strikeTick, Set<UUID> hit) {
            this.pos = pos;
            this.carrier = carrier;
            this.strikeTick = strikeTick;
            this.hit = hit;
        }
    }

    static LastSealController controller(){
        try{return (LastSealController)RiftEffects.SEAL.get(RiftService.get());}
        catch(IllegalAccessException ex){throw new IllegalStateException(ex);}
    }
    static boolean light(Family f){return f==SCATTER||f==ERUPTION;}
    static boolean tick(LastSealController c,ServerLevel w,Guardian g){
        tickCascade(c, w, g);
        if (AbyssalSpecials.activeFamily() != 0) {
            return true;
        }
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
        if(AbyssalSpecials.activeFamily()!=0)return melee;
        var c=controller();
        if(c==null||!light(c.activeFamily()))return melee;
        overlapping=true;
        try{
            if(Boolean.getBoolean("copimine.test.iv")&&r.bossTick()-melee.start()==1)
                System.out.println("R105_CONCURRENT "+c.activeFamily()+" "+melee.skill());
            tickCascade(c,r.bossWorld(),g);
            c.tick(r.bossWorld(),g);
        }finally{overlapping=false;}
        return melee;
    }
    static void setYRot(Guardian g,float v){if(!overlapping)g.setYRot(v);}
    static void setYHeadRot(Guardian g,float v){if(!overlapping)g.setYHeadRot(v);}
    static void setYBodyRot(Guardian g,float v){if(!overlapping)g.setYBodyRot(v);}
    static void resetCast(Guardian g,int id,int ticks){if(!overlapping)g.cast(id,ticks);}

    /** Cascading ERUPTION wrapper invoked via Bind105 redirect inside LastSealController.advance. */
    static void eruption(LastSealController c, Cast cast) {
        c.eruption(cast);
        if (cast == null || !cascaded.add(cast)) return;
        var r = RiftService.get();
        var a = r.bossArena();
        var w = r.bossWorld();
        var g = r.bossMob();
        if (a == null || w == null || g == null || a.radius() < 35 || cast == null || cast.root == null) return;
        var players = r.bossPlayers();
        int extraCount = players.size() <= 5 ? 3 : 5;
        long now = r.bossTick();
        var list = cascadeZones.computeIfAbsent(c, k -> new ArrayList<>());
        var chosen = new ArrayList<Vec3>();
        chosen.add(cast.root);
        for (var z : list) chosen.add(z.pos);
        var center = new Vec3(a.x(), a.y(), a.z());
        int spawned = 0;
        for (int attempt = 0; attempt < extraCount * 8 && spawned < extraCount; attempt++) {
            double ang = (spawned * 2.0 * Math.PI / extraCount) + (attempt * 0.43) + (now & 7) * 0.21;
            double dist = 10.0 + ((attempt * 11 + spawned * 7) % Math.max(12, a.radius() - 16));
            double cx = center.x + Math.cos(ang) * dist;
            double cz = center.z + Math.sin(ang) * dist;
            double y = r.bossHazardFloor(cx, cz, cast.root.y);
            if (!Double.isFinite(y)) continue;
            var candidate = new Vec3(cx, y, cz);
            boolean tooClose = false;
            for (var prev : chosen) {
                if (prev.distanceToSqr(candidate) < 49.0) { tooClose = true; break; }
            }
            if (tooClose) continue;
            Vec3 dir = candidate.subtract(g.position()).multiply(1, 0, 1);
            if (dir.lengthSqr() < 1e-4) dir = new Vec3(1, 0, 0); else dir = dir.normalize();
            var carrier = c.carrier(w, candidate.x, candidate.y, candidate.z, 22, 0, dir.x, dir.z);
            list.add(new CascadeZone(candidate, carrier, now + 10 + spawned * 3, cast.hit));
            chosen.add(candidate);
            w.sendParticles(ParticleTypes.REVERSE_PORTAL, candidate.x, candidate.y + 0.35, candidate.z, 8, 0.7, 0.2, 0.7, 0.03);
            for (var p : players) if (ArenaResonance.live(p, w))
                p.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.55f, 0.65f + spawned * 0.06f);
            spawned++;
        }
        if (Boolean.getBoolean("copimine.test.iv")) {
            System.out.println("R106_ERUPTION_CASCADE zones=" + spawned + " players=" + players.size());
        }
    }

    static void tickCascade(LastSealController c, ServerLevel w, Guardian g) {
        var list = cascadeZones.get(c);
        if (list == null || list.isEmpty()) return;
        var r = RiftService.get();
        long now = r.bossTick();
        var it = list.iterator();
        while (it.hasNext()) {
            var z = it.next();
            if (z.fired) {
                if (z.carrier != null && z.carrier.isAlive()) z.carrier.discard();
                it.remove();
                continue;
            }
            if (now < z.strikeTick) {
                if ((z.strikeTick - now) % 5 == 0) {
                    w.sendParticles(ParticleTypes.END_ROD, z.pos.x, z.pos.y + 0.3, z.pos.z, 2, 0.9, 0.15, 0.9, 0.01);
                }
                continue;
            }
            z.fired = true;
            w.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, z.pos.x, z.pos.y + 0.6, z.pos.z, 18, 1.1, 0.7, 1.1, 0.08);
            w.sendParticles(ParticleTypes.EXPLOSION, z.pos.x, z.pos.y + 0.5, z.pos.z, 2, 0.4, 0.2, 0.4, 0.02);
            for (var p : r.bossPlayers()) {
                if (!ArenaResonance.live(p, w)) continue;
                p.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.7f, 0.72f);
                if (SealSpellShape.eruption(p.position().subtract(z.pos))
                        && r.bossClear(g, z.pos.add(0, 0.45, 0), p.position().add(0, 0.45, 0))
                        && !z.hit.contains(p.getUUID())) {
                    if (r.bossDamage(p, g, 11.0)) z.hit.add(p.getUUID());
                }
            }
            if (z.carrier != null && z.carrier.isAlive()) z.carrier.discard();
            it.remove();
        }
        if (list.isEmpty()) cascadeZones.remove(c);
    }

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
        if(family==SWEEP360||family==BEAM||AbyssalSpecials.activeFamily()!=0)return false;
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
        if (c != null && c.cast != null) cascaded.remove(c.cast);
        var boss = RiftService.get().bossMob();
        if (boss == null || !boss.isAlive() || boss.phase() != 3) {
            var cascades = cascadeZones.remove(c);
            if (cascades != null) {
                for (var z : cascades) if (z.carrier != null && z.carrier.isAlive()) z.carrier.discard();
            }
            cascaded.clear();
        }
        AbyssalSpecials.onCleanup(c);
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
