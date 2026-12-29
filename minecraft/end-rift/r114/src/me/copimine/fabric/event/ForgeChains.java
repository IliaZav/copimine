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
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.*;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/** Hot chains of the third form. Rendering from native linked meshes and hits from those SAME swept nodes. */
public final class ForgeChains implements DedicatedServerModInitializer {
    static ServerLevel world;
    static Guardian actor;
    static final ForgeMesh.Rope[] cords = {new ForgeMesh.Rope(), new ForgeMesh.Rope(), new ForgeMesh.Rope(), new ForgeMesh.Rope()};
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
    static final Display.ItemDisplay[][] tongues = new Display.ItemDisplay[2][10];
    static final Display.ItemDisplay[] breachRim = new Display.ItemDisplay[2];
    static final Display.ItemDisplay[] splashRing = new Display.ItemDisplay[2];
    static final Display.ItemDisplay[] warnRing = new Display.ItemDisplay[2];
    private static final Brightness FULLBRIGHT = new Brightness(15, 15);
    private static final Set<UUID> litLinks = new HashSet<>();
    private static final Vec3[] detachAnchor = new Vec3[2];
    private static final int[] detachTick = {-1, -1};
    private static final boolean[] recoilDone = new boolean[2];

    static void lightRope(ForgeMesh.Rope rope) {
        if (rope == null) return;
        for (var e : rope.links) {
            if (e != null && e.isAlive() && litLinks.add(e.getUUID())) {
                ((me.copimine.fabric.caldera.mixin.DisplayRig) e).cm$light(FULLBRIGHT);
            }
        }
        if (rope.tip != null && rope.tip.isAlive() && litLinks.add(rope.tip.getUUID())) {
            ((me.copimine.fabric.caldera.mixin.DisplayRig) rope.tip).cm$light(FULLBRIGHT);
        }
    }

    static Quaternionf wallBasis(Vec3 n) {
        Vec3 side = new Vec3(-n.z, 0, n.x).normalize();
        Vec3 up = side.cross(n).normalize();
        Matrix3f mat = new Matrix3f(
            (float) side.x, (float) side.y, (float) side.z,
            (float) up.x, (float) up.y, (float) up.z,
            (float) n.x, (float) n.y, (float) n.z
        );
        return new Quaternionf().setFromNormalized(mat).normalize();
    }

    static Vec3 floorAt(Guardian g, Vec3 xzRef, double topY, double fallbackY) {
        var ray = world.clip(new ClipContext(
            new Vec3(xzRef.x, topY, xzRef.z),
            new Vec3(xzRef.x, fallbackY - 3.5, xzRef.z),
            ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE,
            g
        ));
        double y = ray.getType() != HitResult.Type.MISS ? ray.getLocation().y : fallbackY;
        return new Vec3(xzRef.x, y + 0.08, xzRef.z);
    }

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
                cuffs[i] = ForgeMesh.item(world, a, "kiln_wrist", null, true);
            }
            double locking = c==27 ? KilnMotion.ease((t-(i==0?50:70))/16.0) : 1;
            float n = (float) (g.getBbHeight() * 0.147 * blend * locking);
            Vec3 dir = new Vec3(hp.dirX(), hp.dirY(), hp.dirZ());
            ForgeMesh.pose(cuffs[i], a.add(dir.scale(n * -0.18)), dir, n, n * 0.88f, n, (float) Math.toRadians(g.getYRot()));
        }
    }

    static void clearPlume(int i) {
        for (int j = 0; j < tongues[i].length; j++) {
            ForgeMesh.remove(tongues[i][j]);
            tongues[i][j] = null;
        }
        ForgeMesh.remove(breachRim[i]);
        breachRim[i] = null;
        ForgeMesh.remove(splashRing[i]);
        splashRing[i] = null;
        ForgeMesh.remove(warnRing[i]);
        warnRing[i] = null;
    }

    static void mouth(int i, int age, Vec3 a, Vec3 n, Vec3 side, double len, double height, double grow) {
        mouth(i, age, a, n, side, len, height, grow, 1.0);
    }

    static void mouth(int i, int age, Vec3 a, Vec3 n, Vec3 side, double len, double height, double grow, double clipF) {
        double maxF = Math.clamp(clipF, 0.05, 1.0);
        int segs = tongues[i].length;
        for (int j = 0; j < segs; j++) {
            double u = (double) j / segs;
            double f = maxF * u;
            double f2 = maxF * (j + 1) / (double) segs;
            Vec3 a1 = a.add(n.scale(len * f)).add(0, -height * f * f + 0.14, 0).add(side.scale(0.14 * Math.sin(age * 0.18 - f * 7.8) * f));
            Vec3 a2 = a.add(n.scale(len * f2)).add(0, -height * f2 * f2 + 0.14, 0).add(side.scale(0.14 * Math.sin(age * 0.18 - f2 * 7.8) * f2));
            Vec3 mid = a1.lerp(a2, 0.5);
            if (tongues[i][j] == null || !tongues[i][j].isAlive()) {
                tongues[i][j] = ForgeMesh.item(world, mid, "kiln_lava_tongue", null, true);
            }
            double lipBoost = j == 0 ? 1.28 : 1.0;
            float width = (float) ((0.95 + 0.70 * f + 0.17 * Math.sin(age * .38 - f * 10.2)) * lipBoost * Math.min(1.0, grow * 1.9));
            ForgeMesh.pose(tongues[i][j], mid, a2.subtract(a1), width, (float) (a1.distanceTo(a2) * 1.18), width * 0.94f, (float) (0.28 * Math.sin(age * 0.08 + j * 0.45)));
        }
    }

    static void clearRopes() {
        for (var c : cords) c.clear();
        litLinks.clear();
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
        if (t < peak - 13 || t > peak + 14) {
            cords[0].clear();
            cords[1].clear();
            return;
        }
        if (t <= peak - 13 || !Double.isFinite(oldForward)) {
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
            // Pay out a short coil before the strike, retrieve it after the recoil.
            double spool = KilnMotion.ease((t-peak+13)/5.0)*(1-KilnMotion.ease((t-peak-8)/6.0));
            double slack = spool*(1-extension);
            b=stopAtWall(g,a,b.add(f.scale(.75*slack)).add(0,-.52*slack,0));
            // Pre-strike molten ground-arc telegraph ribbon so every chain whip reads cleanly before contact
            if (t >= peak - 11 && t <= peak - 3) {
                double pLead = (t - (peak - 11)) / 8.0;
                double arcSpan = c == 10 ? 22.0 : c == 11 ? 16.0 : 120.0;
                int segs = c == 10 || c == 11 ? 4 : 6;
                for (int sIdx = 0; sIdx <= segs; sIdx++) {
                    double frac = sIdx / (double) segs;
                    double yawOff = c == 11 ? 0.0 : side * (arcSpan * 0.5 - arcSpan * frac);
                    var dirT = forward(oldForward + yawOff);
                    double distT = c == 11 ? 1.5 + frac * 5.8 : (c == 10 ? 1.6 + frac * 3.8 : 4.2 + 1.4 * Math.sin(frac * Math.PI));
                    Vec3 tp = g.position().add(dirT.scale(distT)).add(0, 0.22, 0);
                    CalderaDuel.fx(pLead > 0.65 && (sIdx & 1) == 0 ? ParticleTypes.LAVA : ParticleTypes.SMALL_FLAME, tp, 1, 0.08, 0.05, 0.08, 0.01);
                    if (sIdx == segs && t % 2 == 0) CalderaDuel.fx(ParticleTypes.CRIT, tp.add(0, 0.35, 0), 1, 0.1, 0.1, 0.1, 0.02);
                }
            }
            if(t==peak-10)CalderaDuel.sound(a,sound("block.chain.place"),.95f,side<0?.82f:1.06f);
            if(t==peak+6){
                rope.recoilImpulse(a.subtract(b).normalize(),.22);
                CalderaDuel.sound(a,sound("block.chain.break"),.85f,side<0?.92f:1.12f);
            }
            if (t == peak - 4) {
                Vec3 swingDir = new Vec3(-f.z * side, c == 10 ? -0.9 : 0.2, f.x * side);
                rope.whipImpulse(swingDir, c == 10 ? 0.34 : 0.26);
                CalderaDuel.sound(a, SoundEvents.BLAZE_SHOOT.value(), 1.05f, c == 10 ? 0.68f : 1.18f);
                CalderaDuel.sound(a, sound("block.chain.step"), 1.0f, 1.25f);
            }
            rope.place(world, a, b, 0.09 + 0.47 * (1.0 - extension), 0.27 * (1.0 - extension), t * 0.36, 0.68, 0.58, true);
            lightRope(rope);
            if (t == peak) {
                rope.recoilImpulse(f.scale(-1.0).add(0, 0.25, 0), c == 10 ? 0.36 : 0.22);
                if (c == 10 && i == 0) CalderaDuel.spawnShock(b, 0.9, 5.2, 13);
                CalderaDuel.sound(b, sound(c == 10 ? "block.anvil.land" : "block.chain.hit"), 1.45f, c == 10 ? 0.56f : 0.88f);
                CalderaDuel.sound(b, sound("block.chain.step"), 1.1f, c == 10 ? 0.62f : 0.95f);
                CalderaDuel.fx(ParticleTypes.LAVA, b, 20, 0.52, 0.24, 0.52, 0.09);
                CalderaDuel.fx(ParticleTypes.FLAME, b, 18, 0.45, 0.22, 0.45, 0.08);
                for (int k = 0; k < 10; k++) {
                    double ang = k * (Math.PI * 0.2);
                    CalderaDuel.fx(k % 2 == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, b.add(Math.cos(ang) * 0.95, 0.14, Math.sin(ang) * 0.95), 2, 0.10, 0.10, 0.10, 0.06);
                }
            }
            if (Math.abs(t - peak) <= 7 && rope.nodes.size() > 2) {
                // A travelling ember follows the tension front, then returns on the recoil.
                double front=t<=peak?(t-peak+7)/7.0:1-(t-peak)/7.0;
                for (int j = 1; j < rope.nodes.size(); j++) {
                    if(Math.abs(j/(double)(rope.nodes.size()-1)-front)>.16)continue;
                    CalderaDuel.fx((j & 1) == 0 ? ParticleTypes.FLAME : ParticleTypes.LAVA, rope.nodes.get(j), 1, 0.06, 0.06, 0.06, 0.018);
                }
            }
            if (t < peak - 2 || t > peak + 4) continue;
            for (var p : r.bossPlayers()) {
                if (!CalderaDuel.validVictim(p)
                    || hit.contains(p.getUUID())
                    || world.getGameTime() - bodyHit.getOrDefault(p.getUUID(), -1000L) < 8
                    || !swept(rope, p, 0.42)
                    || !r.bossClear(g, a, p.getEyePosition())) {
                    continue;
                }
                hit.add(p.getUUID());
                double whipDmg = c == 10 ? 9.0 : (c == 11 ? 8.0 : 7.0);
                if (r.bossDamage(p, g, whipDmg)) {
                    p.igniteForTicks(25);
                    CalderaDuel.sound(p.position(), sound("block.chain.hit"), 1.25f, 0.78f);
                    CalderaDuel.sound(p.position(), SoundEvents.PLAYER_ATTACK_CRIT, 1.1f, 0.88f);
                    var delta = rope.prior.size() < 2 ? f : rope.nodes.getLast().subtract(rope.prior.getLast()).multiply(1, 0, 1);
                    // Use the struck link's velocity rather than a tip that may already be recoiling.
                    double nearest=Double.MAX_VALUE;
                    for(int k=1;k<Math.min(rope.nodes.size(),rope.prior.size());k++){
                        Vec3 link=rope.nodes.get(k);
                        double gap=link.distanceToSqr(p.position().add(0,.94,0));
                        if(gap<nearest){nearest=gap;delta=link.subtract(rope.prior.get(k)).multiply(1,0,1);}
                    }
                    var impulse = delta.lengthSqr() > 1e-6 ? delta.normalize() : f;
                    if(c==10)impulse=p.position().subtract(g.position()).multiply(1,0,1).normalize();
                    if(c==11)impulse=f;
                    rope.recoilImpulse(impulse.scale(-1).add(0,.24,0),.19);
                    p.push(impulse.x * 0.32, c == 10 ? 0.25 : 0.15, impulse.z * 0.32);
                    CalderaDuel.fx(ParticleTypes.LAVA, p.position().add(0, 1, 0), 8, 0.27, 0.31, 0.27, 0.04);
                    p.syncVelocity = true;
                    CalderaDuel.LOG.info("KILN_WHIP_HIT cast={} side={} age={} sameNodes={} victim={}", c, side, t, rope.nodes.size(), p.getUUID());
                }
            }
        }
        if (!dual) cords[lashSide < 0 ? 1 : 0].clear();
    }

    // Resolve only the signed room perimeter, never punch or mutate a neighbouring block.
    static Vec3 wallContact(Vec3 center,int dx,int dz,double radius,double height){
        Vec3 from=center.add(dx*(radius-1),height,dz*(radius-1));
        Vec3 to=center.add(dx*(radius+2),height,dz*(radius+2));
        if(world.hasChunkAt(BlockPos.containing(from))&&world.hasChunkAt(BlockPos.containing(to))){
            var hit=world.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,actor));
            if(hit.getType()==HitResult.Type.BLOCK)return hit.getLocation();
        }
        return center.add(dx*radius,height,dz*radius);
    }
    static void prologue(Guardian g, int t) {
        var base = g.position().add(0, 0.035, 0);
        if (t >= 8 && t < 460) {
            if (fissure == null || !fissure.isAlive()) {
                fissure = ForgeMesh.item(world, base, "kiln_ground_tear", null, true);
            }
            double swell = t < 340
                ? 0.72 * KilnMotion.ease((t - 8) / 110.0) + 0.28 * KilnMotion.ease((t - 120) / 220.0)
                : 1.0 - KilnMotion.ease((t - 380) / 80.0);
            float pulse = t >= 335 && t <= 385 ? 1.0f + 0.05f * (float) Math.sin(t * 0.55) : 1.0f;
            float f = (float) Math.max(0.0, swell) * pulse;
            ForgeMesh.pose(fissure, base, new Vec3(0, 1, 0), 9.5f * f, 0.16f * Math.max(0.25f, f), 6.5f * f, 0.46f);
            if (t == 12) {
                var rs = RiftService.get();
                if (rs != null) {
                    AbyssalSpecials.raidTitle(world, rs.bossPlayers(), "§6§lПЕЧЬ ПРОБУЖДАЕТСЯ", "§7Цепи кузницы рвутся из глубины…", 52);
                }
                CalderaDuel.sound(base, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.15f, 0.56f);
            }
            if (t == 24 || t == 64 || t == 280) CalderaDuel.sound(base, sound("block.chain.break"), 1.2f, t == 24 ? 0.58f : t == 64 ? 0.85f : 0.50f);
            if (t >= 32 && t <= 68 && t % 6 == 0) {
                CalderaDuel.sound(base, sound(t % 12 == 0 ? "block.chain.place" : "block.chain.step"), 1.0f, 0.65f + (t - 32) * 0.008f);
            }
            if (t >= 72 && t <= 168 && t % 16 == 0) {
                CalderaDuel.sound(base, sound("block.chain.step"), 0.85f, 0.72f + (t - 72) * 0.003f);
            }
            if (t >= 170 && t <= 212 && t % 7 == 0) {
                CalderaDuel.sound(base, sound("block.chain.place"), 0.95f, 0.75f + (t - 170) * 0.009f);
            }
            if (t == 216 || t == 234) {
                CalderaDuel.sound(base, SoundEvents.TRIDENT_THROW.value(), 1.3f, t == 216 ? 0.62f : 0.54f);
                CalderaDuel.sound(base, sound("block.chain.hit"), 1.15f, 0.72f);
            }
            if (t >= 274 && t <= 334 && t % 15 == 0) {
                CalderaDuel.sound(base, sound("block.chain.step"), 1.1f, 0.54f + (t - 274) * 0.004f);
                CalderaDuel.sound(base, SoundEvents.IRON_DOOR_CLOSE, 0.9f, 0.52f);
            }
            if (t >= 358 && t <= 414 && t % 14 == 0) {
                CalderaDuel.sound(base, sound(t % 28 == 0 ? "block.chain.break" : "block.chain.step"), 0.95f, 0.88f);
            }
            if (t == 340) {
                var rs = RiftService.get();
                if (rs != null) {
                    AbyssalSpecials.raidTitle(world, rs.bossPlayers(), "§c§lКУЗНИЦА РАЗЛОМА", "§eПериметр в огне — берегись цепей и плит!", 56);
                }
                AbyssalSpecials.visualLightning(world, base.x, base.y + 0.4, base.z);
                CalderaDuel.spawnShock(base, 1.8, 15.5, 22);
                CalderaDuel.spawnShock(base, 1.0, 9.8, 16);
                CalderaDuel.sound(base, sound("block.anvil.land"), 1.5f, 0.46f);
                CalderaDuel.fx(ParticleTypes.LAVA, base.add(0, 0.25, 0), 28, 2.2, 0.4, 2.2, 0.09);
                CalderaDuel.fx(ParticleTypes.FLAME, base.add(0, 0.35, 0), 32, 2.6, 0.5, 2.6, 0.11);
                CalderaDuel.fx(ParticleTypes.LARGE_SMOKE, base.add(0, 0.4, 0), 24, 2.4, 0.6, 2.4, 0.06);
                for (int k = 0; k < 16; k++) {
                    double ang = k * (Math.PI * 2.0 / 16.0);
                    CalderaDuel.fx(ParticleTypes.LAVA, base.add(Math.cos(ang) * 4.2, 0.22, Math.sin(ang) * 4.2), 2, 0.18, 0.12, 0.18, 0.06);
                }
            }
            if (t % 6 == 0 && t < 410) {
                CalderaDuel.fx(t < 240 ? ParticleTypes.FLAME : ParticleTypes.LAVA, base.add(Math.sin(t * 0.41) * 2.4, 0.14, Math.cos(t * 0.32) * 1.4), 4, 0.35, 0.16, 0.35, 0.04);
            }
        } else {
            ForgeMesh.remove(fissure);
            fissure = null;
        }
        var f = forward(g.getYRot());
        var rift = RiftService.get();
        double arenaR = (rift != null && rift.arena() != null) ? Math.clamp(rift.arena().radius() - 1.5, 14.0, 33.0) : 26.0;
        Vec3 arenaC = (rift != null && rift.arena() != null)
            ? new Vec3(rift.arena().x(), g.getY(), rift.arena().z())
            : g.position();

        // Phase A (t=24..210): Two colossal forged chains erupt out of the ground fissure and clamp onto the boss's wrists!
        // Phase B (t=215..425): Boss hurls 4 massive glowing chains straight into all 4 walls of the square arena,
        // wrenching the entire square room into an infernal caldera on impact (t=268)!
        for (int j = 0; j < 2; j++) {
            int side = j == 0 ? -1 : 1;
            int launch = j == 0 ? 32 : 52;
            var rope = cords[j];
            if (t < launch || (t >= 425 && t < 530) || t >= 682) {
                rope.clear();
                continue;
            }
            if (t >= 530) continue;
            Vec3 a = hand(g, side, 27, t);
            if (t < 215) {
                Vec3 source = base.add(rotate(new Vec3(-side * 2.25, 0.04, -side * 0.85), f));
                double l = KilnMotion.ease((t - launch) / 18.0);
                double snap = KilnMotion.ease((t - launch - 18) / 26.0);
                // The last link climbs around the outside of the forearm, then locks on the exact FK socket.
                double wrap = Math.sin(l*Math.PI);
                Vec3 end = source.lerp(a, l).add(rotate(new Vec3(side*.62*wrap*Math.cos(l*Math.PI*2),
                        .82*wrap, .62*wrap*Math.sin(l*Math.PI*2)), f));
                // Wind the free length back onto the wrist before casting into the wall.
                source=source.lerp(a,KilnMotion.ease((t-170)/45.0));
                rope.place(world, source, end, 0.14 + 0.42 * (1.0 - snap), 0.24 * (1.0 - snap), t * 0.17, 0.68, 0.56, true);
                lightRope(rope);
                if (t == launch + 18) {
                    rope.recoilImpulse(source.subtract(a).normalize(), 0.34);
                    CalderaDuel.sound(a, sound("block.anvil.land"), 1.3f, 0.72f);
                    CalderaDuel.fx(ParticleTypes.LAVA, a, 16, 0.25, 0.25, 0.25, 0.06);
                    CalderaDuel.fx(ParticleTypes.FLAME, a, 14, 0.25, 0.25, 0.25, 0.05);
                }
            } else {
                // Hurl primary chains violently into East/West arena walls (impact at t=252)
                double hurl = KilnMotion.ease((t - 215) / 36.0);
                double ret = KilnMotion.ease((t - 355) / 65.0);
                Vec3 wallTarget = wallContact(arenaC,side,0,arenaR,5.8);
                Vec3 tip = a.lerp(wallTarget, hurl * (1.0 - ret));
                rope.place(world, a, tip, 0.45 * (1.0 - hurl) + 0.12, 0.18, t * 0.22, 0.78, 0.64, true);
                lightRope(rope);
                if (t == 251) {
                    rope.recoilImpulse(a.subtract(wallTarget).normalize(), 0.48);
                    AbyssalSpecials.visualLightning(world, wallTarget.x, wallTarget.y, wallTarget.z);
                    CalderaDuel.sound(wallTarget, sound("block.anvil.land"), 2.0f, 0.48f);
                    CalderaDuel.sound(base, sound("entity.generic.explode"), 1.6f, 0.58f);
                    CalderaDuel.fx(ParticleTypes.EXPLOSION_EMITTER, wallTarget, 1, 0, 0, 0, 0);
                    CalderaDuel.fx(ParticleTypes.LAVA, wallTarget, 26, 1.4, 2.2, 2.2, 0.12);
                    CalderaDuel.fx(ParticleTypes.FLAME, wallTarget, 32, 1.4, 2.2, 2.2, 0.10);
                    for (int h = 0; h < 6; h++) CalderaDuel.fx(ParticleTypes.FLAME, wallTarget.add(0, h * 1.1 - 2.0, 0), 4, 0.5, 0.35, 0.5, 0.05);
                }
            }
        }
        // R114 Phase C (t=530..680): Combat-ready dual wrist-chain crack flourishes synced to PhaseThreeMotion beats 545/615/680!
        if (t >= 530 && t < 682) {
            double env = KilnMotion.ease((t - 530) / 14.0) * (1.0 - KilnMotion.ease((t - 658) / 24.0));
            for (int j = 0; j < 2; j++) {
                int side = j == 0 ? -1 : 1;
                Vec3 a = hand(g, side, 27, t);
                double beat = Math.sin((t - 530) * 0.095 + j * 1.4);
                Vec3 aim = forward(g.getYRot() + side * (46.0 - 24.0 * beat));
                Vec3 tip = stopAtWall(g, a, a.add(aim.scale(2.2 + 1.4 * env)).add(0, -0.55 + 0.65 * Math.cos((t - 530) * 0.08 + j), 0));
                cords[j].place(world, a, tip, 0.24 + 0.16 * (1.0 - env), 0.16, t * 0.26 + j, 0.64, 0.52, true);
                lightRope(cords[j]);
                if (t == 545 || t == 615) {
                    cords[j].recoilImpulse(aim.scale(-1.0).add(0, 0.3, 0), 0.24);
                    if (j == 0) CalderaDuel.sound(a, sound("block.chain.hit"), 1.15f, t == 545 ? 0.84f : 0.68f);
                    CalderaDuel.fx(ParticleTypes.LAVA, tip, 6, 0.22, 0.22, 0.22, 0.05);
                }
            }
        } else if (t >= 682) {
            cords[0].clear();
            cords[1].clear();
        }
        // Secondary pair of chains slammed into North/South square arena walls (t=232..425, impact t=268 -> FULL ARENA IGNITION!)
        for (int j = 0; j < 2; j++) {
            int side = j == 0 ? -1 : 1;
            var rope = cords[2 + j];
            if (t < 232 || t >= 425) {
                rope.clear();
                continue;
            }
            Vec3 shoulder = hand(g,side,27,t);
            double hurl = KilnMotion.ease((t - 232) / 36.0);
            double ret = KilnMotion.ease((t - 355) / 65.0);
            Vec3 wallTarget = wallContact(arenaC,0,side,arenaR,6.2);
            Vec3 tip = shoulder.lerp(wallTarget, hurl * (1.0 - ret));
            rope.place(world, shoulder, tip, 0.42 * (1.0 - hurl) + 0.12, 0.18, t * 0.22 + j, 0.78, 0.64, true);
            lightRope(rope);
            if (t == 268) {
                rope.recoilImpulse(shoulder.subtract(wallTarget).normalize(), 0.48);
                AbyssalSpecials.visualLightning(world, wallTarget.x, wallTarget.y, wallTarget.z);
                CalderaDuel.sound(wallTarget, sound("block.anvil.land"), 2.0f, 0.45f);
                CalderaDuel.fx(ParticleTypes.EXPLOSION_EMITTER, wallTarget, 1, 0, 0, 0, 0);
                CalderaDuel.fx(ParticleTypes.LAVA, wallTarget, 28, 2.2, 2.2, 1.4, 0.12);
                CalderaDuel.fx(ParticleTypes.FLAME, wallTarget, 34, 2.2, 2.2, 1.4, 0.10);
                for (int h = 0; h < 6; h++) CalderaDuel.fx(ParticleTypes.FLAME, wallTarget.add(0, h * 1.1 - 2.0, 0), 4, 0.5, 0.35, 0.5, 0.05);
            }
        }
        // Sweeping square perimeter ignition wave right after all 4 wall chains lock in (t=270..340)!
        if (t >= 270 && t <= 340 && t % 4 == 0) {
            for (var rope : cords) {
                if (rope.nodes.size() > 2) {
                    double u = 1.0 - ((t - 270) % 16) / 15.0;
                    Vec3 spark = ChainDynamics.at(rope.nodes, u);
                    CalderaDuel.fx(ParticleTypes.LAVA, spark, 2, 0.14, 0.14, 0.14, 0.03);
                    CalderaDuel.fx(ParticleTypes.FLAME, spark, 2, 0.12, 0.12, 0.12, 0.02);
                }
            }
        }
        if (t >= 270 && t <= 345 && t % 5 == 0) {
            double sweep = (t - 270) / 75.0;
            double rNow = arenaR * (1.0 - 0.68 * sweep);
            for (int k = 0; k < 20; k++) {
                double ang = k * (Math.PI * 2.0 / 20.0);
                double edge=rNow/Math.max(Math.abs(Math.cos(ang)),Math.abs(Math.sin(ang)));
                Vec3 rim = arenaC.add(Math.cos(ang) * edge, 0.35 + 0.4 * Math.sin(sweep * Math.PI), Math.sin(ang) * edge);
                CalderaDuel.fx(k % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.LAVA, rim, 2, 0.25, 0.22, 0.25, 0.05);
            }
        }
        if (t >= 50) adorn(g, 27, t, 1.0);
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
        // Compute centroid of valid victims for target-biased socket scoring (still strictly leased & clear).
        double txSum = 0.0, tzSum = 0.0;
        int tCount = 0;
        var rs = RiftService.get();
        if (rs != null) {
            for (var vp : rs.bossPlayers()) {
                if (CalderaDuel.validVictim(vp)) {
                    txSum += vp.getX();
                    tzSum += vp.getZ();
                    tCount++;
                }
            }
        }
        double avgX = tCount > 0 ? txSum / tCount : g.getX();
        double avgZ = tCount > 0 ? tzSum / tCount : g.getZ();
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
                    double projX = v.getX() + 0.5 + n.x * reach(i);
                    double projZ = v.getZ() + 0.5 + n.z * reach(i);
                    double targetDist = Math.hypot(projX - avgX, projZ - avgZ);
                    double targetBonus = Math.min(18.0, Math.max(0.0, 22.0 - targetDist) * 0.85);
                    double cost = (v.getX() + 0.5 - x) * (v.getX() + 0.5 - x)
                        + (v.getZ() + 0.5 - z) * (v.getZ() + 0.5 - z)
                        + 2.2 * (v.getY() - preferredY) * (v.getY() - preferredY)
                        - targetBonus;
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
        ForgeMesh.remove(breachRim[i]);
        Vec3 rimPos = q.add(n.scale(0.52));
        breachRim[i] = ForgeMesh.item(world, rimPos, "kiln_breach_rim", null, true);
        if (breachRim[i] != null) {
            ForgeMesh.pose(breachRim[i], rimPos, wallBasis(n), 1.45f, 1.45f, 1.15f);
        }
        CalderaDuel.sound(q, sound("block.stone.break"), 1.3f, 0.61f);
        CalderaDuel.fx(ParticleTypes.LARGE_SMOKE, q, 20, 0.78, 0.74, 0.74, 0.06);
        CalderaDuel.fx(ParticleTypes.LAVA, q, 16, 0.66, 0.64, 0.62, 0.068);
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
        if (age < 24 || age >= 58) {
            ForgeMesh.remove(warnRing[i]);
            warnRing[i] = null;
            return;
        }
        var foot = floorAt(g, wall.add(n.scale(reach(i))), wall.y + 0.5, g.getY());
        double prog = Math.clamp((age - 24) / 34.0, 0.0, 1.0);
        if (warnRing[i] == null || !warnRing[i].isAlive()) {
            warnRing[i] = ForgeMesh.item(world, foot, "kiln_target_ring", null, true);
        }
        if (warnRing[i] != null) {
            float sz = (float) (6.2 * (1.0 - 0.50 * prog) + 0.2 * Math.sin(age * 0.5));
            ForgeMesh.pose(warnRing[i], foot, new Quaternionf().rotateY((float) (age * 0.09 * (i == 0 ? -1 : 1))), sz, 1.0f, sz);
        }
        if (age % 3 != 0) return;
        CalderaDuel.fx(ParticleTypes.SMALL_FLAME, foot.add(0, 0.12, 0), 3 + (age - 24) / 8, 0.65, 0.10, 0.65, 0.016);
        CalderaDuel.fx(ParticleTypes.FALLING_LAVA, wall.add(n.scale(0.55)), 2, 0.24, 0.18, 0.24, 0.012);
        if (age == 45) CalderaDuel.sound(foot, sound("block.lava.pop"), 0.9f, 0.65f);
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
        ForgeMesh.remove(warnRing[i]);
        warnRing[i] = null;
        Vec3 a = Vec3.atCenterOf(p);
        Vec3 n = normal(faces[i]);
        if (breachRim[i] == null || !breachRim[i].isAlive()) {
            breachRim[i] = ForgeMesh.item(world, a.add(n.scale(0.52)), "kiln_breach_rim", null, true);
        }
        if (breachRim[i] != null) {
            float rimPulse = (float) ((1.42 + 0.18 * Math.sin(age * 0.45)) * Math.min(1.0, grow * 1.4));
            ForgeMesh.pose(breachRim[i], a.add(n.scale(0.52)), wallBasis(n), rimPulse, rimPulse, 1.15f);
        }
        double length = reach(i) * grow;

        Vec3 side = new Vec3(-n.z, 0, n.x);

        // Ray-clip the parabolic lava stream against solid floor/pillars, with real downward floorY fallback.
        double clipF = 1.0;
        Vec3 splashPos = floorAt(g, a.add(n.scale(length)), a.y + 0.5, g.getY());
        double height = Math.max(0.4, a.y - splashPos.y + 0.08);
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

        if (splashRing[i] == null || !splashRing[i].isAlive()) {
            splashRing[i] = ForgeMesh.item(world, splashPos, "kiln_shock_ring", null, true);
        }
        if (splashRing[i] != null) {
            float sr = (float) (5.8 * (age >= 10 ? 1. : grow));
            ForgeMesh.pose(splashRing[i], splashPos, new Quaternionf().rotateY((float) (age * 0.16 * (i == 0 ? -1 : 1))), sr, 1.0f, sr);
        }

        for (int j = 0; j <= 8; j++) {
            double f = clipF * j / 8.0;
            Vec3 k = a.add(n.scale(length * f)).add(0, -height * f * f + 0.14, 0);
            double cloth = 0.12 + 0.56 * f;
            for (int z = -1; z <= 1; z += 2) {
                Vec3 hot = k.add(side.scale(z * cloth + Math.sin(age * 0.24 + f * 7.0 + i) * 0.19));
                CalderaDuel.fx((age + j) % 3 == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, hot, 1, 0.12, 0.13, 0.12, 0.018);
            }
        }
        // Dense pulsing floor splash surge pool + 4 outward surge tongues + billowing steam.
        if (age % 2 == 0) {
            for (int j = 0; j < 8; j++) {
                double ang = age * 0.22 + j * (Math.PI * 0.25);
                Vec3 rim = splashPos.add(Math.cos(ang) * (age >= 10 ? 2.85 : 2.85 * grow), 0.10, Math.sin(ang) * (age >= 10 ? 2.85 : 2.85 * grow));
                CalderaDuel.fx(j % 2 == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, rim, 1, 0.10, 0.12, 0.10, 0.028);
            }
            for (int tIdx = 0; tIdx < 4; tIdx++) {
                double ang = tIdx * (Math.PI * 0.5) + (i == 0 ? 0.35 : -0.35);
                double dx = Math.cos(ang), dz = Math.sin(ang);
                double surgeR = 0.45 + 2.39 * ((age * 0.061 + tIdx * 0.25) % 1.0);
                Vec3 tongue = splashPos.add(dx * surgeR, 0.14, dz * surgeR);
                CalderaDuel.fx(tIdx % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.LAVA, tongue, 2, 0.14, 0.08, 0.14, 0.032);
            }
            CalderaDuel.fx(ParticleTypes.CLOUD, splashPos.add(0, 0.25, 0), 2, 0.72, 0.28, 0.72, 0.032);
            if (age % 4 == 0) CalderaDuel.fx(ParticleTypes.LARGE_SMOKE, splashPos.add(0, 0.3, 0), 4, 0.78, 0.34, 0.78, 0.04);
        }

        if (age < 10 || age % 4 != 0) return;
        long now = world.getGameTime();
        for (var player : r.bossPlayers()) {
            if (!CalderaDuel.validVictim(player)
                || now - jetHit.getOrDefault(player.getUUID(), -1000L) < 18
                || now - lastHazardHit.getOrDefault(player.getUUID(), -1000L) < 6) {
                continue;
            }
            Vec3 pos = player.position();
            // 1) Check falling parabolic stream (wider vertical band 1.75 & hotY <= pos.y + 2.2).
            boolean streamHit = false;
            Vec3 losOrigin = splashPos.add(0, 0.35, 0);
            Vec3 line = pos.subtract(a);
            double along = line.dot(n);
            double lateral = Math.abs(line.dot(side));
            if (along >= -0.5 && along <= clippedLen + 0.9 && lateral <= 1.45 + Math.max(0.0, along) / 8.0) {
                double f = Math.clamp(along / Math.max(0.5, length), 0.0, clipF);
                double hotY = a.y - height * f * f;
                if (hotY <= pos.y + 2.2 && Math.abs(pos.y + 0.7 - hotY) <= 1.75) {
                    streamHit = true;
                    losOrigin = a.add(n.scale(length * f)).add(0, -height * f * f + 0.28, 0);
                }
            }
            // 2) Check splash surge pool around splashPos (distXZ <= 2.9, |pos.y - splashPos.y| <= 1.2).
            double distXZ = Math.hypot(pos.x - splashPos.x, pos.z - splashPos.z);
            boolean poolHit = distXZ <= 2.9 && Math.abs(pos.y - splashPos.y) <= 1.2;
            if (!streamHit && !poolHit) continue;
            var los = world.clip(new ClipContext(losOrigin, player.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, g));
            if (los.getType() != HitResult.Type.MISS) continue;
            if (r.bossDamage(player, g, 7.5)) {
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
                lightRope(cords[i]);
                if (local == 16 || local == 22 || local == 28) {
                    CalderaDuel.sound(a, sound("block.chain.place"), 1.05f, 0.72f + (local - 16) * 0.025f);
                }
                if (local == 36 || local == 42 || local == 48 || local == 54) {
                    CalderaDuel.sound(b, sound("block.chain.step"), 1.15f, 0.62f + (local - 36) * 0.022f);
                }
                if (local == 59) {
                    Vec3 breachPos = Vec3.atCenterOf(p).add(n.scale(0.65));
                    CalderaDuel.sound(breachPos, SoundEvents.BLAZE_SHOOT.value(), 1.35f, 0.54f);
                    CalderaDuel.sound(breachPos, sound("block.lava.pop"), 1.3f, 0.50f);
                    CalderaDuel.fx(ParticleTypes.LAVA, breachPos, 18, 0.45, 0.45, 0.45, 0.11);
                    CalderaDuel.fx(ParticleTypes.FLAME, breachPos, 22, 0.55, 0.50, 0.55, 0.09);
                    CalderaDuel.fx(ParticleTypes.LARGE_SMOKE, breachPos, 14, 0.50, 0.45, 0.50, 0.05);
                }
                if (local >= 34 && local < 58 && !plate.aborted && cords[i].nodes.size() > 1) {
                    var spark = ChainDynamics.at(cords[i].nodes, 1.0 - (local - 34) % 12 / 12.0);
                    CalderaDuel.fx(ParticleTypes.FLAME, spark, 3, 0.05, 0.08, 0.05, 0.02);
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
