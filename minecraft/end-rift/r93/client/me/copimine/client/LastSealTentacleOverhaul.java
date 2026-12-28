package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * R88 Phase-IV Armored Abyssal Tentacle Overhaul:
 * Replaces the thin purple segmented noodle/sausage tentacles in LastSealLimbRender.draw and LastSealLimbMesh.emit
 * with sculpted colossal obsidian-armored abyssal limbs:
 * - Thick muscular flared root tapering smoothly to a razor-sharp spear blade tip
 * - 8-sided sculpted cross-section with dark obsidian dorsal armor & violet-crimson sinew flanks
 * - Sweeping curved dorsal obsidian-iron ridge spines along every segment
 * - Twin blazing amethyst-gold & electric-cyan void veins pulsing continuously from root to tip
 */
public final class LastSealTentacleOverhaul {
    private static final double TAU = Math.PI * 2.0;
    private static final int FULL_LIGHT = 0x00F000F0;
    private static final Identifier SCENE_ATLAS = Identifier.fromNamespaceAndPath("copimine", "textures/effect/white.png");

    private LastSealTentacleOverhaul() {}

    private static int rgba(int rgb, double alpha) {
        int a = Math.clamp((int) Math.round(Math.clamp(alpha, 0.0, 1.0) * 255.0), 0, 255);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    private static Vec3 safeNormal(Vec3 a, Vec3 b, Vec3 c) {
        Vec3 n = b.subtract(a).cross(c.subtract(a));
        double len = n.length();
        return len > 1e-6 ? n.scale(1.0 / len) : new Vec3(0, 1, 0);
    }

    private static void emitQuad(
        PoseStack.Pose pose, VertexConsumer vc,
        Vec3 a, Vec3 b, Vec3 c, Vec3 d,
        float u0, float v0, float u1, float v1,
        int color, int light
    ) {
        Vec3 n = safeNormal(a, b, c);
        float nx = (float) n.x, ny = (float) n.y, nz = (float) n.z;
        vc.addVertex(pose, (float) a.x, (float) a.y, (float) a.z)
            .setColor(color).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, (float) b.x, (float) b.y, (float) b.z)
            .setColor(color).setUv(u1, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, (float) c.x, (float) c.y, (float) c.z)
            .setColor(color).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, (float) d.x, (float) d.y, (float) d.z)
            .setColor(color).setUv(u0, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    /**
     * Drop-in replacement hooked at the start of LastSealLimbRender.draw(...).
     * Renders both the solid armored obsidian tentacle body + spines (entityCutout)
     * and the glowing luminous void veins + razor tip aura (entityTranslucentEmissive).
     */
    public static void drawRig(
        ArtistTentacleRig.Rig rig,
        boolean detailed,
        Vec3 offset,
        int light,
        PoseStack poseStack,
        SubmitNodeCollector collector
    ) {
        if (rig == null || rig.bones() == null || rig.bones().size() < 2) return;
        List<ArtistTentacleRig.Bone> bones = rig.bones();
        Vec3 off = offset == null ? Vec3.ZERO : offset;
        boolean giant = rig.giant();
        int segCount = bones.size();
        int sides = detailed ? 8 : 6;

        // Pass 1: Solid dark obsidian-plated body & curved dorsal armor spines
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(SCENE_ATLAS), (pose, vc) -> {
            Vec3[][] rings = new Vec3[segCount][sides];
            double[] radii = new double[segCount];

            for (int i = 0; i < segCount; i++) {
                ArtistTentacleRig.Bone b = bones.get(i);
                double u = (double) i / (segCount - 1);
                // Muscular flared base (1.78x giant / 1.54x standard) -> sculpted armored torso -> razor spear tip
                double baseScale = giant ? 1.78 : 1.54;
                double taper = Math.pow(1.0 - u, 0.76);
                double rootFlare = u < 0.22 ? 1.0 + 0.48 * (1.0 - u / 0.22) : 1.0;
                double r = Math.max(0.04, b.radius() * baseScale * Math.max(0.09, taper) * rootFlare);
                radii[i] = r;

                Vec3 center = b.p().add(off);
                Vec3 n = b.n().lengthSqr() > 1e-6 ? b.n().normalize() : new Vec3(0, 1, 0);
                Vec3 s = b.side().lengthSqr() > 1e-6 ? b.side().normalize() : new Vec3(1, 0, 0);

                for (int k = 0; k < sides; k++) {
                    double ang = TAU * k / sides;
                    // Sculpted armored cross-section: pronounced dorsal keel (k==0) + flared side plating
                    double dorsalKeel = (k == 0) ? 1.38 : (k == 1 || k == sides - 1 ? 1.12 : 0.94);
                    double rad = r * dorsalKeel;
                    rings[i][k] = center.add(n.scale(Math.cos(ang) * rad)).add(s.scale(Math.sin(ang) * rad));
                }
            }

            // Emit sculpted obsidian hull quads
            for (int i = 0; i < segCount - 1; i++) {
                double u = (double) i / (segCount - 1);
                for (int k = 0; k < sides; k++) {
                    int nk = (k + 1) % sides;
                    // Dark obsidian dorsal armor (top), deep abyssal plum-crimson ventral muscle (bottom)
                    boolean dorsal = (k == 0 || k == sides - 1 || k == 1 || k == sides - 2);
                    int rgb = dorsal
                        ? (u > 0.72 ? 0x2a1044 : 0x160a24)
                        : (u > 0.65 ? 0x5c1854 : 0x3b123e);
                    int col = rgba(rgb, 1.0);
                    emitQuad(pose, vc,
                        rings[i][k], rings[i][nk], rings[i + 1][nk], rings[i + 1][k],
                        0.02f, 0.02f, 0.08f, 0.08f, col, light);
                }

                // Sweeping curved dorsal obsidian-iron armor spine on every segment (except very tip)
                if (i >= 1 && i < segCount - 2) {
                    ArtistTentacleRig.Bone b0 = bones.get(i);
                    ArtistTentacleRig.Bone b1 = bones.get(i + 1);
                    Vec3 tangent = b1.p().subtract(b0.p());
                    if (tangent.lengthSqr() > 1e-6) tangent = tangent.normalize();
                    Vec3 n = b0.n().lengthSqr() > 1e-6 ? b0.n().normalize() : new Vec3(0, 1, 0);
                    Vec3 s = b0.side().lengthSqr() > 1e-6 ? b0.side().normalize() : new Vec3(1, 0, 0);
                    double spineLen = radii[i] * (1.25 + 0.55 * Math.sin(u * Math.PI));
                    double spineW = radii[i] * 0.24;
                    Vec3 root = b0.p().add(off).add(n.scale(radii[i] * 1.15));
                    Vec3 rootNext = b1.p().add(off).add(n.scale(radii[i + 1] * 1.10));
                    Vec3 tip = root.lerp(rootNext, 0.35).add(n.scale(spineLen)).subtract(tangent.scale(spineLen * 0.62));

                    int plateCol = rgba(0x230d38, 1.0);
                    int edgeCol = rgba(0x471764, 1.0);
                    emitQuad(pose, vc, root.add(s.scale(spineW)), rootNext.add(s.scale(spineW * 0.6)), tip, tip,
                        0.02f, 0.02f, 0.08f, 0.08f, plateCol, light);
                    emitQuad(pose, vc, rootNext.subtract(s.scale(spineW * 0.6)), root.subtract(s.scale(spineW)), tip, tip,
                        0.02f, 0.02f, 0.08f, 0.08f, edgeCol, light);

                    // Sculpted lateral armor chevron fins on every 2nd segment (crisp silhouette against void sky!)
                    if ((i & 1) == 0) {
                        for (int sideSign : new int[]{-1, 1}) {
                            Vec3 flank = b0.p().add(off).add(s.scale(sideSign * radii[i] * 0.96)).add(n.scale(radii[i] * 0.18));
                            Vec3 flankNext = b1.p().add(off).add(s.scale(sideSign * radii[i + 1] * 0.92)).add(n.scale(radii[i + 1] * 0.18));
                            Vec3 finTip = flank.lerp(flankNext, 0.3).add(s.scale(sideSign * radii[i] * 0.95)).subtract(tangent.scale(radii[i] * 0.55));
                            emitQuad(pose, vc, flank, flankNext, finTip, finTip,
                                0.02f, 0.02f, 0.08f, 0.08f, rgba(0x30144c, 1.0), light);
                        }
                    }
                }
            }

            // Giant root shackle collar ring encircling the base where each colossal limb bursts out!
            if (giant && segCount >= 3) {
                ArtistTentacleRig.Bone b0 = bones.get(0);
                Vec3 c0 = b0.p().add(off);
                Vec3 n0 = b0.n().lengthSqr() > 1e-6 ? b0.n().normalize() : new Vec3(0, 1, 0);
                Vec3 s0 = b0.side().lengthSqr() > 1e-6 ? b0.side().normalize() : new Vec3(1, 0, 0);
                Vec3 t0 = bones.get(1).p().subtract(b0.p());
                t0 = t0.lengthSqr() > 1e-6 ? t0.normalize() : new Vec3(0, 1, 0);
                double cr = radii[0] * 1.42;
                double ch = Math.max(0.28, radii[0] * 0.34);
                int collarCol = rgba(0x281040, 1.0);
                for (int k = 0; k < sides; k++) {
                    double a0 = TAU * k / sides, a1 = TAU * (k + 1) / sides;
                    Vec3 r0 = n0.scale(Math.cos(a0) * cr).add(s0.scale(Math.sin(a0) * cr));
                    Vec3 r1 = n0.scale(Math.cos(a1) * cr).add(s0.scale(Math.sin(a1) * cr));
                    emitQuad(pose, vc, c0.add(r0), c0.add(r1), c0.add(r1).add(t0.scale(ch)), c0.add(r0).add(t0.scale(ch)),
                        0.02f, 0.02f, 0.08f, 0.08f, collarCol, light);
                }
            }

            // Razor-sharp obsidian spear-blade tip + twin flared talon barbs extending past the final bone
            ArtistTentacleRig.Bone last = bones.get(segCount - 1);
            ArtistTentacleRig.Bone prev = bones.get(segCount - 2);
            Vec3 dir = last.p().subtract(prev.p());
            if (dir.lengthSqr() > 1e-6) {
                dir = dir.normalize();
                double bladeLen = Math.max(0.68, radii[Math.max(0, segCount - 2)] * 3.2);
                Vec3 apex = last.p().add(off).add(dir.scale(bladeLen));
                int tipCol = rgba(0x3a125a, 1.0);
                for (int k = 0; k < sides; k++) {
                    int nk = (k + 1) % sides;
                    emitQuad(pose, vc, rings[segCount - 1][k], rings[segCount - 1][nk], apex, apex,
                        0.02f, 0.02f, 0.08f, 0.08f, tipCol, FULL_LIGHT);
                }
                Vec3 ls = last.side().lengthSqr() > 1e-6 ? last.side().normalize() : new Vec3(1, 0, 0);
                double br = Math.max(0.24, radii[Math.max(0, segCount - 2)] * 1.45);
                for (int sideSign : new int[]{-1, 1}) {
                    Vec3 barbBase = last.p().add(off);
                    Vec3 barbTip = barbBase.add(ls.scale(sideSign * br)).subtract(dir.scale(bladeLen * 0.35));
                    emitQuad(pose, vc, barbBase, apex.lerp(barbBase, 0.45), barbTip, barbTip,
                        0.02f, 0.02f, 0.08f, 0.08f, rgba(0x4d1878, 1.0), FULL_LIGHT);
                }
            }
        });

        // Pass 2: Twin blazing luminous void veins + glowing tip edge (emissive fullbright!)
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(SCENE_ATLAS), (pose, vc) -> {
            for (int i = 0; i < segCount - 1; i++) {
                ArtistTentacleRig.Bone b0 = bones.get(i);
                ArtistTentacleRig.Bone b1 = bones.get(i + 1);
                double u0 = (double) i / (segCount - 1);
                double u1 = (double) (i + 1) / (segCount - 1);
                double baseScale = giant ? 1.78 : 1.54;
                double r0 = Math.max(0.04, b0.radius() * baseScale * Math.max(0.09, Math.pow(1.0 - u0, 0.76)));
                double r1 = Math.max(0.04, b1.radius() * baseScale * Math.max(0.09, Math.pow(1.0 - u1, 0.76)));

                Vec3 c0 = b0.p().add(off), c1 = b1.p().add(off);
                Vec3 n0 = b0.n().lengthSqr() > 1e-6 ? b0.n().normalize() : new Vec3(0, 1, 0);
                Vec3 s0 = b0.side().lengthSqr() > 1e-6 ? b0.side().normalize() : new Vec3(1, 0, 0);
                Vec3 n1 = b1.n().lengthSqr() > 1e-6 ? b1.n().normalize() : new Vec3(0, 1, 0);
                Vec3 s1 = b1.side().lengthSqr() > 1e-6 ? b1.side().normalize() : new Vec3(1, 0, 0);

                // Twin helical plasma nerves (amethyst-gold + electric cyan accent on giant limbs!)
                int veinRgb = u0 > 0.58 ? 0xffd67c : (giant && (i % 3 == 0) ? 0x6eeeff : 0xe462ff);
                int veinCol = rgba(veinRgb, 0.92);
                for (int sign : new int[]{-1, 1}) {
                    double tw0 = u0 * 3.8 * sign;
                    double tw1 = u1 * 3.8 * sign;
                    double vw0 = r0 * 0.18, vw1 = r1 * 0.18;
                    Vec3 p0 = c0.add(s0.scale(Math.cos(tw0) * sign * r0 * 1.12)).add(n0.scale((0.28 + 0.55 * Math.sin(tw0)) * r0));
                    Vec3 p1 = c1.add(s1.scale(Math.cos(tw1) * sign * r1 * 1.12)).add(n1.scale((0.28 + 0.55 * Math.sin(tw1)) * r1));
                    emitQuad(pose, vc,
                        p0.subtract(n0.scale(vw0)), p0.add(n0.scale(vw0)),
                        p1.add(n1.scale(vw1)), p1.subtract(n1.scale(vw1)),
                        0.02f, 0.02f, 0.08f, 0.08f, veinCol, FULL_LIGHT);
                }
            }
        });
    }

    /**
     * Enhanced LastSealLimbMesh.emit replacement for any fallback callers using LastSealLimbMesh directly.
     */
    public static void emitLimb(LastSealLimbMesh.Input input, LastSealLimbMesh.Sink sink) {
        if (input == null || sink == null) return;
        LastSealLimbMesh.Ring[] rings = LastSealLimbMesh.rings(input);
        if (rings == null || rings.length < 2) return;
        int sides = 8;
        int n = rings.length;
        Vec3[][] pts = new Vec3[n][sides];

        for (int i = 0; i < n; i++) {
            LastSealLimbMesh.Ring ring = rings[i];
            double u = ring.u();
            double scale = 1.48 * (u < 0.20 ? (1.0 + 0.35 * (1.0 - u / 0.20)) : 1.0);
            for (int k = 0; k < sides; k++) {
                double ang = TAU * k / sides;
                double keel = (k == 0) ? 1.35 : 1.0;
                double rad = ring.radius() * scale * keel;
                pts[i][k] = ring.center()
                    .add(ring.normal().scale(Math.cos(ang) * rad))
                    .add(ring.side().scale(Math.sin(ang) * rad));
            }
        }
        for (int i = 0; i < n - 1; i++) {
            double u0 = rings[i].u(), u1 = rings[i + 1].u();
            for (int k = 0; k < sides; k++) {
                int nk = (k + 1) % sides;
                int rgb = (k == 0 || k == sides - 1) ? 0x1a0b2c : (k == 2 || k == sides - 2 ? 0xd966ff : 0x3b124a);
                sink.quad(pts[i][k], pts[i][nk], pts[i + 1][nk], pts[i + 1][k],
                    k / (double) sides, u0, (k + 1) / (double) sides, u1, rgba(rgb, 1.0));
            }
        }
    }
}
