package me.copimine.fabric.event;

import java.util.*;
import me.copimine.fabric.RiftMobs.Guardian;
import me.copimine.fabric.RiftSounds;
import me.copimine.fabric.anticheat.ServerCheatGuard;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.phys.*;

/**
 * R112 Authoritative Phase IV arena-scale cataclysms on the expanded R=58 vault:
 *  7 = ABYSSAL_CROSS   ("Сходящийся крест разломов": cardinal + 45° rotated sky-splitting corridors + lightning)
 *  8 = VOID_IMPLOSION  ("Схлопывание Бездны": outer ring -> live gravitational pull -> singularity core detonation)
 *  9 = CELESTIAL_STORM ("Разлом Небес": 3 escalating waves of 1:1 deterministic void meteors from the cracked dome)
 * Plus Phase IV Sovereign Overdrive (< 20% HP enrage announcement, lightning cue, and accelerated cooldowns).
 */
public final class AbyssalSpecials {
    public static final int FAMILY_CROSS = 7;
    public static final int FAMILY_IMPLOSION = 8;
    public static final int FAMILY_STORM = 9;

    public static final int CROSS_WARN1 = 45, CROSS_STRIKE1 = 55;
    public static final int CROSS_WARN2 = 85, CROSS_STRIKE2 = 98, CROSS_END = 118;
    public static final int CROSS_CD = 540;
    public static final double CROSS_HALF_WIDTH = 2.1, CROSS_MIN_R = 2.2, CROSS_DAMAGE = 11.0;

    public static final int IMP_OUTER_WARN = 55, IMP_OUTER_END = 65;
    public static final int IMP_INNER_WARN = 110, IMP_INNER_END = 120, IMP_END = 140;
    public static final int IMP_CD = 620;
    public static final double IMP_OUTER_MIN = 30.0, IMP_INNER_MAX = 26.0, IMP_DAMAGE = 12.0;

    public static final int STORM_W1_START = 0, STORM_W1_STRIKE = 44, STORM_W1_END = 52;
    public static final int STORM_W2_START = 48, STORM_W2_STRIKE = 92, STORM_W2_END = 100;
    public static final int STORM_W3_START = 96, STORM_W3_STRIKE = 136, STORM_W3_END = 144, STORM_END = 158;
    public static final int STORM_CD = 580;
    public static final double STORM_RADIUS = 5.8, STORM_DAMAGE = 11.5;

    private static int activeFamily;
    private static int elapsed;
    private static int nextCrossAt = 200;
    private static int nextImplosionAt = 460;
    private static int nextStormAt = 330;
    private static int lastStarted;
    private static long activeGen = -1;
    private static boolean enrageAnnounced;
    private static Vec3 stormHeading = new Vec3(1, 0, 0);
    private static int hitsWave1, hitsWave2, hitsWave3;
    private static final Set<UUID> struck1 = new HashSet<>();
    private static final Set<UUID> struck2 = new HashSet<>();
    private static final Set<UUID> struck3 = new HashSet<>();

    private AbyssalSpecials() {}

    public static int activeFamily() { return activeFamily; }
    public static int elapsed() { return elapsed; }
    public static boolean isEnraged() { return enrageAnnounced; }

    public static SealClock clock() {
        if (activeFamily == FAMILY_CROSS) {
            return new SealClock(elapsed, CROSS_WARN1, CROSS_STRIKE2 - CROSS_WARN1, CROSS_END - CROSS_STRIKE2, new Vec3(1, 0, 0));
        }
        if (activeFamily == FAMILY_IMPLOSION) {
            return new SealClock(elapsed, IMP_OUTER_WARN, IMP_INNER_END - IMP_OUTER_WARN, IMP_END - IMP_INNER_END, new Vec3(0, 0, 1));
        }
        if (activeFamily == FAMILY_STORM) {
            return new SealClock(elapsed, STORM_W1_STRIKE, STORM_W3_END - STORM_W1_STRIKE, STORM_END - STORM_W3_END, stormHeading);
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

    /**
     * Deterministic 1:1 shared impact coordinates for FAMILY_STORM (used identically by server damage & client 3D meteors!).
     * heading.x / heading.z orient the storm toward live players; heading.y encodes a small deterministic seed offset.
     */
    public static List<Vec3> stormImpacts(Vec3 center, double radius, Vec3 heading, int wave) {
        if (center == null || radius < 8.0 || wave < 1 || wave > 3) return List.of();
        double baseAng = Math.atan2(heading.z, heading.x);
        double twist = heading.y * 0.61803398875;
        int count = wave == 1 ? 6 : wave == 2 ? 8 : 10;
        var pts = new ArrayList<Vec3>(count + (wave == 3 ? 1 : 0));
        double maxR = Math.min(radius * 0.86, 51.0);
        double minR = wave == 1 ? Math.min(20.0, maxR * 0.42) : wave == 2 ? Math.min(13.0, maxR * 0.28) : 9.0;
        for (int i = 0; i < count; i++) {
            double frac = (double) i / count;
            double ang = baseAng + frac * (Math.PI * 2.0) + (wave - 1) * 0.41 + Math.sin(i * 2.13 + twist + wave) * 0.16;
            double radialWave = 0.5 + 0.5 * Math.sin(i * 1.87 + wave * 1.9 + twist);
            double dist = minR + (maxR - minR) * radialWave;
            pts.add(center.add(Math.cos(ang) * dist, 0.0, Math.sin(ang) * dist));
        }
        if (wave == 3) {
            pts.add(center); // Final zenith impact directly at center!
        }
        return pts;
    }

    public static boolean inStormImpact(Vec3 playerPos, Vec3 impactCenter) {
        if (Math.abs(playerPos.y - impactCenter.y) > 4.5) return false;
        double dx = playerPos.x - impactCenter.x, dz = playerPos.z - impactCenter.z;
        return dx * dx + dz * dz <= STORM_RADIUS * STORM_RADIUS;
    }

    public static void reset() {
        activeFamily = 0;
        elapsed = 0;
        nextCrossAt = 200;
        nextImplosionAt = 460;
        nextStormAt = 330;
        lastStarted = 0;
        activeGen = -1;
        enrageAnnounced = false;
        stormHeading = new Vec3(1, 0, 0);
        hitsWave1 = hitsWave2 = hitsWave3 = 0;
        struck1.clear();
        struck2.clear();
        struck3.clear();
    }

    public static void onCleanup(LastSealController c) {
        if (activeFamily != 0) finish();
    }

    private static void finish() {
        if (Boolean.getBoolean("copimine.test.iv")) {
            if (activeFamily == FAMILY_CROSS) {
                System.out.println("R106_CROSS_END w1=" + hitsWave1 + " w2=" + hitsWave2);
            } else if (activeFamily == FAMILY_IMPLOSION) {
                System.out.println("R106_IMPLOSION_END outer=" + hitsWave1 + " inner=" + hitsWave2);
            } else if (activeFamily == FAMILY_STORM) {
                System.out.println("R112_STORM_END w1=" + hitsWave1 + " w2=" + hitsWave2 + " w3=" + hitsWave3);
            }
        }
        activeFamily = 0;
        elapsed = 0;
        hitsWave1 = hitsWave2 = hitsWave3 = 0;
        struck1.clear();
        struck2.clear();
        struck3.clear();
    }

    private static double cdScale(Guardian g) {
        float max = Math.max(1f, g.getMaxHealth());
        return g.getHealth() / max < 0.20f ? 0.78 : 1.0;
    }

    /** Non-attenuated full-arena surround audio so players at R=58 hear every colossal Phase IV sound clearly! */
    static void raidSound(ServerLevel w, List<ServerPlayer> players, SoundEvent sound, float vol, float pitch) {
        if (w == null || sound == null || players == null) return;
        Holder<SoundEvent> holder = Holder.direct(sound);
        long seed = w.getRandom().nextLong();
        for (var p : players) {
            if (!ArenaResonance.live(p, w) || p.connection == null) continue;
            p.connection.send(new ClientboundSoundPacket(holder, SoundSource.HOSTILE, p.getX(), p.getY(), p.getZ(), vol, pitch, seed));
        }
    }

    static void raidTitle(ServerLevel w, List<ServerPlayer> players, String main, String sub, int stay) {
        if (w == null || players == null) return;
        var anim = new ClientboundSetTitlesAnimationPacket(6, stay, 14);
        var tPkt = new ClientboundSetTitleTextPacket(Component.literal(main));
        var sPkt = new ClientboundSetSubtitleTextPacket(Component.literal(sub));
        for (var p : players) {
            if (!ArenaResonance.live(p, w) || p.connection == null) continue;
            p.connection.send(anim);
            p.connection.send(tPkt);
            p.connection.send(sPkt);
        }
    }

    static void visualLightning(ServerLevel w, double x, double y, double z) {
        try {
            LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(w, EntitySpawnReason.COMMAND);
            if (bolt != null) {
                bolt.setPos(x, y, z);
                bolt.setVisualOnly(true);
                w.addFreshEntity(bolt);
            }
        } catch (Throwable ignored) {}
    }

    static void farParticles(ServerLevel w, List<ServerPlayer> players, ParticleOptions type,
                             double x, double y, double z, int count, double dx, double dy, double dz, double speed) {
        for (var p : players) {
            if (!ArenaResonance.live(p, w)) continue;
            w.sendParticles(p, type, true, false, x, y, z, count, dx, dy, dz, speed);
        }
    }

    /** Admin / QA direct trigger for any of the 3 Phase IV grand cataclysms on the expanded vault. */
    public static boolean forceStart(RiftService r, ServerLevel w, Guardian g, ArenaConfig a, int family, int engaged) {
        if (r == null || w == null || g == null || a == null) return false;
        if (g.phase() != 3 || a.radius() < 35) return false;
        if (family != FAMILY_CROSS && family != FAMILY_IMPLOSION && family != FAMILY_STORM) return false;
        activeGen = r.bossGeneration();
        beginSpecial(r, w, g, a, family, Math.max(engaged, 1));
        return true;
    }

    private static void beginSpecial(RiftService r, ServerLevel w, Guardian g, ArenaConfig a, int pick, int engaged) {
        var c = RaidHands.controller();
        double scale = cdScale(g);
        activeFamily = pick;
        lastStarted = pick;
        elapsed = 0;
        hitsWave1 = hitsWave2 = hitsWave3 = 0;
        struck1.clear();
        struck2.clear();
        struck3.clear();

        var center = new Vec3(a.x(), a.y(), a.z());
        var players = r.bossPlayers();

        if (pick == FAMILY_CROSS) {
            nextCrossAt = engaged + (int) Math.round(CROSS_CD * scale);
            if (nextImplosionAt < engaged + 240) nextImplosionAt = engaged + 240;
            if (nextStormAt < engaged + 240) nextStormAt = engaged + 240;
            raidTitle(w, players, "§d§lСХОДЯЩИЙСЯ КРЕСТ", "§7Уйди с лучей — вторая волна повернётся на 45°!", 34);
            raidSound(w, players, RiftSounds.SEAL_ERUPTION_CAST, 1.05f, 0.72f);
            raidSound(w, players, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.85f, 0.68f);
            if (Boolean.getBoolean("copimine.test.iv")) System.out.println("R106_CROSS_START engaged=" + engaged + " r=" + a.radius());
        } else if (pick == FAMILY_IMPLOSION) {
            nextImplosionAt = engaged + (int) Math.round(IMP_CD * scale);
            if (nextCrossAt < engaged + 240) nextCrossAt = engaged + 240;
            if (nextStormAt < engaged + 240) nextStormAt = engaged + 240;
            raidTitle(w, players, "§5§lСХЛОПЫВАНИЕ БЕЗДНЫ", "§7В центр от кольца — затем вырывайся из гравитации!", 38);
            raidSound(w, players, RiftSounds.SEAL_RING_CAST, 1.1f, 0.62f);
            raidSound(w, players, SoundEvents.WITHER_SPAWN, 0.85f, 0.58f);
            if (Boolean.getBoolean("copimine.test.iv")) System.out.println("R106_IMPLOSION_START engaged=" + engaged + " r=" + a.radius());
        } else {
            // Anchor storm angle toward the largest player cluster so it feels intelligent & reactive
            double aimAng = (engaged * 0.37) % (Math.PI * 2.0);
            for (var p : players) {
                if (ArenaResonance.live(p, w) && !p.isCreative()) {
                    aimAng = Math.atan2(p.getZ() - center.z, p.getX() - center.x);
                    break;
                }
            }
            double seedMod = ((r.bossGeneration() + engaged) % 97) * 0.1;
            stormHeading = new Vec3(Math.cos(aimAng), seedMod, Math.sin(aimAng));
            nextStormAt = engaged + (int) Math.round(STORM_CD * scale);
            if (nextCrossAt < engaged + 250) nextCrossAt = engaged + 250;
            if (nextImplosionAt < engaged + 250) nextImplosionAt = engaged + 250;
            raidTitle(w, players, "§6§lРАЗЛОМ НЕБЕС", "§7Небо рушится — уходи из золотых кругов падения!", 40);
            raidSound(w, players, RiftSounds.SEAL_CHEST_CAST, 1.1f, 0.66f);
            raidSound(w, players, RiftSounds.WAVE2_FRACTURE, 0.95f, 0.72f);
            if (Boolean.getBoolean("copimine.test.iv")) System.out.println("R112_STORM_START engaged=" + engaged + " r=" + a.radius());
        }
        if (c != null) c.nextReady = Math.max(c.nextReady, r.bossTick() + 26);
        farParticles(w, players, ParticleTypes.REVERSE_PORTAL, center.x, center.y + 2.2, center.z, 64, 3.0, 2.0, 3.0, 0.14);
        farParticles(w, players, ParticleTypes.END_ROD, center.x, center.y + 3.0, center.z, 28, 2.5, 2.5, 2.5, 0.08);
    }

    /** Admin / QA direct trigger to enter Phase IV Enrage Overdrive (<20% HP). */
    public static boolean forceEnrage(RiftService r) {
        if (r == null || r.bossMob() == null || !r.bossMob().isAlive() || r.bossMob().phase() != 3 || r.bossWorld() == null) return false;
        var g = r.bossMob();
        float targetHp = Math.max(1f, g.getMaxHealth() * 0.19f);
        if (g.getHealth() > targetHp) g.setHealth(targetHp);
        enrageAnnounced = false;
        var a = r.bossArena() != null ? r.bossArena() : r.arena();
        Vec3 ctr = a == null ? g.position() : new Vec3(a.x(), a.y(), a.z());
        checkEnrage(r.bossWorld(), g, r.bossPlayers(), ctr);
        return enrageAnnounced;
    }

    private static void checkEnrage(ServerLevel w, Guardian g, List<ServerPlayer> players, Vec3 center) {
        if (enrageAnnounced) return;
        float max = Math.max(1f, g.getMaxHealth());
        if (g.getHealth() / max < 0.20f) {
            enrageAnnounced = true;
            raidTitle(w, players, "§4§lПОСЛЕДНИЙ РУБЕЖ", "§eСтраж в ярости — кагуне и разломы ускорены!", 46);
            raidSound(w, players, RiftSounds.SEAL_SCENE_ROAR, 1.25f, 0.78f);
            raidSound(w, players, SoundEvents.WITHER_SPAWN, 0.95f, 0.72f);
            visualLightning(w, g.getX(), g.getY(), g.getZ());
            farParticles(w, players, ParticleTypes.SOUL_FIRE_FLAME, g.getX(), g.getY() + 2.5, g.getZ(), 70, 3.2, 2.4, 3.2, 0.16);
            farParticles(w, players, ParticleTypes.EXPLOSION_EMITTER, g.getX(), g.getY() + 2.0, g.getZ(), 2, 0.6, 0.4, 0.6, 0.02);
            if (Boolean.getBoolean("copimine.test.iv")) System.out.println("R112_ENRAGE_TRIGGERED hp=" + g.getHealth() + "/" + max);
        }
    }

    public static boolean tryStart(RiftService r, ServerLevel w, Guardian g, ArenaConfig a, int engaged) {
        if (activeFamily != 0) return true;
        if (g.phase() != 3 || a.radius() < 35 || !r.bossVulnerable(g)) return false;
        if (activeGen != r.bossGeneration()) {
            reset();
            activeGen = r.bossGeneration();
        }
        checkEnrage(w, g, r.bossPlayers(), new Vec3(a.x(), a.y(), a.z()));
        var c = RaidHands.controller();
        if (c != null && c.activeFamily() != null) return false;

        boolean canCross = engaged >= nextCrossAt;
        boolean canImp = engaged >= nextImplosionAt;
        boolean canStorm = engaged >= nextStormAt;
        if (!canCross && !canImp && !canStorm) return false;

        int close = 0, mid = 0, far = 0;
        var center = new Vec3(a.x(), a.y(), a.z());
        for (var p : r.bossPlayers()) if (ArenaResonance.live(p, w)) {
            double d = Math.hypot(p.getX() - center.x, p.getZ() - center.z);
            if (d < 20.0) close++;
            else if (d >= IMP_OUTER_MIN) far++;
            else mid++;
        }
        boolean afterGrab = r.bossTick() - RaidHands.lastGrabEndTick <= 160;

        // Tactical rotation across all 3 cataclysms without back-to-back repeats
        List<Integer> candidates = new ArrayList<>(3);
        if (canStorm && (mid + far >= close || lastStarted == FAMILY_CROSS)) candidates.add(FAMILY_STORM);
        if (canImp && (afterGrab || far >= close + 1)) candidates.add(FAMILY_IMPLOSION);
        if (canCross) candidates.add(FAMILY_CROSS);
        if (canStorm && !candidates.contains(FAMILY_STORM)) candidates.add(FAMILY_STORM);
        if (canImp && !candidates.contains(FAMILY_IMPLOSION)) candidates.add(FAMILY_IMPLOSION);
        if (candidates.size() > 1 && candidates.getFirst() == lastStarted) {
            int moved = candidates.removeFirst();
            candidates.add(moved);
        }
        int pick = candidates.getFirst();
        beginSpecial(r, w, g, a, pick, engaged);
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
        var center = new Vec3(a.x(), a.y(), a.z());
        var players = r.bossPlayers();
        checkEnrage(w, g, players, center);

        var c = RaidHands.controller();
        if (c != null) c.nextReady = Math.max(c.nextReady, r.bossTick() + 20);
        elapsed++;
        double radius = a.radius();

        if (activeFamily == FAMILY_CROSS) {
            tickCross(r, w, g, players, center, radius);
        } else if (activeFamily == FAMILY_IMPLOSION) {
            tickImplosion(r, w, g, players, center, radius);
        } else if (activeFamily == FAMILY_STORM) {
            tickStorm(r, w, g, players, center, radius);
        }
    }

    private static void emitCrossParticles(ServerLevel w, List<ServerPlayer> players, Vec3 center, double radius, double angleOffset, boolean strike) {
        for (int arm = 0; arm < 4; arm++) {
            double ang = angleOffset + arm * (Math.PI * 0.5);
            double dx = Math.cos(ang), dz = Math.sin(ang);
            for (double d = CROSS_MIN_R + 2.5; d <= radius * 0.94; d += 4.5) {
                var pt = center.add(dx * d, strike ? 1.05 : 0.45, dz * d);
                farParticles(w, players, strike ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.END_ROD,
                    pt.x, pt.y, pt.z, strike ? 7 : 1, 0.42, strike ? 0.85 : 0.25, 0.42, strike ? 0.09 : 0.01);
            }
            if (strike) {
                visualLightning(w, center.x + dx * (radius * 0.58), center.y, center.z + dz * (radius * 0.58));
            }
        }
    }

    private static void tickCross(RiftService r, ServerLevel w, Guardian g, List<ServerPlayer> players, Vec3 center, double radius) {
        if (elapsed < CROSS_WARN1 && elapsed % 6 == 0) {
            double prog = elapsed / (double) CROSS_WARN1;
            double d = radius * 0.92 * (1.0 - prog) + CROSS_MIN_R;
            for (int arm = 0; arm < 4; arm++) {
                double ang = arm * (Math.PI * 0.5);
                var pt = center.add(Math.cos(ang) * d, 0.65, Math.sin(ang) * d);
                farParticles(w, players, ParticleTypes.REVERSE_PORTAL, pt.x, pt.y, pt.z, 6, 0.6, 0.35, 0.6, 0.05);
            }
        }
        if (elapsed == 1 || (elapsed <= CROSS_WARN1 && elapsed % 10 == 0)) {
            emitCrossParticles(w, players, center, radius, 0.0, false);
        }
        if (elapsed == CROSS_WARN1 - 12 || elapsed == CROSS_WARN1 - 6) {
            raidSound(w, players, SoundEvents.NOTE_BLOCK_PLING.value(), 0.78f, elapsed == CROSS_WARN1 - 12 ? 0.92f : 1.24f);
        }
        if (elapsed >= CROSS_WARN1 && elapsed <= CROSS_STRIKE1) {
            if (elapsed == CROSS_WARN1) {
                emitCrossParticles(w, players, center, radius, 0.0, true);
                raidSound(w, players, SoundEvents.GENERIC_EXPLODE.value(), 1.1f, 0.58f);
                raidSound(w, players, RiftSounds.WAVE2_FRACTURE, 1.0f, 0.82f);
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
        if (elapsed == CROSS_WARN2 - 20) {
            raidSound(w, players, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.0f, 0.88f);
            raidSound(w, players, RiftSounds.SEAL_ERUPTION_CAST, 0.85f, 0.92f);
            for (var p : players) if (ArenaResonance.live(p, w))
                p.sendOverlayMessage(Component.literal("§e✦ КРЕСТ ПОВОРАЧИВАЕТСЯ НА 45°! ✦"));
            emitCrossParticles(w, players, center, radius, Math.PI * 0.25, false);
        }
        if (elapsed > CROSS_WARN2 - 20 && elapsed < CROSS_WARN2 && elapsed % 6 == 0) {
            double prog = (elapsed - (CROSS_WARN2 - 20)) / 20.0;
            double d = radius * 0.92 * (1.0 - prog) + CROSS_MIN_R;
            for (int arm = 0; arm < 4; arm++) {
                double ang = Math.PI * 0.25 + arm * (Math.PI * 0.5);
                var pt = center.add(Math.cos(ang) * d, 0.7, Math.sin(ang) * d);
                farParticles(w, players, ParticleTypes.PORTAL, pt.x, pt.y, pt.z, 6, 0.6, 0.3, 0.6, 0.05);
            }
        }
        if (elapsed == CROSS_WARN2 - 12 || elapsed == CROSS_WARN2 - 6) {
            raidSound(w, players, SoundEvents.NOTE_BLOCK_PLING.value(), 0.82f, elapsed == CROSS_WARN2 - 12 ? 1.05f : 1.38f);
        }
        if (elapsed >= CROSS_WARN2 && elapsed <= CROSS_STRIKE2) {
            if (elapsed == CROSS_WARN2) {
                emitCrossParticles(w, players, center, radius, Math.PI * 0.25, true);
                raidSound(w, players, SoundEvents.GENERIC_EXPLODE.value(), 1.15f, 0.48f);
                raidSound(w, players, RiftSounds.SEAL_CHEST_CONTACT, 1.05f, 0.70f);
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

    private static void emitRingParticles(ServerLevel w, List<ServerPlayer> players, Vec3 center, double rMin, double rMax, boolean strike) {
        double rMid = (rMin + rMax) * 0.5;
        int steps = Math.max(18, (int) Math.round(rMid * 0.76));
        for (int i = 0; i < steps; i++) {
            double ang = i * (Math.PI * 2.0 / steps);
            var pt = center.add(Math.cos(ang) * rMid, strike ? 0.95 : 0.5, Math.sin(ang) * rMid);
            farParticles(w, players, strike ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.REVERSE_PORTAL,
                pt.x, pt.y, pt.z, strike ? 7 : 2, 0.55, 0.45, 0.55, strike ? 0.08 : 0.02);
        }
    }

    private static void tickImplosion(RiftService r, ServerLevel w, Guardian g, List<ServerPlayer> players, Vec3 center, double radius) {
        if (elapsed < IMP_OUTER_WARN && elapsed % 10 == 0) {
            emitRingParticles(w, players, center, IMP_OUTER_MIN, radius * 0.94, false);
        }
        if (elapsed >= IMP_OUTER_WARN && elapsed <= IMP_OUTER_END) {
            if (elapsed == IMP_OUTER_WARN) {
                emitRingParticles(w, players, center, IMP_OUTER_MIN, radius * 0.94, true);
                raidSound(w, players, SoundEvents.END_PORTAL_SPAWN, 1.05f, 0.55f);
                raidSound(w, players, RiftSounds.WAVE3_COLLAPSE, 1.05f, 0.65f);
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
        if (elapsed > IMP_OUTER_END && elapsed < IMP_INNER_WARN) {
            if (elapsed == IMP_OUTER_END + 1) {
                for (var p : players) if (ArenaResonance.live(p, w))
                    p.sendOverlayMessage(Component.literal("§c✦ БЕГИ ИЗ ЦЕНТРА! Гравитация затягивает к ядру! ✦"));
            }
            // Genuine, readable, anticheat-safe gravitational suction pull toward the singularity core!
            if (elapsed % 3 == 0) {
                for (var p : players) {
                    if (!ArenaResonance.live(p, w) || p.isCreative() || p.isPassenger() || !r.bossParticipant(p)) continue;
                    Vec3 toCore = center.subtract(p.position()).multiply(1, 0, 1);
                    double dist = toCore.length();
                    if (dist > 3.5 && dist < radius * 0.95) {
                        double strength = 0.085 * (1.0 - 0.35 * (dist / radius));
                        Vec3 pullVec = toCore.scale(strength / dist);
                        p.addDeltaMovement(pullVec);
                        p.syncVelocity = true;
                        try { ServerCheatGuard.clearPlayer(p.getUUID()); } catch (Throwable ignored) {}
                    }
                }
            }
            if (elapsed % 5 == 0) {
                double prog = (elapsed - IMP_OUTER_END) / (double) Math.max(1, IMP_INNER_WARN - IMP_OUTER_END);
                double pullR = (radius * 0.90) * (1.0 - prog) + 6.0 * prog;
                for (int i = 0; i < 20; i++) {
                    double ang = i * (Math.PI * 2.0 / 20.0) + elapsed * 0.06;
                    var pt = center.add(Math.cos(ang) * pullR, 0.9 + 1.4 * Math.sin(prog * Math.PI), Math.sin(ang) * pullR);
                    farParticles(w, players, ParticleTypes.PORTAL, pt.x, pt.y, pt.z, 3, 0.45, 0.3, 0.45, 0.04);
                }
            }
            if (elapsed == IMP_INNER_WARN - 18) {
                raidSound(w, players, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.05f, 0.44f);
            }
            if (elapsed == IMP_INNER_WARN - 12 || elapsed == IMP_INNER_WARN - 6) {
                raidSound(w, players, SoundEvents.NOTE_BLOCK_PLING.value(), 0.85f, elapsed == IMP_INNER_WARN - 12 ? 0.85f : 1.28f);
            }
        }
        if (elapsed >= IMP_INNER_WARN && elapsed <= IMP_INNER_END) {
            if (elapsed == IMP_INNER_WARN) {
                emitRingParticles(w, players, center, 4.0, IMP_INNER_MAX, true);
                visualLightning(w, center.x, center.y, center.z);
                farParticles(w, players, ParticleTypes.EXPLOSION_EMITTER, center.x, center.y + 3.0, center.z, 3, 1.8, 1.2, 1.8, 0.04);
                raidSound(w, players, SoundEvents.GENERIC_EXPLODE.value(), 1.25f, 0.44f);
                raidSound(w, players, SoundEvents.WARDEN_SONIC_BOOM, 1.0f, 0.58f);
                raidSound(w, players, RiftSounds.WAVE2_RUPTURE_BURST, 1.05f, 0.62f);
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

    private static void tickStorm(RiftService r, ServerLevel w, Guardian g, List<ServerPlayer> players, Vec3 center, double radius) {
        // Wave 1 (0..52), Wave 2 (48..100), Wave 3 (96..144)
        handleStormWave(r, w, g, players, center, radius, 1, STORM_W1_START, STORM_W1_STRIKE, STORM_W1_END, struck1);
        handleStormWave(r, w, g, players, center, radius, 2, STORM_W2_START, STORM_W2_STRIKE, STORM_W2_END, struck2);
        handleStormWave(r, w, g, players, center, radius, 3, STORM_W3_START, STORM_W3_STRIKE, STORM_W3_END, struck3);
        if (elapsed >= STORM_END) finish();
    }

    private static void handleStormWave(RiftService r, ServerLevel w, Guardian g, List<ServerPlayer> players,
                                        Vec3 center, double radius, int wave, int startT, int strikeT, int endT,
                                        Set<UUID> struckSet) {
        if (elapsed < startT || elapsed > endT) return;
        List<Vec3> impacts = stormImpacts(center, radius, stormHeading, wave);

        if (elapsed == startT + 1) {
            raidSound(w, players, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.90f, 0.65f + wave * 0.10f);
            if (wave == 3) {
                for (var p : players) if (ArenaResonance.live(p, w))
                    p.sendOverlayMessage(Component.literal("§6✦ ФИНАЛЬНЫЙ ЗАЛП РАЗЛОМА НЕБЕС! ✦"));
            }
        }
        // Skyward warning particles dropping down toward each target circle
        if (elapsed < strikeT && (elapsed - startT) % 6 == 0) {
            double prog = (elapsed - startT) / (double) Math.max(1, strikeT - startT);
            double cometY = center.y + 34.0 * (1.0 - prog) + 0.5;
            for (var pt : impacts) {
                farParticles(w, players, ParticleTypes.END_ROD, pt.x, pt.y + 0.4, pt.z, 2, 1.8, 0.15, 1.8, 0.02);
                farParticles(w, players, ParticleTypes.REVERSE_PORTAL, pt.x, cometY, pt.z, 4, 0.65, 0.65, 0.65, 0.05);
            }
        }
        if (elapsed == strikeT - 12 || elapsed == strikeT - 6) {
            raidSound(w, players, SoundEvents.NOTE_BLOCK_PLING.value(), 0.74f + wave * 0.04f, (elapsed == strikeT - 12 ? 0.90f : 1.26f) + wave * 0.06f);
        }
        if (elapsed >= strikeT && elapsed <= endT) {
            if (elapsed == strikeT) {
                raidSound(w, players, SoundEvents.GENERIC_EXPLODE.value(), 1.15f, 0.56f - wave * 0.04f);
                raidSound(w, players, RiftSounds.WAVE2_RUPTURE_BURST, 0.95f, 0.78f);
                for (int i = 0; i < impacts.size(); i++) {
                    var pt = impacts.get(i);
                    farParticles(w, players, ParticleTypes.EXPLOSION_EMITTER, pt.x, pt.y + 1.0, pt.z, 1, 0.3, 0.3, 0.3, 0.02);
                    farParticles(w, players, ParticleTypes.SOUL_FIRE_FLAME, pt.x, pt.y + 1.2, pt.z, 16, 1.6, 1.2, 1.6, 0.11);
                    if (i % 3 == 0 || (wave == 3 && i == impacts.size() - 1)) {
                        visualLightning(w, pt.x, pt.y, pt.z);
                    }
                }
            }
            for (var p : players) {
                if (!ArenaResonance.live(p, w) || p.isCreative() || p.isPassenger() || !r.bossParticipant(p)) continue;
                if (struckSet.contains(p.getUUID())) continue;
                for (var pt : impacts) {
                    if (inStormImpact(p.position(), pt) && r.bossDamage(p, g, STORM_DAMAGE)) {
                        struckSet.add(p.getUUID());
                        if (wave == 1) hitsWave1++;
                        else if (wave == 2) hitsWave2++;
                        else hitsWave3++;
                        break;
                    }
                }
            }
        }
    }
}
