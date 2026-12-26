package me.copimine.fabric.event;

import java.util.*;
import me.copimine.fabric.KilnMotion;
import me.copimine.fabric.RiftMobs.Guardian;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.*;

/** Hot chains of the third form. Rendering from native linked meshes and hits from those SAME swept nodes. */
public final class ForgeChains implements DedicatedServerModInitializer {
    static ServerLevel world;
    static Guardian actor;
    static final ForgeMesh.Rope[] cords = {new ForgeMesh.Rope(), new ForgeMesh.Rope(), new ForgeMesh.Rope()};
    static final Display.ItemDisplay[] cuffs = new Display.ItemDisplay[2];
    static Display.ItemDisplay fissure;
    static final Map<UUID, Long> bodyHit = new HashMap<>(), waveHit = new HashMap<>();
    static final Map<UUID, Long> plateHit = new HashMap<>(), jetHit = new HashMap<>(), lastHazardHit = new HashMap<>();
    static final Set<UUID> hit = new HashSet<>();
    static int prevCast, prevAge;
    static int lashSide = -1;
    static double oldForward;
    static boolean kiln;
    static int serial;
    static final BlockPos[] seats = new BlockPos[2];
    static final int[] faces = new int[2];
    static Map<BlockPos, BlockState> signed = Map.of();
    static boolean first, second, prepared;
    static final boolean[] opened = new boolean[2];
    static long castOrdinal;
    static final KilnPlate[] plates = new KilnPlate[2];
    static final Display.ItemDisplay[][] tongues = new Display.ItemDisplay[2][8];
    private static final Vec3[] detachAnchor = new Vec3[2];
    private static final int[] detachTick = {-1, -1};
    private static final boolean[] recoilDone = new boolean[2];

    static void release(int i) {
        if (plates[i] != null) plates[i].clear();
        plates[i] = null;
        detachAnchor[i] = null;
        detachTick[i] = -1;
        recoilDone[i] = false;
    }

    public void onInitializeServer() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            world = s.overworld();
            ForgeWallLease.init(world);
            actor = null;
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            if (world != null) leaving(world);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            world = null;
            actor = null;
        });
        ServerEntityEvents.ENTITY_LOAD.register((e, w) -> {
            if (e.entityTags().contains(ForgeMesh.TAG) && !ForgeMesh.spawning && !ForgeMesh.live.contains(e.getUUID())) {
                e.discard();
            }
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((p, source, base, taken, shield) -> {
            if (p instanceof ServerPlayer player && source.getEntity() == actor && actor != null
                && KilnMotion.impact(actor.cast()) > 0 && (taken > 0 || shield)) {
                bodyHit.put(player.getUUID(), world.getGameTime());
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (world == null) return;
            var r = RiftService.get();
            Guardian g = r == null ? null : r.bossMob();
            if (g == null || g.phase() != 2 || !g.isAlive()) {
                if (actor != null) leaving(world);
                return;
            }
            if (actor != g) {
                if (actor != null) leaving(world);
                actor = g;
                prevCast = prevAge = -1;
            }
            tick(r, g);
        });
    }

    static SoundEvent sound(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getValue(
            net.minecraft.resources.Identifier.withDefaultNamespace(id)
        );
    }

    static Vec3 forward(double yaw) {
        double a = Math.toRadians(yaw);
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    static Vec3 rotate(Vec3 v, Vec3 f) {
        return new Vec3(f.z * v.x + f.x * v.z, v.y, -f.x * v.x + f.z * v.z);
    }

    static KilnMotion.HandAnchor handPose(Guardian g, int side, int cast, double t) {
        return handPose(g, side, cast, t, -1);
    }

    static KilnMotion.HandAnchor handPose(Guardian g, int side, int cast, double t, int activeSide) {
        float scale = g.phase() == 3 ? g.getScale() : 1.0f;
        return KilnMotion.handAnchor(
            g.getX(), g.getY(), g.getZ(),
            g.getYRot(), scale,
            cast, t, g.tickCount, side, activeSide,
            KilnMotion.bodyPose(cast, t)
        );
    }

    // Exact FK wrist matching ChameleonGuardianGeometry.applyBone + PhaseOneMotion.anchor + GuardianRenderer.submit.
    static Vec3 hand(Guardian g, int side, int cast, double t) {
        var h = handPose(g, side, cast, t, (cast == 8 || cast == 11) ? lashSide : -1);
        return new Vec3(h.x(), h.y(), h.z());
    }

    static void adorn(Guardian g, int c, double t, double blend) {
        int active = (c == 8 || c == 11) ? lashSide : -1;
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            var hp = handPose(g, side, c, t, active);
            Vec3 a = new Vec3(hp.x(), hp.y(), hp.z());
            if (cuffs[i] == null || !cuffs[i].isAlive()) {
                cuffs[i] = ForgeMesh.item(world, a, "kiln_wrist", null, false);
            }
            float n = (float) (g.getBbHeight() * 0.147 * blend);
            Vec3 dir = new Vec3(hp.dirX(), hp.dirY(), hp.dirZ());
            ForgeMesh.pose(cuffs[i], a.add(dir.scale(n * -0.18)), dir, n, n * 0.88f, n, (float) Math.toRadians(g.getYRot()));
        }
    }

    static void clearPlume(int i) {
        for (int j = 0; j < tongues[i].length; j++) {
            ForgeMesh.remove(tongues[i][j]);
            tongues[i][j] = null;
        }
    }

    static void mouth(int i, int age, Vec3 a, Vec3 n, Vec3 side, double len, double height, double grow) {
        mouth(i, age, a, n, side, len, height, grow, 1.0);
    }

    static void mouth(int i, int age, Vec3 a, Vec3 n, Vec3 side, double len, double height, double grow, double clipF) {
        double maxF = Math.clamp(clipF, 0.05, 1.0);
        for (int j = 0; j < 8; j++) {
            double f = maxF * j / 8.0;
            double f2 = maxF * (j + 1) / 8.0;
            Vec3 a1 = a.add(n.scale(len * f)).add(0, -height * f * f + 0.14, 0).add(side.scale(0.12 * Math.sin(age * 0.17 + f * 7.6) * f));
            Vec3 a2 = a.add(n.scale(len * f2)).add(0, -height * f2 * f2 + 0.14, 0).add(side.scale(0.12 * Math.sin(age * 0.17 + f2 * 7.6) * f2));
            Vec3 mid = a1.lerp(a2, 0.5);
            if (tongues[i][j] == null || !tongues[i][j].isAlive()) {
                tongues[i][j] = ForgeMesh.item(world, mid, "kiln_lava_tongue", null, true);
            }
            float width = (float) ((0.92 + 1.23 * f + 0.11 * Math.sin(age * 0.24 + f * 9.6)) * Math.min(1.0, grow * 1.9));
            ForgeMesh.pose(tongues[i][j], mid, a2.subtract(a1), width, (float) (a1.distanceTo(a2) * 1.13), width * 0.91f, (float) (0.27 * Math.sin(age * 0.08 + j * 0.45)));
        }
    }

    static void clearRopes() {
        for (var c : cords) c.clear();
    }

    static void leaving(ServerLevel w) {
        if (w != world) return;
        finishKiln(w);
        clearRopes();
        for (int i = 0; i < 2; i++) {
            ForgeMesh.remove(cuffs[i]);
            cuffs[i] = null;
        }
        ForgeMesh.remove(fissure);
        fissure = null;
        actor = null;
        signed = Map.of();
        bodyHit.clear();
        waveHit.clear();
        plateHit.clear();
        jetHit.clear();
        lastHazardHit.clear();
        hit.clear();
        prevCast = prevAge = -1;
        prepared = false;
        ForgeMesh.pruneLive(w);
    }

    public static void finishKiln(ServerLevel w) {
        if (w == null || world != w) return;
        ForgeWallLease.restoreBeforeOuter(w);
        clearPlume(0);
        clearPlume(1);
        Arrays.fill(opened, false);
        Arrays.fill(seats, null);
        release(0);
        release(1);
        if (kiln) clearRopes();
        kiln = false;
        waveHit.clear();
        plateHit.clear();
        jetHit.clear();
        lastHazardHit.clear();
        first = second = false;
        ForgeMesh.pruneLive(w);
    }

    static boolean swept(ForgeMesh.Rope c, ServerPlayer p, double r) {
        return ChainDynamics.swept(c.prior, c.nodes, p.getBoundingBox().inflate(r));
    }

    static Vec3 stopAtWall(Guardian g, Vec3 source, Vec3 dest) {
        var ray = world.clip(new ClipContext(source, dest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
        if (ray.getType() == HitResult.Type.MISS) return dest;
        Vec3 hitPos = ray.getLocation();
        Vec3 back = source.subtract(hitPos);
        double d = back.length();
        if (d <= 1e-6) return source;
        double hookRadius = Math.min(0.28, d);
        return hitPos.add(back.scale(hookRadius / d));
    }

    private static int pickLashSide(RiftService r, Guardian g, double yawDeg) {
        Vec3 f = forward(yawDeg);
        Vec3 right = new Vec3(-f.z, 0, f.x); // MC right side relative to yawDeg.
        ServerPlayer nearest = null;
        double best = Double.MAX_VALUE;
        for (var p : r.bossPlayers()) {
            if (!CalderaDuel.validVictim(p)) continue;
            double d = p.distanceToSqr(g);
            if (d < best) {
                best = d;
                nearest = p;
            }
        }
        if (nearest != null) {
            double lat = nearest.position().subtract(g.position()).dot(right);
            if (lat > 0.55) return 1;
            if (lat < -0.55) return -1;
        }
        return (castOrdinal & 1) == 0 ? -1 : 1;
    }

    static void lash(RiftService r, Guardian g, int c, int t) {
        int peak = KilnMotion.impact(c);
        if (t < peak - 9 || t > peak + 10) {
            cords[0].clear();
            cords[1].clear();
            return;
        }
        if (t <= peak - 9 || !Double.isFinite(oldForward)) {
            oldForward = g.getYRot();
            lashSide = pickLashSide(r, g, oldForward);
        }
        boolean dual = (c == 9 || c == 10);
        int n = dual ? 2 : 1;
        double u = Math.clamp((t - peak + 9) / 19.0, 0.0, 1.0);
        double extension = KilnMotion.ease(u / 0.46) * (1.0 - KilnMotion.ease((u - 0.61) / 0.39));

        for (int i = 0; i < n; i++) {
            int side = dual ? (i == 0 ? -1 : 1) : lashSide;
            int cordIdx = side < 0 ? 0 : 1;
            double strike = Math.clamp((t - peak + 5 - (side > 0 && c == 9 ? 2 : 0)) / 11.0, 0.0, 1.0);
            double arc = KilnMotion.ease(strike);
            var hp = handPose(g, side, c, t, dual ? 0 : lashSide);
            Vec3 a = new Vec3(hp.x(), hp.y(), hp.z());
            // High double hammer, crossing scythes, direct thrust and lateral whip have different tip paths.
            double spread = switch (c) {
                case 10 -> 18.0 - 11.0 * arc;
                case 9 -> 72.0 - 125.0 * arc;
                case 11 -> 14.0 - 21.0 * arc;
                default -> 81.0 - 154.0 * arc;
            };
            var f = forward(oldForward + side * spread);
            double reach = 0.35 + (c == 11 ? 6.52 : c == 10 ? 4.85 : 5.86) * extension;
            double height = switch (c) {
                case 10 -> 3.6 * (1.0 - KilnMotion.ease((strike - 0.12) / 0.41)) + 0.26 + 1.5 * KilnMotion.ease((strike - 0.63) / 0.37);
                case 9 -> 1.45 + side * 0.69 * Math.cos(arc * Math.PI);
                case 11 -> 1.07;
                default -> 1.12 + 0.55 * Math.sin(arc * Math.PI);
            };
            Vec3 b = stopAtWall(g, a, a.add(f.scale(reach)).add(0, (g.getY() + height - a.y) * extension, 0));
            var rope = cords[cordIdx];
            if (t == peak - 4) {
                Vec3 swingDir = new Vec3(-f.z * side, c == 10 ? -0.9 : 0.2, f.x * side);
                rope.whipImpulse(swingDir, c == 10 ? 0.34 : 0.26);
            }
            rope.place(world, a, b, 0.09 + 0.47 * (1.0 - extension), 0.27 * (1.0 - extension), t * 0.36, 0.48, 0.41, true);
            if (t == peak) {
                rope.recoilImpulse(f.scale(-1.0).add(0, 0.25, 0), c == 10 ? 0.30 : 0.18);
                CalderaDuel.sound(b, sound(c == 10 ? "block.anvil.land" : "block.chain.hit"), 1.03f, c == 10 ? 0.65f : 1.04f);
                CalderaDuel.fx(c == 10 ? ParticleTypes.LAVA : ParticleTypes.CRIT, b, 10, 0.29, 0.12, 0.27, 0.043);
            }
            if (Math.abs(t - peak) <= 4 && rope.nodes.size() > 2) {
                for (int j = 2; j < rope.nodes.size(); j += 3) {
                    CalderaDuel.fx(ParticleTypes.SMALL_FLAME, rope.nodes.get(j), 1, 0.03, 0.04, 0.03, 0.003);
                }
            }
            if (t < peak - 2 || t > peak + 4) continue;
            for (var p : r.bossPlayers()) {
                if (!CalderaDuel.validVictim(p)
                    || hit.contains(p.getUUID())
                    || world.getGameTime() - bodyHit.getOrDefault(p.getUUID(), -1000L) < 8
                    || !swept(rope, p, 0.22)
                    || !r.bossClear(g, a, p.getEyePosition())) {
                    continue;
                }
                hit.add(p.getUUID());
                if (r.bossDamage(p, g, c == 10 ? 6 : 4.5)) {
                    var delta = rope.prior.size() < 2 ? f : rope.nodes.getLast().subtract(rope.prior.getLast()).multiply(1, 0, 1);
                    var impulse = delta.lengthSqr() > 1e-6 ? delta.normalize() : f;
                    p.push(impulse.x * 0.32, c == 10 ? 0.25 : 0.15, impulse.z * 0.32);
                    CalderaDuel.fx(ParticleTypes.ELECTRIC_SPARK, p.position().add(0, 1, 0), 7, 0.27, 0.31, 0.27, 0.03);
                    p.syncVelocity = true;
                    CalderaDuel.LOG.info("KILN_WHIP_HIT cast={} side={} age={} sameNodes={} victim={}", c, side, t, rope.nodes.size(), p.getUUID());
                }
            }
        }
        if (!dual) cords[lashSide < 0 ? 1 : 0].clear();
    }

    static void prologue(Guardian g, int t) {
        var base = g.position().add(0, 0.035, 0);
        if (t >= 8 && t < 305) {
            if (fissure == null || !fissure.isAlive()) {
                fissure = ForgeMesh.item(world, base, "kiln_ground_tear", null, true);
            }
            float f = (float) (KilnMotion.ease((t - 8) / 44.0) * (1.0 - KilnMotion.ease((t - 250) / 55.0)));
            ForgeMesh.pose(fissure, base, new Vec3(0, 1, 0), 7.1f * f, 0.10f, 4.8f * f, 0.46f);
            if (t == 24 || t == 64) CalderaDuel.sound(base, sound("block.chain.break"), 0.93f, t == 24 ? 0.61f : 0.87f);
            if (t % 7 == 0 && t < 239) {
                CalderaDuel.fx(ParticleTypes.REVERSE_PORTAL, base.add(Math.sin(t * 0.41) * 1.6, 0.12, Math.cos(t * 0.32) * 0.65), 3, 0.25, 0.13, 0.2, 0.04);
            }
        } else {
            ForgeMesh.remove(fissure);
            fissure = null;
        }
        var f = forward(g.getYRot());
        for (int j = 0; j < 2; j++) {
            int side = j == 0 ? -1 : 1;
            int launch = j == 0 ? 47 : 69;
            var rope = cords[j];
            if (t < launch || t >= 298) {
                rope.clear();
                continue;
            }
            // Note: side = -1 (left) corresponds to +X in local frame; rotate() maps +X to boss's left.
            Vec3 source = base.add(rotate(new Vec3(-side * 1.95, 0.01, -side * 0.75), f));
            Vec3 a = hand(g, side, 27, t);
            double l = KilnMotion.ease((t - launch) / 19.0);
            double snap = KilnMotion.ease((t - 115) / 29.0);
            double rev = KilnMotion.ease((t - 225) / 73.0);
            Vec3 end = source.lerp(a, l);
            Vec3 root = source.lerp(g.position().add(rotate(new Vec3(-side * 0.4, g.getBbHeight() * 0.49, -0.13), f)), rev);
            rope.place(world, root, end, (0.13 + 0.39 * (1.0 - snap)) * (1.0 - rev), 0.21 * (1.0 - snap), t * 0.15, 0.49, 0.42, true);
            if (t == launch + 18) {
                rope.recoilImpulse(source.subtract(a).normalize(), 0.24);
                CalderaDuel.sound(a, sound("block.chain.place"), 0.95f, 0.71f);
                CalderaDuel.fx(ParticleTypes.LAVA, a, 6, 0.12, 0.17, 0.12, 0.02);
            }
        }
        if (t > 146) adorn(g, 27, t, KilnMotion.ease((t - 146) / 88.0));
    }

    static boolean clearCorridor(ServerLevel w, BlockPos v, Vec3 n, int depth) {
        for (int s = 1; s <= depth; s++) {
            var q = v.offset((int) n.x * s, 0, (int) n.z * s);
            if (!w.getBlockState(q).getCollisionShape(w, q).isEmpty()) return false;
            if (s >= 2 && s <= 3 && !w.getBlockState(q.above()).getCollisionShape(w, q.above()).isEmpty()) return false;
        }
        return true;
    }

    public static void beginKiln(ServerLevel w, Guardian g, InfernoGeometry.Plan plan, int id) {
        finishKiln(w);
        if (world != w || g != actor) return;
        serial = id;
        first = second = false;
        try {
            if (signed.isEmpty()) signed = CalderaSurvey.required(RiftService.get().arena());
        } catch (Exception e) {
            signed = Map.of();
        }
        kiln = true;
        double theta = id * 0.918;
        var grid = plan.grid();
        double y = g.getY();
        int dominant = Math.floorMod(id + 1, 4);
        for (int i = 0; i < 2; i++) {
            int face = (dominant + i) % 4;
            faces[i] = face;
            double cx = grid.centerX(), cz = grid.centerZ(), r = grid.radius() - 3.2;
            double tan = (i == 0 ? -0.3 : 0.42) * r + 2.0 * Math.sin(theta);
            double x = cx + (face == 0 ? r : face == 2 ? -r : tan);
            double z = cz + (face == 1 ? r : face == 3 ? -r : tan);
            final double preferredY = y + (i == 0 ? 7 : 10);
            BlockPos p = null;
            double best = 1e10;
            var n = normal(face);
            for (int pass = 0; pass < 2 && p == null; pass++) {
                int depth = pass == 0 ? 4 : 1;
                for (var e : signed.entrySet()) {
                    var v = e.getKey();
                    if (!ForgeWallLease.brick(e.getValue())
                        || Math.abs(v.getY() - preferredY) > 3
                        || Math.abs(v.getX() + 0.5 - x) > 6
                        || Math.abs(v.getZ() + 0.5 - z) > 6
                        || !FurnaceLease.owned(w, v)
                        || !w.getBlockState(v).equals(e.getValue())) {
                        continue;
                    }
                    if (pass == 0 ? !clearCorridor(w, v, n, depth) : !w.getBlockState(v.offset((int) n.x, 0, (int) n.z)).isAir()) {
                        continue;
                    }
                    double cost = (v.getX() + 0.5 - x) * (v.getX() + 0.5 - x)
                        + (v.getZ() + 0.5 - z) * (v.getZ() + 0.5 - z)
                        + 2.2 * (v.getY() - preferredY) * (v.getY() - preferredY);
                    if (cost < best) {
                        best = cost;
                        p = v;
                    }
                }
            }
            seats[i] = p;
        }
        CalderaDuel.LOG.info("KILN_PREP serial={} face0={} socket0={} face1={} socket1={} signed={}", id, faces[0], seats[0], faces[1], seats[1], signed.size());
    }

    static Vec3 normal(int f) {
        return switch (f) {
            case 0 -> new Vec3(-1, 0, 0);
            case 1 -> new Vec3(0, 0, -1);
            case 2 -> new Vec3(1, 0, 0);
            default -> new Vec3(0, 0, 1);
        };
    }

    static void tear(int i, BlockPos p, Vec3 n) {
        var parts = ForgeWallLease.take(world, signed, p, faces[i]);
        opened[i] = parts.containsKey(p);
        if (plates[i] != null) {
            plates[i].breakFree(opened[i] ? parts : Map.of(), actor);
        }
        if (parts.isEmpty() || !opened[i]) {
            CalderaDuel.LOG.info("KILN_TEAR_ABORT serial={} side={} reason=empty_or_unopened", serial, i);
            return;
        }
        int j = parts.size();
        var q = Vec3.atCenterOf(p);
        CalderaDuel.sound(q, sound("block.stone.break"), 1.3f, 0.61f);
        CalderaDuel.fx(ParticleTypes.LARGE_SMOKE, q, 17, 0.74, 0.72, 0.68, 0.054);
        CalderaDuel.fx(ParticleTypes.LAVA, q, 13, 0.63, 0.61, 0.59, 0.062);
        CalderaDuel.LOG.info("KILN_TEAR serial={} side={} actualOwnedPieces={}", serial, i, j);
    }

    static boolean ventOpen(int i) {
        return opened[i] && seats[i] != null && ForgeWallLease.owned.containsKey(seats[i])
            && world.getBlockState(seats[i]).is(CalderaLakes.BREACH);
    }

    static double reach(int i) {
        return 7.8 + i * 1.8;
    }

    static void warnJet(Guardian g, int i, int age, Vec3 wall, Vec3 n) {
        if (age < 33 || age >= 58 || age % 3 != 0) return;
        var foot = wall.add(n.scale(reach(i)));
        var at = new Vec3(foot.x, g.getY() + 0.18, foot.z);
        CalderaDuel.fx(ParticleTypes.SMALL_FLAME, at, 2 + (age - 33) / 6, 0.55, 0.09, 0.55, 0.014);
        if (age == 45) CalderaDuel.sound(at, sound("block.lava.pop"), 0.8f, 0.65f);
    }

    static void plume(RiftService r, Guardian g, int i, int age) {
        if (!ventOpen(i)) {
            opened[i] = false;
            clearPlume(i);
            return;
        }
        var p = seats[i];
        double grow = KilnMotion.ease(Math.min(age / 15.0, (57.0 - age) / 12.0));
        if (grow <= 0) {
            clearPlume(i);
            return;
        }
        Vec3 a = Vec3.atCenterOf(p);
        Vec3 n = normal(faces[i]);
        double length = reach(i) * grow;
        double height = Math.max(0.4, a.y - g.getY()); // Clamped to actual vertical drop (never plunges underground).
        Vec3 side = new Vec3(-n.z, 0, n.x);

        // Ray-clip the parabolic lava stream against solid floor/pillars.
        double clipF = 1.0;
        Vec3 splashPos = a.add(n.scale(length)).add(0, -height + 0.14, 0);
        Vec3 prevPt = a.add(n.scale(0.55)).add(0, 0.14, 0);
        for (int s = 1; s <= 8; s++) {
            double f = s / 8.0;
            Vec3 pt = a.add(n.scale(length * f)).add(0, -height * f * f + 0.14, 0);
            var ray = world.clip(new ClipContext(prevPt, pt, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
            if (ray.getType() != HitResult.Type.MISS) {
                double segFrac = prevPt.distanceTo(pt) > 1e-5 ? prevPt.distanceTo(ray.getLocation()) / prevPt.distanceTo(pt) : 0.0;
                clipF = Math.max(0.08, (s - 1 + segFrac) / 8.0);
                splashPos = ray.getLocation().add(0, 0.08, 0);
                break;
            }
            prevPt = pt;
        }
        double clippedLen = length * clipF;

        mouth(i, age, a, n, side, length, height, grow, clipF);

        for (int j = 0; j <= 7; j++) {
            double f = clipF * j / 7.0;
            Vec3 k = a.add(n.scale(length * f)).add(0, -height * f * f + 0.14, 0);
            double cloth = 0.12 + 0.52 * f;
            for (int z = -1; z <= 1; z += 2) {
                Vec3 hot = k.add(side.scale(z * cloth + Math.sin(age * 0.24 + f * 7.0 + i) * 0.19));
                CalderaDuel.fx((age + j) % 4 == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, hot, 1, 0.11, 0.13, 0.11, 0.016);
            }
        }
        // Crisp floor/pillar splash ring at clipped stream terminus.
        if (age % 2 == 0) {
            for (int j = 0; j < 6; j++) {
                double ang = age * 0.25 + j * (Math.PI / 3.0);
                Vec3 rim = splashPos.add(Math.cos(ang) * 0.85, 0.08, Math.sin(ang) * 0.85);
                CalderaDuel.fx(j % 2 == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, rim, 1, 0.08, 0.10, 0.08, 0.025);
            }
            if (age % 4 == 0) CalderaDuel.fx(ParticleTypes.LARGE_SMOKE, splashPos, 3, 0.55, 0.26, 0.55, 0.035);
        }

        if (age < 10 || age % 5 != 0) return;
        long now = world.getGameTime();
        for (var player : r.bossPlayers()) {
            if (!CalderaDuel.validVictim(player)
                || now - jetHit.getOrDefault(player.getUUID(), -1000L) < 18
                || now - lastHazardHit.getOrDefault(player.getUUID(), -1000L) < 6) {
                continue;
            }
            Vec3 pos = player.position();
            Vec3 line = pos.subtract(a);
            double along = line.dot(n);
            double lateral = Math.abs(line.dot(side));
            if (along < -0.5 || along > clippedLen + 0.9 || lateral > 1.45 + Math.max(0.0, along) / 8.0) continue;
            double f = Math.clamp(along / Math.max(0.5, length), 0.0, clipF);
            double hotY = a.y - height * f * f;
            if (Math.abs(pos.y + 0.7 - hotY) > 1.35) continue;
            Vec3 arcPt = a.add(n.scale(length * f)).add(0, -height * f * f + 0.28, 0);
            var los = world.clip(new ClipContext(arcPt, player.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
            if (los.getType() != HitResult.Type.MISS) continue;
            if (r.bossDamage(player, g, 5.5)) {
                player.igniteForTicks(40);
                jetHit.put(player.getUUID(), now);
                lastHazardHit.put(player.getUUID(), now);
                waveHit.put(player.getUUID(), now);
            }
        }
    }

    static void kiln(RiftService r, Guardian g, int t) {
        for (int i = 0; i < 2; i++) {
            var p = seats[i];
            int local = t - 65 * i;
            if (p == null || local < 4 || local >= 126) {
                cords[i].clear();
                clearPlume(i);
                release(i);
                continue;
            }
            if (local > 116) clearPlume(i);
            var n = normal(faces[i]);
            if (plates[i] == null) plates[i] = new KilnPlate(i, p, n);
            var plate = plates[i];
            if (local >= 58 && (i == 0 ? !first : !second)) {
                if (i == 0) first = true;
                else second = true;
                tear(i, p, n);
            }
            Vec3 a = hand(g, i == 0 ? -1 : 1, 30, t);
            Vec3 b = plate.step(r, g, local);
            double launch = KilnMotion.ease((local - 15) / 18.0);
            double pull = KilnMotion.ease((local - 33) / 22.0);
            if (!plate.aborted) warnJet(g, i, local, Vec3.atCenterOf(p), n);

            // Detach hook at actual release / early-impact (tick 62 or plate.impact >= 0 or abort), NOT tick 69.
            boolean shouldDetach = plate.aborted || plate.impact >= 0 || local >= 62;
            if (shouldDetach && detachTick[i] < 0) {
                detachTick[i] = local;
                detachAnchor[i] = b;
                cords[i].recoilImpulse(a.subtract(b).add(0, 0.4, 0), plate.aborted ? 0.42 : 0.36);
            }
            if (local == 33 && !recoilDone[i]) {
                recoilDone[i] = true;
                cords[i].recoilImpulse(n.scale(-0.6).add(0, 0.5, 0), 0.32);
            }

            int endRetract = detachTick[i] >= 0 ? detachTick[i] + 18 : 80;
            if (local < endRetract) {
                Vec3 tip;
                double retract = 0.0;
                if (detachTick[i] >= 0) {
                    retract = KilnMotion.ease((local - detachTick[i]) / 18.0);
                    tip = detachAnchor[i].lerp(a, retract).add(0, 1.3 * Math.sin(Math.PI * retract), 0);
                } else {
                    tip = a.lerp(b, launch);
                }
                cords[i].place(
                    world, a, tip,
                    (1.27 * (1.0 - pull) + 0.07) * launch + 0.52 * Math.sin(Math.PI * retract),
                    0.39 * (1.0 - pull),
                    local * 0.22,
                    0.8, 0.55, true
                );
                if (local >= 34 && local < 58 && !plate.aborted && cords[i].nodes.size() > 1) {
                    var spark = ChainDynamics.at(cords[i].nodes, 1.0 - (local - 34) % 12 / 12.0);
                    CalderaDuel.fx(ParticleTypes.ELECTRIC_SPARK, spark, 3, 0.04, 0.07, 0.04, 0.01);
                }
                if (local == 33 || local == 52 || local == detachTick[i]) {
                    CalderaDuel.sound(b, sound(local == detachTick[i] ? "block.chain.break" : "block.chain.hit"), 1.2f, local == 52 ? 0.55f : 0.86f);
                    CalderaDuel.fx(ParticleTypes.CRIT, b, 10, 0.29, 0.29, 0.29, 0.04);
                }
            } else {
                cords[i].clear();
            }

            if (local >= 59 && local <= 116 && !plate.aborted) plume(r, g, i, local - 59);
            else if (plate.aborted) clearPlume(i);
        }
    }

    static void tick(RiftService r, Guardian g) {
        if (g.tickCount % 200 == 0) ForgeMesh.pruneLive(world);
        int c = g.cast();
        int t = Math.max(0, (int) g.castAge(0));
        if (c != prevCast || t + 1 < prevAge) {
            clearRopes();
            hit.clear();
            oldForward = g.getYRot();
            castOrdinal++;
            lashSide = pickLashSide(r, g, oldForward);
            if (prevCast == 30 && c != 30) finishKiln(world);
            prevCast = c;
        }
        prevAge = t;
        if (c == 27 && g.castTicks() > 144) {
            prologue(g, t);
            return;
        }
        ForgeMesh.remove(fissure);
        fissure = null;
        adorn(g, c, t, 1.0);
        if (c == 30 && kiln) kiln(r, g, t);
        else if (KilnMotion.impact(c) > 0) lash(r, g, c, t);
        else {
            cords[0].clear();
            cords[1].clear();
        }
    }
}
