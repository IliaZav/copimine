package me.copimine.fabric.event;

import java.util.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.*;
import me.copimine.fabric.RiftMobs.Guardian;

/** Authoritative Phase IV arena-scale specials on the R=58 vault:
 *  7 = ABYSSAL_CROSS ("Сходящийся крест разломов": 2 waves rotated 45 deg)
 *  8 = VOID_IMPLOSION ("Схлопывание Бездны": outer ring -> inner core) */
public final class AbyssalSpecials {
    public static final int FAMILY_CROSS = 7;
    public static final int FAMILY_IMPLOSION = 8;

    public static final int CROSS_WARN1 = 45, CROSS_STRIKE1 = 55;
    public static final int CROSS_WARN2 = 85, CROSS_STRIKE2 = 98, CROSS_END = 118;
    public static final int CROSS_CD = 820;
    public static final double CROSS_HALF_WIDTH = 2.1, CROSS_MIN_R = 2.2, CROSS_DAMAGE = 11.0;

    public static final int IMP_OUTER_WARN = 55, IMP_OUTER_END = 65;
    public static final int IMP_INNER_WARN = 110, IMP_INNER_END = 120, IMP_END = 140;
    public static final int IMP_CD = 920;
    public static final double IMP_OUTER_MIN = 30.0, IMP_INNER_MAX = 26.0, IMP_DAMAGE = 12.0;

    private static int activeFamily;
    private static int elapsed;
    private static int nextCrossAt = 460;
    private static int nextImplosionAt = 960;
    private static int lastStarted;
    private static long activeGen = -1;
    private static int hitsWave1, hitsWave2;
    private static final Set<UUID> struck1 = new HashSet<>();
    private static final Set<UUID> struck2 = new HashSet<>();

    private AbyssalSpecials() {}

    public static int activeFamily() { return activeFamily; }
    public static int elapsed() { return elapsed; }

    public static SealClock clock() {
        if (activeFamily == FAMILY_CROSS) {
            return new SealClock(elapsed, CROSS_WARN1, CROSS_STRIKE2 - CROSS_WARN1, CROSS_END - CROSS_STRIKE2, new Vec3(1, 0, 0));
        }
        if (activeFamily == FAMILY_IMPLOSION) {
            return new SealClock(elapsed, IMP_OUTER_WARN, IMP_INNER_END - IMP_OUTER_WARN, IMP_END - IMP_INNER_END, new Vec3(0, 0, 1));
        }
        return SealClock.IDLE;
    }

    public static boolean inCrossRay(Vec3 offset, double radius, double angleOffset) {
        if (Math.abs(offset.y) > 3.5) return false;
        double d = offset.horizontalDistance();
        if (d < CROSS_MIN_R || d > radius * 0.96) return false;
        double c = Math.cos(angleOffset), s = Math.sin(angleOffset);
        double u = offset.x * c + offset.z * s;
        double v = -offset.x * s + offset.z * c;
        return Math.abs(u) <= CROSS_HALF_WIDTH || Math.abs(v) <= CROSS_HALF_WIDTH;
    }

    public static boolean inOuterRing(Vec3 offset, double radius) {
        if (Math.abs(offset.y) > 4.0) return false;
        double d = offset.horizontalDistance();
        return d >= IMP_OUTER_MIN && d <= radius * 0.97;
    }

    public static boolean inInnerCore(Vec3 offset) {
        if (Math.abs(offset.y) > 4.0) return false;
        return offset.horizontalDistance() <= IMP_INNER_MAX;
    }

    public static void reset() {
        activeFamily = 0;
        elapsed = 0;
        nextCrossAt = 460;
        nextImplosionAt = 960;
        lastStarted = 0;
        activeGen = -1;
        hitsWave1 = 0;
        hitsWave2 = 0;
        struck1.clear();
        struck2.clear();
    }

    public static void onCleanup(LastSealController c) {
        if (activeFamily != 0) {
            finish();
        }
    }

    private static void finish() {
        if (Boolean.getBoolean("copimine.test.iv")) {
            if (activeFamily == FAMILY_CROSS) {
                System.out.println("R106_CROSS_END w1=" + hitsWave1 + " w2=" + hitsWave2);
            } else if (activeFamily == FAMILY_IMPLOSION) {
                System.out.println("R106_IMPLOSION_END outer=" + hitsWave1 + " inner=" + hitsWave2);
            }
        }
        activeFamily = 0;
        elapsed = 0;
        hitsWave1 = 0;
        hitsWave2 = 0;
        struck1.clear();
        struck2.clear();
    }

    private static double cdScale(Guardian g) {
        float max = Math.max(1f, g.getMaxHealth());
        return g.getHealth() / max < 0.15f ? 0.85 : 1.0;
    }

    public static boolean tryStart(RiftService r, ServerLevel w, Guardian g, ArenaConfig a, int engaged) {
        if (activeFamily != 0) return true;
        if (g.phase() != 3 || a.radius() < 35 || !r.bossVulnerable(g)) return false;
        if (activeGen != r.bossGeneration()) {
            reset();
            activeGen = r.bossGeneration();
        }
        var c = RaidHands.controller();
        if (c != null && c.activeFamily() != null) return false;
        boolean canCross = engaged >= nextCrossAt;
        boolean canImp = engaged >= nextImplosionAt;
        if (!canCross && !canImp) return false;
        int pick;
        if (canCross && canImp) pick = lastStarted == FAMILY_CROSS ? FAMILY_IMPLOSION : FAMILY_CROSS;
        else pick = canCross ? FAMILY_CROSS : FAMILY_IMPLOSION;

        double scale = cdScale(g);
        activeFamily = pick;
        lastStarted = pick;
        elapsed = 0;
        hitsWave1 = 0;
        hitsWave2 = 0;
        struck1.clear();
        struck2.clear();
        if (pick == FAMILY_CROSS) {
            nextCrossAt = engaged + (int) Math.round(CROSS_CD * scale);
            if (nextImplosionAt < engaged + 380) nextImplosionAt = engaged + 380;
            if (Boolean.getBoolean("copimine.test.iv")) System.out.println("R106_CROSS_START engaged=" + engaged + " r=" + a.radius());
        } else {
            nextImplosionAt = engaged + (int) Math.round(IMP_CD * scale);
            if (nextCrossAt < engaged + 380) nextCrossAt = engaged + 380;
            if (Boolean.getBoolean("copimine.test.iv")) System.out.println("R106_IMPLOSION_START engaged=" + engaged + " r=" + a.radius());
        }
        if (c != null) c.nextReady = Math.max(c.nextReady, r.bossTick() + 24);
        var center = new Vec3(a.x(), a.y(), a.z());
        for (var p : r.bossPlayers()) if (ArenaResonance.live(p, w)) {
            p.playSound(pick == FAMILY_CROSS ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.WITHER_SPAWN, 0.85f, pick == FAMILY_CROSS ? 0.58f : 0.65f);
        }
        w.sendParticles(ParticleTypes.REVERSE_PORTAL, center.x, center.y + 1.2, center.z, 24, 1.5, 0.8, 1.5, 0.08);
        return true;
    }

    public static void tick(RiftService r, ServerLevel w, Guardian g, ArenaConfig a, int engaged) {
        if (activeFamily == 0) {
            tryStart(r, w, g, a, engaged);
            return;
        }
        if (g.phase() != 3 || a.radius() < 35 || !r.bossVulnerable(g)) {
            finish();
            return;
        }
        var c = RaidHands.controller();
        if (c != null) c.nextReady = Math.max(c.nextReady, r.bossTick() + 20);
        elapsed++;
        var center = new Vec3(a.x(), a.y(), a.z());
        double radius = a.radius();
        var players = r.bossPlayers();

        if (activeFamily == FAMILY_CROSS) {
            tickCross(r, w, g, players, center, radius);
        } else if (activeFamily == FAMILY_IMPLOSION) {
            tickImplosion(r, w, g, players, center, radius);
        }
    }

    private static void emitCrossParticles(ServerLevel w, Vec3 center, double radius, double angleOffset, boolean strike) {
        for (int arm = 0; arm < 4; arm++) {
            double ang = angleOffset + arm * (Math.PI * 0.5);
            double dx = Math.cos(ang), dz = Math.sin(ang);
            for (double d = CROSS_MIN_R + 2.0; d <= radius * 0.94; d += 4.5) {
                var pt = center.add(dx * d, 0.45, dz * d);
                w.sendParticles(strike ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.END_ROD,
                        pt.x, pt.y, pt.z, strike ? 4 : 1, 0.35, 0.25, 0.35, strike ? 0.06 : 0.01);
            }
        }
    }

    private static void tickCross(RiftService r, ServerLevel w, Guardian g, List<ServerPlayer> players, Vec3 center, double radius) {
        if (elapsed == 1 || (elapsed <= CROSS_WARN1 && elapsed % 10 == 0)) {
            emitCrossParticles(w, center, radius, 0.0, false);
        }
        if (elapsed >= CROSS_WARN1 && elapsed <= CROSS_STRIKE1) {
            if (elapsed == CROSS_WARN1) {
                emitCrossParticles(w, center, radius, 0.0, true);
                for (var p : players) if (ArenaResonance.live(p, w))
                    p.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.75f, 0.65f);
            }
            for (var p : players) {
                if (!ArenaResonance.live(p, w) || p.isCreative() || p.isPassenger() || !r.bossParticipant(p)) continue;
                if (struck1.contains(p.getUUID())) continue;
                if (inCrossRay(p.position().subtract(center), radius, 0.0)
                        && r.bossDamage(p, g, CROSS_DAMAGE)) {
                    struck1.add(p.getUUID());
                    hitsWave1++;
                }
            }
        }
        if (elapsed == CROSS_WARN2 - 20 || (elapsed >= CROSS_WARN2 - 20 && elapsed < CROSS_WARN2 && elapsed % 10 == 0)) {
            emitCrossParticles(w, center, radius, Math.PI * 0.25, false);
        }
        if (elapsed >= CROSS_WARN2 && elapsed <= CROSS_STRIKE2) {
            if (elapsed == CROSS_WARN2) {
                emitCrossParticles(w, center, radius, Math.PI * 0.25, true);
                for (var p : players) if (ArenaResonance.live(p, w))
                    p.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.85f, 0.52f);
            }
            for (var p : players) {
                if (!ArenaResonance.live(p, w) || p.isCreative() || p.isPassenger() || !r.bossParticipant(p)) continue;
                if (struck2.contains(p.getUUID())) continue;
                if (inCrossRay(p.position().subtract(center), radius, Math.PI * 0.25)
                        && r.bossDamage(p, g, CROSS_DAMAGE)) {
                    struck2.add(p.getUUID());
                    hitsWave2++;
                }
            }
        }
        if (elapsed >= CROSS_END) finish();
    }

    private static void emitRingParticles(ServerLevel w, Vec3 center, double rMin, double rMax, boolean strike) {
        double rMid = (rMin + rMax) * 0.5;
        int steps = Math.max(12, (int) Math.round(rMid * 0.6));
        for (int i = 0; i < steps; i++) {
            double ang = i * (Math.PI * 2.0 / steps);
            var pt = center.add(Math.cos(ang) * rMid, 0.5, Math.sin(ang) * rMid);
            w.sendParticles(strike ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.REVERSE_PORTAL,
                    pt.x, pt.y, pt.z, strike ? 4 : 2, 0.5, 0.25, 0.5, strike ? 0.05 : 0.02);
        }
    }

    private static void tickImplosion(RiftService r, ServerLevel w, Guardian g, List<ServerPlayer> players, Vec3 center, double radius) {
        if (elapsed < IMP_OUTER_WARN && elapsed % 10 == 0) {
            emitRingParticles(w, center, IMP_OUTER_MIN, radius * 0.94, false);
        }
        if (elapsed >= IMP_OUTER_WARN && elapsed <= IMP_OUTER_END) {
            if (elapsed == IMP_OUTER_WARN) {
                emitRingParticles(w, center, IMP_OUTER_MIN, radius * 0.94, true);
                for (var p : players) if (ArenaResonance.live(p, w))
                    p.playSound(SoundEvents.END_PORTAL_SPAWN, 0.85f, 0.55f);
            }
            for (var p : players) {
                if (!ArenaResonance.live(p, w) || p.isCreative() || p.isPassenger() || !r.bossParticipant(p)) continue;
                if (struck1.contains(p.getUUID())) continue;
                if (inOuterRing(p.position().subtract(center), radius)
                        && r.bossDamage(p, g, IMP_DAMAGE)) {
                    struck1.add(p.getUUID());
                    hitsWave1++;
                }
            }
        }
        if (elapsed > IMP_OUTER_END && elapsed < IMP_INNER_WARN && elapsed % 10 == 0) {
            emitRingParticles(w, center, 4.0, IMP_INNER_MAX, false);
        }
        if (elapsed >= IMP_INNER_WARN && elapsed <= IMP_INNER_END) {
            if (elapsed == IMP_INNER_WARN) {
                emitRingParticles(w, center, 4.0, IMP_INNER_MAX, true);
                for (var p : players) if (ArenaResonance.live(p, w))
                    p.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.95f, 0.48f);
            }
            for (var p : players) {
                if (!ArenaResonance.live(p, w) || p.isCreative() || p.isPassenger() || !r.bossParticipant(p)) continue;
                if (struck2.contains(p.getUUID())) continue;
                if (inInnerCore(p.position().subtract(center))
                        && r.bossDamage(p, g, IMP_DAMAGE)) {
                    struck2.add(p.getUUID());
                    hitsWave2++;
                }
            }
        }
        if (elapsed >= IMP_END) finish();
    }
}
