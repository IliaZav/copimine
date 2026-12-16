package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import me.copimine.endevent.domain.SpellCastPacket;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * Six huge cosmetic Kagune tendrils anchored on the Last Seal rim.
 *
 * <p>Client presentation only: the server's signed {@code CONTEXT_BIND} envelope
 * and {@code seal_dais} scene supply the arena centre, true outer rim radius,
 * ceiling headroom and 20% / 10% collapse stage; no block, collision or damage
 * logic reads this class. All six share one texture (the authored Kagune sheet,
 * nearest-upscaled for the arena-scale mesh) and one submission so the deferred
 * renderer batches them into a single draw.</p>
 */
final class ArenaTentacleRenderer {
    static final int TENTACLE_COUNT = 6;
    static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
            "copimineclient", "textures/entity/end_rift_arena_tentacle_hd.png");
    private static final RenderType LAYER = RenderTypes.entityTranslucent(TEXTURE);
    private static final int SIDES = 8;
    private static final int SPINE_POINTS = 17;
    private static final double TAU = Math.PI * 2.0D;
    private static final int FULL_BRIGHT = 0x00F000F0;
    // Opaque paint band in end_rift_tentacle_hd.png (rows 16..31 of 64).
    private static final double UV_V_MIN = 0.265D;
    private static final double UV_V_SPAN = 0.190D;
    private static final double[][] SECTION = section(SIDES);

    private static long seenAt;
    private static long lastSeenAt;
    private static long deathAt;
    private static long collapseChangedAt;
    private static int collapse;
    private static double centerX, centerY, centerZ;
    private static double arenaRadius;
    private static double arenaHeadroom = 36.0D;

    private ArenaTentacleRenderer() {
    }

    static RenderType layer() {
        return LAYER;
    }

    static void reset() {
        seenAt = 0L;
        lastSeenAt = 0L;
        deathAt = 0L;
        collapseChangedAt = 0L;
        collapse = 0;
        arenaRadius = 0.0D;
        arenaHeadroom = 36.0D;
    }

    static double resolveArenaRadius(SpellCastPacket cast, double signedArenaRadius) {
        if (Double.isFinite(signedArenaRadius) && signedArenaRadius >= 18.0D) {
            return Math.clamp(signedArenaRadius * 0.96D, 18.0D, 62.0D);
        }
        double outer = 0.0D;
        if (cast != null) {
            for (SpellCastPacket.Lane lane : cast.lanes()) {
                outer = Math.max(outer, Math.hypot(lane.x() - cast.x(), lane.z() - cast.z()));
            }
        }
        return outer <= 0.0D ? 27.0D : Math.clamp(outer / 0.43D, 18.0D, 62.0D);
    }

    static double resolveTentacleHeight(int index, int collapseStage, double radius, double headroom) {
        double scaleFactor = Math.clamp(radius / 27.0D, 0.85D, 1.48D);
        double desired = (21.5D + 3.5D * (index % 3) + 4.8D * collapseStage) * scaleFactor;
        double safeHeadroom = Double.isFinite(headroom) && headroom > 0.0D ? headroom : 36.0D;
        return Math.max(10.5D, Math.min(desired, safeHeadroom * 0.92D));
    }

    static double arenaRadiusForTest() {
        return arenaRadius;
    }

    static double arenaHeadroomForTest() {
        return arenaHeadroom;
    }

    /** Called once per frame while the signed scene is alive. */
    static void observe(SpellCastPacket cast, long sceneStartMillis, long now, long remainingMillis) {
        observe(cast, sceneStartMillis, now, remainingMillis, 0.0D, 36.0D);
    }

    static void observe(SpellCastPacket cast, long sceneStartMillis, long now, long remainingMillis,
                        double signedArenaRadius, double signedHeadroom) {
        if (cast == null || !"seal_dais".equals(cast.spellId()) || now < 0L) return;
        double radius = resolveArenaRadius(cast, signedArenaRadius);
        double headroom = Double.isFinite(signedHeadroom) && signedHeadroom > 0.0D
                ? Math.clamp(signedHeadroom, 12.0D, 72.0D) : 36.0D;
        boolean fresh = lastSeenAt == 0L || now - lastSeenAt > 1600L
                || Math.abs(cast.x() - centerX) > 1.0D
                || Math.abs(cast.z() - centerZ) > 1.0D
                || Math.abs(radius - arenaRadius) > 2.0D;
        if (fresh) {
            centerX = cast.x();
            centerY = cast.y();
            centerZ = cast.z();
            arenaRadius = radius;
            arenaHeadroom = headroom;
            // A late join sees the already-grown scene instead of replaying
            // its emergence from zero after the island has finished opening.
            seenAt = Math.min(now, Math.max(0L, sceneStartMillis));
            deathAt = 0L;
            collapseChangedAt = 0L;
            collapse = 0;
        } else {
            arenaHeadroom = headroom;
        }
        lastSeenAt = now;
        if (cast.stage() == 255) {
            if (deathAt == 0L) deathAt = now;
        } else {
            deathAt = 0L;
        }
        int nextCollapse = cast.stage() == 255 ? collapse
                : (cast.stage() & 64) != 0 ? 2 : (cast.stage() & 32) != 0 ? 1 : 0;
        if (nextCollapse != collapse) {
            collapse = nextCollapse;
            collapseChangedAt = now;
        }
    }

    // Opposite roots break through together, then the next pair answers.
    static double emergenceAt(long age, int index) {
        return smooth(clamp((age - (index % 3) * 520L) / 3460.0D));
    }

    /** Ends the show if the signed scene vanished; fades out if it was restoring. */
    static void render(LevelRenderContext context, Vec3 cameraPosition, long now) {
        if (context == null || cameraPosition == null || lastSeenAt == 0L || arenaRadius <= 0.0D) return;
        if (deathAt == 0L && now - lastSeenAt > 450L) deathAt = now;
        double death = deathAt == 0L ? 0.0D : clamp((now - deathAt) / 3800.0D);
        if (death >= 1.0D) {
            reset();
            return;
        }
        double emerge = smooth(clamp((now - seenAt) / 4500.0D));
        if (emerge <= 0.004D) return;
        final long frameNow = now;
        final float stand = (float) emerge;
        final float fade = (float) death;
        EndRiftRenderSubmission.submit(context, cameraPosition, LAYER, (matrices, buffer) -> {
            PoseStack.Pose pose = matrices.last();
            for (int index = 0; index < TENTACLE_COUNT; index++) {
                float rise = (float) emergenceAt(frameNow - seenAt, index);
                if (rise > .004F) drawTentacle(pose, buffer, index, frameNow, rise, fade);
            }
        });
        // Broken rim masonry thrown up by the emergence, each collapse heave
        // and the final retreat; this is the visible block-destruction beat.
        EndRiftRenderSubmission.submit(context, cameraPosition, LastSealWorldMesh.layer(),
                (matrices, buffer) -> drawRimDebris(matrices.last(), buffer, frameNow, stand, fade));
    }

    private static void drawRimDebris(PoseStack.Pose pose, VertexConsumer buffer,
                                      long now, float emergence, float death) {
        int chipsPerRoot = 5 + collapse;
        for (int index = 0; index < TENTACLE_COUNT; index++) {
            double baseAngle = index * TAU / TENTACLE_COUNT + 0.19D;
            double rim = arenaRadius * 1.025D;
            for (int chip = 0; chip < chipsPerRoot; chip++) {
                double t;
                double start = seenAt + chip * 165L + (index % 3) * 520L;
                double age = now - start;
                if (emergence < 0.995D && age >= 0.0D && age < 1150.0D) {
                    t = age / 1150.0D;
                } else if (collapseChangedAt > 0L && death <= 0.0D) {
                    double collapseAge = now - collapseChangedAt - chip * 60L - index * 26L;
                    if (collapseAge < 0.0D || collapseAge > 1550.0D) continue;
                    t = collapseAge / 1550.0D;
                } else if (death > 0.0D && death < 0.92D) {
                    t = death;
                } else {
                    continue;
                }
                double side = chip % 2 == 0 ? 1.0D : -1.0D;
                double angle = baseAngle + (chip - 2.5D) * 0.058D + side * t * (0.42D + 0.08D * collapse);
                double radial = rim + side * t * (1.9D + chip * 0.28D + collapse * 0.45D);
                double lift = Math.min(arenaHeadroom - 1.5D,
                        (1.45D + chip * 0.34D + collapse * 0.55D) * Math.sin(Math.PI * t));
                double x = centerX + Math.cos(angle) * radial;
                double z = centerZ + Math.sin(angle) * radial;
                double y = centerY + 0.18D + lift - (0.78D + chip * 0.09D) * t * t;
                double size = (0.30D + 0.12D * (chip % 3) + 0.04D * collapse) * (1.0D - 0.44D * t);
                drawRubbleCube(buffer, pose, x, y, z, size, angle + t * (side > 0 ? 2.35D : -2.35D),
                        t * (chip + 1.2D), chip % 4);
            }
        }
    }

    private static void drawRubbleCube(VertexConsumer buffer, PoseStack.Pose pose,
                                       double cx, double cy, double cz, double half,
                                       double yaw, double tilt, int material) {
        double c = Math.cos(yaw), s = Math.sin(yaw);
        double ct = Math.cos(tilt * 0.35D), st = Math.sin(tilt * 0.35D);
        float u0 = (material % 4) * 0.25F + 0.012F;
        float v0 = (material / 4) * 0.5F + 0.018F;
        float u1 = u0 + 0.226F, v1 = v0 + 0.464F;
        double[][] local = {
                {-half, -half, -half}, {half, -half, -half}, {half, half, -half}, {-half, half, -half},
                {-half, -half, half}, {half, -half, half}, {half, half, half}, {-half, half, half}};
        float[][] world = new float[8][3];
        for (int i = 0; i < 8; i++) {
            double x = local[i][0], y = local[i][1], z = local[i][2];
            double y2 = y * ct - z * st;
            double z2 = y * st + z * ct;
            world[i][0] = (float) (cx + x * c - z2 * s);
            world[i][1] = (float) (cy + y2);
            world[i][2] = (float) (cz + x * s + z2 * c);
        }
        int[][] faces = {
                {0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4}, {1, 2, 6, 5},
                {2, 3, 7, 6}, {3, 0, 4, 7}};
        float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
        for (int[] face : faces) {
            for (int k = 0; k < 4; k++) {
                int vertex = face[k];
                buffer.addVertex(pose, world[vertex][0], world[vertex][1], world[vertex][2])
                        .setColor(196, 184, 208, 255)
                        .setUv(uv[k][0], uv[k][1])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(FULL_BRIGHT)
                        .setNormal(pose, 0.0F, 1.0F, 0.0F);
            }
        }
    }

    private static void drawTentacle(PoseStack.Pose pose, VertexConsumer buffer, int index,
                                     long now, float emergence, float death) {
        boolean quiet = SpellVisualRenderer.reducedMotion();
        double time = quiet ? 0.0D : now * 0.001D;
        double seed = index * 1.731D + 0.37D;
        // One continuous inner spiral. Alternating handedness used to
        // leave every other sector bare while two tips crossed in the next.
        double direction = 1.0D;
        double baseAngle = index * TAU / TENTACLE_COUNT + 0.19D;
        double height = resolveTentacleHeight(index, collapse, arenaRadius, arenaHeadroom);
        double scaleFactor = Math.clamp(arenaRadius / 27.0D, 0.85D, 1.38D);
        double rim = arenaRadius * (1.025D + 0.018D * Math.sin(index * 2.17D));
        double collapseJolt = quiet || collapseChangedAt == 0L ? 0.0D
                : Math.exp(-(now - collapseChangedAt) / 1150.0D)
                * Math.sin((now - collapseChangedAt) * 0.044D);
        double periodSeconds = collapse == 2 ? 2.75D : collapse == 1 ? 3.55D : 4.65D;
        double cycle = quiet ? 0.0D : ((time / periodSeconds) + index * 0.1667D) % 1.0D;
        double slam = cycle < 0.30D ? Math.sin((cycle / 0.30D) * Math.PI) : 0.0D;
        slam *= slam * (0.52D + 0.42D * collapse);
        double spasm = death > 0.0D && !quiet
                ? Math.sin(death * Math.PI * 14.0D + seed) * Math.sin(Math.PI * death) : 0.0D;

        List<Vec3> spine = new ArrayList<>(SPINE_POINTS);
        List<Double> radii = new ArrayList<>(SPINE_POINTS);
        double growth = emergence * (1.0D - 0.86D * death);
        double ceilingCap = centerY + arenaHeadroom - 0.8D;
        for (int k = 0; k < SPINE_POINTS; k++) {
            double t = k / (double) (SPINE_POINTS - 1);
            double s = t * growth;
            double helix = direction * (s * (1.32D + 0.18D * collapse)
                    + 0.12D * s * Math.sin(time * (0.34D + 0.08D * collapse) + seed + s * 3.2D));
            double theta = baseAngle + helix
                    + 0.042D * collapseJolt * s * Math.sin(s * 11.0D + seed);
            double inwardLunge = (0.17D + 0.04D * collapse + 0.06D * death) * s * s
                    + 0.11D * slam * Math.pow(s, 2.1D);
            double coil = .085D * Math.sin(Math.PI * s) * Math.sin(2.0D * Math.PI * s + index * Math.PI);
            double radial = rim * (1.0D - Math.min(0.42D, inwardLunge) - coil)
                    + 0.32D * scaleFactor * Math.sin(time * 0.46D + seed + s * 7.0D) * s;
            double lift = height * (0.12D * s + 0.88D * Math.pow(s, 0.82D));
            lift += 2.8D * slam * Math.sin(Math.PI * s) * (0.35D + 0.65D * s);
            lift -= (5.2D + 2.4D * slam) * smooth(clamp((s - 0.74D) / 0.26D));
            lift += 1.1D * spasm * s;
            lift += 0.68D * collapseJolt * s * Math.sin(s * 9.0D + seed);
            double y = centerY - 1.8D * death - 2.6D * (1.0D - emergence) + lift;
            if (death > 0.0D) {
                radial *= 1.0D + 0.12D * death * s;
                y -= 7.0D * death * s * s;
            }
            y = Math.min(ceilingCap, y);
            spine.add(new Vec3(centerX + Math.cos(theta) * radial, y,
                    centerZ + Math.sin(theta) * radial));
            double taper = Math.pow(Math.max(0.0D, 1.0D - t), 0.74D);
            double knuckle = 0.85D + 0.15D * Math.cos(t * Math.PI * 7.0D + seed + time * (1.1D + 0.35D * collapse));
            double baseRadius = (2.85D + 0.22D * collapse) * scaleFactor;
            double thickness = (baseRadius * taper + 0.17D) * knuckle
                    * (1.0D - 0.48D * death) * (0.35D + 0.65D * emergence);
            radii.add(Math.max(0.06D, thickness));
        }

        Vec3 previousTangent = null;
        Vec3 normal = null;
        Vec3[] previousRing = new Vec3[SIDES];
        Vec3[] previousNormals = new Vec3[SIDES];
        Vec3[] ring = new Vec3[SIDES];
        Vec3[] normals = new Vec3[SIDES];
        int alpha = Math.round(255.0F * (1.0F - (float) clamp((death - 0.72D) / 0.28D)));
        double surge = clamp(0.55D * slam + 0.45D * Math.abs(collapseJolt) + 0.16D * collapse);
        for (int k = 0; k < spine.size(); k++) {
            Vec3 at = spine.get(k);
            Vec3 before = spine.get(Math.max(0, k - 1));
            Vec3 after = spine.get(Math.min(spine.size() - 1, k + 1));
            Vec3 tangent = after.subtract(before);
            if (tangent.lengthSqr() < 1.0E-7D) tangent = new Vec3(0.0D, 1.0D, 0.0D);
            tangent = tangent.normalize();
            if (normal == null) normal = initialNormal(tangent);
            else normal = transport(normal, previousTangent == null ? tangent : previousTangent, tangent);
            previousTangent = tangent;
            Vec3 binormal = tangent.cross(normal).normalize();
            double radius = radii.get(k);
            for (int j = 0; j < SIDES; j++) {
                double[] section = SECTION[j];
                Vec3 radial = normal.scale(section[0]).add(binormal.scale(section[1]));
                normals[j] = radial;
                ring[j] = at.add(radial.scale(radius));
            }
            if (k > 0) {
                double t0 = (k - 1) / (double) (SPINE_POINTS - 1);
                double t1 = k / (double) (SPINE_POINTS - 1);
                // Four full repeats, with each seam exactly on a ring boundary.
                double v0 = UV_V_MIN + UV_V_SPAN * fract(t0 * 4D);
                double v1 = v0 + UV_V_SPAN * (t1 - t0) * 4D;
                int color = shade(alpha, t1, index, time, surge);
                for (int j = 0; j < SIDES; j++) {
                    int next = (j + 1) % SIDES;
                    float u0 = j / (float) SIDES;
                    float u1 = (j + 1) / (float) SIDES;
                    vertex(buffer, pose, previousRing[j], previousNormals[j], u0, v0, color);
                    vertex(buffer, pose, previousRing[next], previousNormals[next], u1, v0, color);
                    vertex(buffer, pose, ring[next], normals[next], u1, v1, color);
                    vertex(buffer, pose, ring[j], normals[j], u0, v1, color);
                    // entityTranslucent has no face culling. One winding avoids
                    // blending the same surface twice and halves vertex traffic.
                }
            }
            Vec3[] swapRing = previousRing;
            previousRing = ring;
            ring = swapRing;
            Vec3[] swapNormals = previousNormals;
            previousNormals = normals;
            normals = swapNormals;
        }
    }

    private static int shade(int alpha, double t, int index, double time, double surge) {
        double wave = 0.5D + 0.5D * Math.sin(t * 14.0D - time * (2.2D + collapse * 0.9D) + index * 1.9D);
        double pulse = 0.74D + 0.22D * wave + 0.18D * surge * t;
        int r = (int) Math.clamp(196.0D * pulse + 48.0D * surge * wave, 90.0D, 255.0D);
        int g = (int) Math.clamp(120.0D * pulse - 22.0D * surge + 28.0D * surge * t * t, 42.0D, 182.0D);
        int b = (int) Math.clamp(232.0D * pulse + 20.0D * wave, 112.0D, 255.0D);
        return (alpha << 24) | (r << 16) | (g << 8) | b;
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 point, Vec3 normal,
                               double u, double v, int color) {
        buffer.addVertex(pose, (float) point.x, (float) point.y, (float) point.z)
                .setColor(color)
                .setUv((float) u, (float) v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static Vec3 initialNormal(Vec3 tangent) {
        Vec3 normal = tangent.cross(new Vec3(0.0D, 1.0D, 0.0D));
        return (normal.lengthSqr() > 1.0E-7D ? normal : tangent.cross(new Vec3(1.0D, 0.0D, 0.0D))).normalize();
    }

    private static Vec3 transport(Vec3 normal, Vec3 from, Vec3 to) {
        Vec3 axis = from.cross(to);
        double step = 1.0D + from.dot(to);
        if (step > 1.0E-6D) {
            Vec3 first = axis.cross(normal);
            normal = normal.add(first).add(axis.cross(first).scale(1.0D / step));
        }
        Vec3 projected = normal.subtract(to.scale(normal.dot(to)));
        return projected.lengthSqr() > 1.0E-8D ? projected.normalize() : initialNormal(to);
    }

    private static double[][] section(int sides) {
        double[][] result = new double[sides][2];
        for (int i = 0; i < sides; i++) {
            double angle = TAU * i / sides;
            result[i][0] = Math.cos(angle);
            result[i][1] = Math.sin(angle);
        }
        return result;
    }

    private static double smooth(double value) {
        double t = clamp(value);
        return t * t * (3.0D - 2.0D * t);
    }

    private static double clamp(double value) {
        return Double.isFinite(value) ? Math.max(0.0D, Math.min(1.0D, value)) : 0.0D;
    }

    private static double fract(double value) {
        double f = value - Math.floor(value);
        return f < 0.0D ? f + 1.0D : f;
    }
}
