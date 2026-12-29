package me.copimine.client;

import me.copimine.fabric.Protocol;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * R78 monumental Phase IV ring waves.
 * World validation uses absolute packet coordinates; all emitted vertices remain in the native camera-relative sink.
 */
final class PhaseFourRingFx {
    private static long lastLog = -1;
    public static volatile int nativeCount;
    public static volatile double nativeMaxHeight;

    private static final double MIN_SPIKE_BASE_H = 14.2;
    private static final double MAX_SPIKE_BASE_H = 17.0;
    private static final double MAX_RING_RADIUS = 128.0;
    private static final double SPACING = 1.05;
    private static final int MIN_COUNT = 6;
    private static final int MAX_COUNT = (int)Math.ceil(2*Math.PI*MAX_RING_RADIUS/SPACING);
    private static final int HEADROOM_SCAN = 19;
    private static final int OUTER_STEPS = 8;
    private static final int INNER_STEPS = 5;
    private static final int OUTER_SKIN = 0xff1c0c2b;
    private static final int OUTER_VEIN = 0xf4d87eff;
    private static final int INNER_GLOW = 0xf0ff74df;

    private static double smoothstep(double u) {
        u = Math.clamp(u, 0.0, 1.0);
        return u * u * (3.0 - 2.0 * u);
    }

    static double envelope(double radius, double arenaRadius) {
        double r = Double.isFinite(arenaRadius) && arenaRadius > 1.0
            ? Math.clamp(arenaRadius, 3.0, 256.0)
            : 55.0;
        double u = Math.clamp(radius / r, 0.0, 1.0);
        double rise = smoothstep(u / 0.10);
        double fall = 1.0;
        return rise * fall;
    }

    static void annulus(
        RiftSpellGeometry.Sink sink,
        Vec3 center,
        double radius,
        double half,
        double ignoredHeight,
        double start,
        double end,
        int oldCount,
        RiftSpellGeometry.Material material,
        int color,
        Protocol.Fx frame
    ) {
        var lease=ArenaSpectacle.current;
        if(lease!=null&&ArtistWave.active(lease.frame())&&lease.world()==Minecraft.getInstance().level&&
           lease.world().getGameTime()-lease.received()<=12)return;
        Minecraft m = Minecraft.getInstance();
        Level world = m == null ? null : m.level;
        emitWave(sink, center, radius, start, end, material, frame, world);
    }

    static void emitWave(
        RiftSpellGeometry.Sink sink,
        Vec3 center,
        double radius,
        double start,
        double end,
        RiftSpellGeometry.Material material,
        Protocol.Fx frame,
        Level world
    ) {
        if (sink == null || center == null || frame == null) return;
        if (material != RiftSpellGeometry.Material.CURRENT) return;
        if (!Double.isFinite(radius) || radius < 0.1 || radius > MAX_RING_RADIUS) return;
        if (!Double.isFinite(start) || !Double.isFinite(end) || end <= start) return;
        if (!Double.isFinite(frame.x()) || !Double.isFinite(frame.y()) || !Double.isFinite(frame.z())) return;
        if (!Double.isFinite(center.x) || !Double.isFinite(center.y) || !Double.isFinite(center.z)) return;

        double env = envelope(radius, frame.a());
        if (env <= 1e-4) {
            nativeCount = 0;
            nativeMaxHeight = 0.0;
            return;
        }

        int count = Math.clamp((int) Math.ceil((end - start) * radius / SPACING), MIN_COUNT, MAX_COUNT);
        int emitted = 0;
        double maxHeight = 0.0;

        // RiftSpellGeometry.emit has already subtracted the camera. Never query world blocks from center's relative coordinates.
        Vec3 absolute = new Vec3(frame.x(), frame.y(), frame.z());
        Vec3 camera = absolute.subtract(center);
        double innerOffset = Math.min(1.05, Math.max(0.35, radius * 0.04));

        for (int i = 0; i < count; i++) {
            double a = start + (i + 0.5) * (end - start) / count;
            double dx = Math.cos(a);
            double dz = Math.sin(a);
            double phase = a * 7.0 - radius*.105;
            double offset = 0.22 * Math.sin(phase * 1.6);
            double outerR = radius + offset;
            double x = absolute.x + dx * outerR;
            double z = absolute.z + dz * outerR;
            double y = absolute.y - 0.10;

            if (world != null) {
                BlockPos pos = BlockPos.containing(x, y, z);
                if (!world.hasChunkAt(pos)) continue;
                var hit = world.clip(new ClipContext(
                    new Vec3(x, y + 1.15, z),
                    new Vec3(x, y - 2.65, z),
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    CollisionContext.empty()
                ));
                if (hit.getType() == HitResult.Type.MISS
                    || hit.getDirection() != Direction.UP
                    || Math.abs(hit.getLocation().y - y) > 0.78) continue;
                y = hit.getLocation().y;
                BlockPos body = BlockPos.containing(x, y + 0.3, z);
                if (!world.getBlockState(body).getCollisionShape(world, body).isEmpty()
                    || !world.getBlockState(body).getFluidState().isEmpty()) continue;
            }

            // Base target height in [14.2, 17.0], smoothly scaled by travel envelope and roof headroom.
            double baseH = Math.clamp(
                15.6 + 0.90 * Math.sin(phase + 2.0) + 0.45 * Math.cos(phase * 1.81),
                MIN_SPIKE_BASE_H,
                MAX_SPIKE_BASE_H
            );
            double cappedH = baseH;
            if (world != null) {
                double room = 0.0;
                for (int k = 1; k <= HEADROOM_SCAN; k++) {
                    BlockPos pos = BlockPos.containing(x, y + k, z);
                    if (!world.hasChunkAt(pos) || !world.getBlockState(pos).getCollisionShape(world, pos).isEmpty()) {
                        break;
                    }
                    room = k;
                }
                if (room < 2.0) continue;
                cappedH = Math.min(baseH, Math.max(0.0, room - 1.0));
            }
            double h = cappedH * env;
            if (h < 0.08) continue;

            emitted++;
            maxHeight = Math.max(maxHeight, h);

            // Outer dark obsidian/stone crest with glowing crystal veins.
            double w = (0.40 + 0.12 * Math.sin(phase * 1.3)) * (0.45 + 0.55 * env);
            Vec3 prev = new Vec3(x, y, z).subtract(camera);
            for (int j = 1; j <= OUTER_STEPS; j++) {
                double t = j / (double) OUTER_STEPS;
                double lean = (0.46 * Math.sin(t * Math.PI) + 0.32 * t * t) * (0.5 + 0.5 * env);
                double sway = dz * 0.28 * Math.sin(t * Math.PI * 1.9 + phase) * t;
                double swayZ = -dx * 0.28 * Math.sin(t * Math.PI * 1.9 + phase) * t;
                Vec3 q = new Vec3(x + dx * lean + sway, y + h * t, z + dz * lean + swayZ).subtract(camera);
                double r0 = Math.max(0.02, w * (1.0 - (j - 1.0) / OUTER_STEPS * 0.86));
                double r1 = Math.max(0.02, w * (1.0 - t * 0.93));
                RiftSpellGeometry.tube(sink, prev, q, r0, r1, 4, RiftSpellGeometry.Material.STONE, OUTER_SKIN, false);
                {
                    Vec3 seam = new Vec3(-dz, 0, dx);
                    RiftSpellGeometry.tube(
                        sink,
                        prev.add(seam.scale(r0)),
                        q.add(seam.scale(r1)),
                        0.09 * (0.5 + 0.5 * env),
                        0.04 * (0.5 + 0.5 * env),
                        3,
                        RiftSpellGeometry.Material.CRYSTAL,
                        Math.sin(phase*2.-t*4.)>.55 ? 0xffc6efff : OUTER_VEIN,
                        false
                    );
                }
                prev = q;
            }

            // Leading luminous shear filament along the advancing obsidian crest base
            {
                Vec3 side = new Vec3(-dz, 0, dx);
                Vec3 b0 = new Vec3(x, y + 0.14, z).subtract(camera);
                RiftSpellGeometry.tube(
                    sink,
                    b0.subtract(side.scale(0.48 * (0.45 + 0.55 * env))),
                    b0.add(side.scale(0.48 * (0.45 + 0.55 * env))),
                    0.075 * env,
                    0.075 * env,
                    3,
                    RiftSpellGeometry.Material.CRYSTAL,
                    0xffe0a8ff,
                    false
                );
            }
            // Inner glowing crystal/magenta shock rib behind the outer stone crest.
            double innerR = Math.max(0.1, outerR - innerOffset);
            double ix = absolute.x + dx * innerR;
            double iz = absolute.z + dz * innerR;
            boolean innerClear = true;
            if (world != null) {
                BlockPos innerBody = BlockPos.containing(ix, y + 0.3, iz);
                innerClear = world.hasChunkAt(innerBody)
                    && world.getBlockState(innerBody).getCollisionShape(world, innerBody).isEmpty()
                    && world.getBlockState(innerBody).getFluidState().isEmpty();
            }
            if (innerClear) {
                double ih = h * (0.58 + 0.10 * Math.sin(phase * 2.1 + 1.0));
                double iw = w * 0.56;
                Vec3 iprev = new Vec3(ix, y, iz).subtract(camera);
                for (int j = 1; j <= INNER_STEPS; j++) {
                    double t = j / (double) INNER_STEPS;
                    double ilean = (innerOffset * 0.42 * t * t) + 0.20 * Math.sin(t * Math.PI) * env;
                    double isway = -dz * 0.16 * Math.sin(t * Math.PI * 1.6 + phase) * t;
                    double iswayZ = dx * 0.16 * Math.sin(t * Math.PI * 1.6 + phase) * t;
                    Vec3 iq = new Vec3(ix + dx * ilean + isway, y + ih * t, iz + dz * ilean + iswayZ).subtract(camera);
                    double ir0 = Math.max(0.02, iw * (1.0 - (j - 1.0) / INNER_STEPS * 0.84));
                    double ir1 = Math.max(0.02, iw * (1.0 - t * 0.92));
                    RiftSpellGeometry.tube(sink, iprev, iq, ir0, ir1, 3, RiftSpellGeometry.Material.CRYSTAL, INNER_GLOW, false);
                    iprev = iq;
                }
            }
        }

        nativeCount = emitted;
        nativeMaxHeight = maxHeight;
        if (world != null && Boolean.getBoolean("copimine.test.iv") && world.getGameTime() - lastLog >= 5) {
            lastLog = world.getGameTime();
            System.out.println(
                "IV_RING_RENDER actualWorld=" + absolute
                    + " camera=" + camera
                    + " wave=" + frame.c()
                    + " radius=" + radius
                    + " env=" + env
                    + " validTendrils=" + emitted
                    + " maxHeight=" + maxHeight
            );
        }
    }
}
