package me.copimine.fabric.event;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.*;
import me.copimine.fabric.*;
import me.copimine.fabric.RiftMobs.*;
import me.copimine.fabric.event.LastSealController.*;
import static me.copimine.fabric.event.LastSealController.Family.*;

/** One reservation and one cooldown. Every arm retains its own breakable carrier, target,
 * movement checks, throw lease and release. Hosts tactical group AI, cascading R=58 eruptions,
 * outer-ring SCATTER echo volleys, and Phase IV arena-scale special arbitration. */
public final class RaidHands {
    static final Map<LastSealController,List<Cast>> groups=new IdentityHashMap<>();
    static final Map<LastSealController,List<CascadeZone>> cascadeZones=new IdentityHashMap<>();
    static final Set<Cast> cascaded=Collections.newSetFromMap(new IdentityHashMap<>());
    static final Set<Cast> scatteredVolley=Collections.newSetFromMap(new IdentityHashMap<>());
    static boolean overlapping;
    static Family lastChosenFamily;
    static long lastGrabEndTick=-10000L;
    private static long lastTacticalLogTick=-10000L;

    static final class CascadeZone {
        final Vec3 pos;
        final Tentacle carrier;
        final long strikeTick;
        final Set<UUID> hit;
        final double damage;
        final boolean scatter;
        boolean fired;
        CascadeZone(Vec3 pos, Tentacle carrier, long strikeTick, Set<UUID> hit, double damage, boolean scatter) {
            this.pos = pos;
            this.carrier = carrier;
            this.strikeTick = strikeTick;
            this.hit = hit;
            this.damage = damage;
            this.scatter = scatter;
        }
    }

    static LastSealController controller(){
        try{return (LastSealController)RiftEffects.SEAL.get(RiftService.get());}
        catch(IllegalAccessException ex){throw new IllegalStateException(ex);}
    }
    static boolean light(Family f){return f==SCATTER||f==ERUPTION;}

    /** Pure tactical ordering usable both live and in offline tests. */
    public static List<Family> orderForMetrics(List<Family> base, int cursor, int closeCount, int midCount, int farCount, int clusterScore, Family avoidRepeat) {
        var legal = new ArrayList<Family>(4);
        if (base != null) {
            for (var f : base) {
                if (f != null && f != SWEEP360 && f != BEAM && !legal.contains(f)) legal.add(f);
            }
        }
        for (var f : List.of(GRAB_THROW, ERUPTION, SCATTER, RING_WAVES)) {
            if (!legal.contains(f)) legal.add(f);
        }
        List<Family> preferred;
        if (closeCount >= 3 || clusterScore >= 3) {
            // Melee clump: punish with cascading ERUPTION, then break formation with multi-GRAB_THROW
            preferred = List.of(ERUPTION, GRAB_THROW, SCATTER, RING_WAVES);
        } else if (farCount >= 2 && farCount >= closeCount) {
            // Outer-ring kiters: sweep the R=58 perimeter with RING_WAVES, then outer-ring SCATTER volley
            preferred = List.of(RING_WAVES, SCATTER, GRAB_THROW, ERUPTION);
        } else {
            // Balanced / mid spread: rotate authored kagune combo deliberately
            preferred = List.of(GRAB_THROW, SCATTER, ERUPTION, RING_WAVES);
        }
        var out = new ArrayList<Family>(4);
        for (var f : preferred) if (legal.contains(f)) out.add(f);
        if (out.size() > 1 && avoidRepeat != null && out.getFirst() == avoidRepeat) {
            out.remove(0);
            out.add(avoidRepeat);
        } else if (out.size() > 2 && closeCount < 3 && clusterScore < 3 && !(farCount >= 2 && farCount >= closeCount)) {
            Collections.rotate(out, -Math.floorMod(cursor, out.size()));
        }
        return out;
    }

    /** Redirect target for SuperCadence.order(List, int) inside LastSealController.tick. */
    public static List<Family> tacticalOrder(List<Family> base, int cursor) {
        var r = RiftService.get();
        var g = r == null ? null : r.bossMob();
        var ordered = SuperCadence.order(base, cursor);
        if (g == null || g.phase() != 3 || r.bossArena() == null || r.bossArena().radius() < 35) {
            return ordered;
        }
        var players = new ArrayList<ServerPlayer>();
        for (var p : r.bossPlayers()) {
            if (valid(r, r.bossWorld(), p)) players.add(p);
        }
        int close = 0, mid = 0, far = 0, maxCluster = 0;
        for (var p : players) {
            double d = Math.hypot(p.getX() - g.getX(), p.getZ() - g.getZ());
            if (d <= 7.5) close++;
            else if (d <= 24.0) mid++;
            else far++;
            int near = 0;
            for (var q : players) {
                if (p.position().distanceToSqr(q.position()) <= 6.5 * 6.5) near++;
            }
            if (near > maxCluster) maxCluster = near;
        }
        var result = orderForMetrics(ordered, cursor, close, mid, far, maxCluster, lastChosenFamily);
        long now = r.bossTick();
        if (Boolean.getBoolean("copimine.test.iv") && !result.isEmpty() && now - lastTacticalLogTick >= 40) {
            lastTacticalLogTick = now;
            System.out.println("R106_TACTICAL_PICK close=" + close + " mid=" + mid + " far=" + far
                + " cluster=" + maxCluster + " first=" + result.getFirst().name());
        }
        return result;
    }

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
        spawnVolleyZones(c, cast, false);
    }

    /** Outer-ring SCATTER echo volley wrapper invoked via Bind105 redirect inside LastSealController.advance. */
    static void scatter(LastSealController c, Cast cast) {
        c.scatter(cast);
        if (cast == null || !scatteredVolley.add(cast)) return;
        spawnVolleyZones(c, cast, true);
    }

    private static void spawnVolleyZones(LastSealController c, Cast cast, boolean isScatter) {
        var r = RiftService.get();
        var a = r.bossArena();
        var w = r.bossWorld();
        var g = r.bossMob();
        if (a == null || w == null || g == null || a.radius() < 35 || cast.root == null) return;
        var players = r.bossPlayers();
        int enrageBonus = AbyssalSpecials.isEnraged() ? 1 : 0;
        int extraCount = (isScatter ? (players.size() <= 5 ? 4 : 6) : (players.size() <= 5 ? 3 : 5)) + enrageBonus;
        long now = r.bossTick();
        var list = cascadeZones.computeIfAbsent(c, k -> new ArrayList<>());
        var chosen = new ArrayList<Vec3>();
        chosen.add(cast.root);
        for (var z : list) chosen.add(z.pos);
        var center = new Vec3(a.x(), a.y(), a.z());
        int spawned = 0;

        // First bias SCATTER echo shards toward real spread-out players on mid/outer arena
        if (isScatter) {
            var spread = new ArrayList<>(players);
            spread.sort((p1, p2) -> Double.compare(p2.distanceToSqr(g), p1.distanceToSqr(g)));
            for (var p : spread) {
                if (spawned >= extraCount) break;
                if (!valid(r, w, p)) continue;
                double y = r.bossHazardFloor(p.getX(), p.getZ(), p.getY());
                if (!Double.isFinite(y)) continue;
                var candidate = new Vec3(p.getX(), y, p.getZ());
                boolean tooClose = false;
                for (var prev : chosen) if (prev.distanceToSqr(candidate) < 49.0) { tooClose = true; break; }
                if (tooClose) continue;
                addCascadeZone(c, w, g, players, list, chosen, candidate, now + 10 + spawned * 3, cast.hit, 9.5, true, spawned);
                spawned++;
            }
        }

        // Fill remaining slots along wide spokes covering the R=58 arena
        for (int attempt = 0; attempt < extraCount * 8 && spawned < extraCount; attempt++) {
            double ang = (spawned * 2.0 * Math.PI / extraCount) + (attempt * 0.43) + (now & 7) * 0.21;
            double minD = isScatter ? 16.0 : 10.0;
            double span = Math.max(12.0, a.radius() - (isScatter ? 20.0 : 16.0));
            double dist = minD + ((attempt * 11 + spawned * 7) % (int) Math.max(1, span));
            double cx = center.x + Math.cos(ang) * dist;
            double cz = center.z + Math.sin(ang) * dist;
            double y = r.bossHazardFloor(cx, cz, cast.root.y);
            if (!Double.isFinite(y)) continue;
            var candidate = new Vec3(cx, y, cz);
            boolean tooClose = false;
            for (var prev : chosen) if (prev.distanceToSqr(candidate) < 49.0) { tooClose = true; break; }
            if (tooClose) continue;
            addCascadeZone(c, w, g, players, list, chosen, candidate, now + 10 + spawned * 3, cast.hit, isScatter ? 9.5 : 11.0, isScatter, spawned);
            spawned++;
        }
        if (Boolean.getBoolean("copimine.test.iv")) {
            System.out.println((isScatter ? "R106_SCATTER_VOLLEY" : "R106_ERUPTION_CASCADE")
                + " zones=" + spawned + " players=" + players.size());
        }
    }

    private static void addCascadeZone(LastSealController c, ServerLevel w, Guardian g, List<ServerPlayer> players,
                                       List<CascadeZone> list, List<Vec3> chosen, Vec3 candidate, long strikeAt,
                                       Set<UUID> hitSet, double damage, boolean isScatter, int idx) {
        Vec3 dir = candidate.subtract(g.position()).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-4) dir = new Vec3(1, 0, 0); else dir = dir.normalize();
        var carrier = c.carrier(w, candidate.x, candidate.y, candidate.z, 22, 0, dir.x, dir.z);
        list.add(new CascadeZone(candidate, carrier, strikeAt, hitSet, damage, isScatter));
        chosen.add(candidate);
        w.sendParticles(ParticleTypes.REVERSE_PORTAL, candidate.x, candidate.y + 0.4, candidate.z, isScatter ? 10 : 8, 0.75, 0.25, 0.75, 0.04);
        AbyssalSpecials.raidSound(w, players, SoundEvents.AMETHYST_BLOCK_CHIME, 0.72f, (isScatter ? 0.92f : 0.65f) + idx * 0.06f);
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
                if ((z.strikeTick - now) % 4 == 0) {
                    w.sendParticles(z.scatter ? ParticleTypes.PORTAL : ParticleTypes.END_ROD,
                        z.pos.x, z.pos.y + 0.35, z.pos.z, 3, 0.95, 0.2, 0.95, 0.02);
                }
                continue;
            }
            z.fired = true;
            w.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, z.pos.x, z.pos.y + 0.65, z.pos.z, 20, 1.2, 0.75, 1.2, 0.09);
            w.sendParticles(ParticleTypes.EXPLOSION, z.pos.x, z.pos.y + 0.5, z.pos.z, 2, 0.45, 0.2, 0.45, 0.02);
            AbyssalSpecials.raidSound(w, r.bossPlayers(), SoundEvents.GENERIC_EXPLODE.value(), 0.85f, z.scatter ? 0.95f : 0.70f);
            for (var p : r.bossPlayers()) {
                if (!ArenaResonance.live(p, w)) continue;
                boolean hitShape = z.scatter
                    ? SealSpellShape.scatter(p.position().subtract(z.pos))
                    : SealSpellShape.eruption(p.position().subtract(z.pos));
                if (hitShape
                        && r.bossClear(g, z.pos.add(0, 0.45, 0), p.position().add(0, 0.45, 0))
                        && !z.hit.contains(p.getUUID())) {
                    if (r.bossDamage(p, g, z.damage)) z.hit.add(p.getUUID());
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
        lastChosenFamily=family;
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
        // Non-attenuated surround tether audio, warning & spark bursts from the infected back toward all locked targets
        AbyssalSpecials.raidSound(w, r.bossPlayers(), SoundEvents.ENDER_DRAGON_FLAP, 1.05f, 0.62f);
        AbyssalSpecials.raidSound(w, r.bossPlayers(), ForgeChains.sound("block.chain.break"), 0.95f, 0.72f);
        var grabCue = net.minecraft.network.chat.Component.literal(arms.size() > 1
            ? "§d⛓ ЗАХВАТ КАГУНЕ (" + arms.size() + " цели)! Бейте щупальца до броска в центр!"
            : "§d⛓ ЗАХВАТ КАГУНЕ! Уклоняйся или бей щупальце!");
        for (var p : r.bossPlayers()) if (ArenaResonance.live(p, w)) p.sendOverlayMessage(grabCue);
        for(var a:arms){
            if(a.root==null)continue;
            Vec3 from=g.position().add(0,3.2,0);
            for(int k=1;k<=5;k++){
                Vec3 pt=from.lerp(a.root,k/6.0);
                w.sendParticles(ParticleTypes.REVERSE_PORTAL,pt.x,pt.y,pt.z,3,0.18,0.18,0.18,0.03);
            }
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
                w.sendParticles(ParticleTypes.EXPLOSION,a.root.x,a.root.y+0.8,a.root.z,1,0.2,0.2,0.2,0.0);
                w.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,a.root.x,a.root.y+0.6,a.root.z,10,0.45,0.45,0.45,0.06);
                AbyssalSpecials.raidSound(w, r.bossPlayers(), SoundEvents.ANVIL_LAND, 0.85f, 0.72f);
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
        if (c != null && c.cast != null) {
            cascaded.remove(c.cast);
            scatteredVolley.remove(c.cast);
        }
        var boss = RiftService.get().bossMob();
        if (boss == null || !boss.isAlive() || boss.phase() != 3) {
            var cascades = cascadeZones.remove(c);
            if (cascades != null) {
                for (var z : cascades) if (z.carrier != null && z.carrier.isAlive()) z.carrier.discard();
            }
            cascaded.clear();
            scatteredVolley.clear();
            lastChosenFamily = null;
            lastGrabEndTick = -10000L;
        }
        AbyssalSpecials.onCleanup(c);
        var arms=groups.remove(c);
        if(arms==null)return;
        var lead=arms.getFirst();
        if(lead.thrown||arms.stream().anyMatch(a->a.thrown)){
            lastGrabEndTick=RiftService.get().bossTick();
        }
        if(Boolean.getBoolean("copimine.test.iv"))
            System.out.println("R105_GRIP_END targets="+arms.size()+" contact="+arms.stream().filter(a->a.contact).count()+" thrown="+arms.stream().filter(a->a.thrown).count());
        for(int i=1;i<arms.size();i++){
            var a=arms.get(i);lead.thrown|=a.thrown;lead.contact|=a.contact;
            c.releaseHeld(a);
            for(var tip:a.carriers)tip.discard();
            a.carriers.clear();
        }
    }
    /** Extend SignedCreeperImpact protection to the full active raid arena (including y=71 floor & decor anchors). */
    public static List<BlockPos> creeperBlocks(ServerExplosion explosion, List<BlockPos> blocks) {
        var filtered = SignedCreeperImpact.blocks(explosion, blocks);
        if (filtered == null || filtered.isEmpty() || !(explosion.getDirectSourceEntity() instanceof Creeper)) {
            return filtered;
        }
        var r = RiftService.get();
        if (r == null || r.state() == null || !r.active()
                || !SignedCreeperImpact.activePhase(r.phase())
                || r.bossWorld() != explosion.level()
                || r.state().roster.isEmpty()) {
            return filtered;
        }
        var a = r.bossArena() != null ? r.bossArena() : r.arena();
        if (a == null) return filtered;
        double maxR = Math.max(a.radius(), 58) + 6.0;
        double maxRSq = maxR * maxR;
        int minY = (int) Math.floor(a.y()) - 3;
        int maxY = (int) Math.floor(a.y()) + 48;
        ArrayList<BlockPos> kept = null;
        for (int i = 0; i < filtered.size(); i++) {
            var p = filtered.get(i);
            boolean protectedCell = p.getY() >= minY && p.getY() <= maxY
                    && a.distanceSqr(p.getX() + 0.5, p.getZ() + 0.5) <= maxRSq;
            if (protectedCell) {
                if (kept == null) {
                    kept = new ArrayList<>(filtered.size());
                    kept.addAll(filtered.subList(0, i));
                }
            } else if (kept != null) {
                kept.add(p);
            }
        }
        return kept == null ? filtered : kept;
    }

    /** Admin / QA direct trigger for multi-player kagune GRAB_THROW on the expanded Phase IV arena. */
    public static boolean forceGrab(RiftService r) {
        if (r == null || r.bossMob() == null || !r.bossMob().isAlive() || r.bossMob().phase() != 3 || r.bossWorld() == null) return false;
        var c = controller();
        if (c == null) return false;
        var w = r.bossWorld();
        var g = r.bossMob();
        ServerPlayer lead = null;
        double best = Double.MAX_VALUE;
        for (var p : r.bossPlayers()) {
            if (valid(r, w, p) && g.hasLineOfSight(p) && p.distanceToSqr(g) < best) {
                best = p.distanceToSqr(g);
                lead = p;
            }
        }
        if (lead == null) return false;
        if (AbyssalSpecials.activeFamily() != 0) AbyssalSpecials.onCleanup(c);
        c.nextReady = 0;
        lastChosenFamily = null;
        return start(c, w, g, lead, GRAB_THROW);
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
