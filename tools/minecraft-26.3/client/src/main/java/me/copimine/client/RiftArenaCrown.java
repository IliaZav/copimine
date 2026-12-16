package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import me.copimine.endevent.domain.SpellCastPacket;
import net.minecraft.world.phys.Vec3;

/** Continuous geometry in the existing spell batch. Cosmetic only, never touches world blocks. */
final class RiftArenaCrown {
    private static final double[][] SECTION = {{1,0},{.5,.866},{-.5,.866},{-1,0},{-.5,-.866},{.5,-.866}};
    private static final net.minecraft.client.renderer.rendertype.RenderType LAYER =
            net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("copimineclient","textures/gui/rift_veins.png"));

    static net.minecraft.client.renderer.rendertype.RenderType layer() {
        return LAYER;
    }

    static boolean etched(String id) {
        return id.startsWith("trial_") || id.startsWith("ram_");
    }

    static double resolveRimRadius(SpellCastPacket cast, double signedArenaRadius) {
        if (Double.isFinite(signedArenaRadius) && signedArenaRadius >= 18.0D) {
            return Math.clamp(signedArenaRadius * 0.94D, 18.0D, 60.0D);
        }
        double outer = 0.0D;
        if (cast != null) {
            for (SpellCastPacket.Lane lane : cast.lanes()) {
                outer = Math.max(outer, Math.hypot(lane.x() - cast.x(), lane.z() - cast.z()));
            }
        }
        return outer <= 0.0D ? 27.0D : Math.clamp(outer / 0.43D, 18.0D, 60.0D);
    }

    static double resolveZenithHeight(boolean seal, double signedHeadroom) {
        double safeHeadroom = Double.isFinite(signedHeadroom) && signedHeadroom > 0.0D ? signedHeadroom : 36.0D;
        return seal
                ? Math.clamp(safeHeadroom * 0.68D, 11.0D, 28.0D)
                : Math.clamp(safeHeadroom * 0.45D, 6.0D, 9.5D);
    }

    static int draw(PoseStack.Pose pose, VertexConsumer out, SpellCastPacket cast, long now, long age) {
        return draw(pose, out, cast, now, age, 0.0D, 36.0D);
    }

    static int draw(PoseStack.Pose pose, VertexConsumer out, SpellCastPacket cast, long now, long age,
                    double signedArenaRadius, double signedHeadroom) {
        boolean seal = cast.spellId().equals("seal_dais");
        boolean quiet = SpellVisualRenderer.reducedMotion();
        int collapse = cast.stage() == 255 ? 0
                : (cast.stage() & 64) != 0 ? 2 : (cast.stage() & 32) != 0 ? 1 : 0;
        double flow = quiet ? 0.0D : now * (0.00024D + collapse * 0.00008D);
        double reveal = cast.stage() == 255 ? Math.max(0.0D, 1.0D - age / 2000.0D) :
                quiet || !seal || (cast.stage() & 16) != 0 ? 1.0D : Math.clamp(age / 3200.0D, 0.0D, 1.0D);
        if (reveal <= 0.0D) return 0;

        double rimRadius = seal ? resolveRimRadius(cast, signedArenaRadius) : 27.0D;
        double safeHeadroom = Double.isFinite(signedHeadroom) && signedHeadroom > 0.0D ? signedHeadroom : 36.0D;
        double zenithHeight = resolveZenithHeight(seal, safeHeadroom);
        double scaleRatio = Math.clamp(rimRadius / 27.0D, 0.80D, 1.85D);

        var center = new Vec3(cast.x(), cast.y(), cast.z());
        var zenith = center.add(0.0D, zenithHeight, 0.0D);
        int edge = !seal ? 0xffffe996 : collapse == 2 ? 0xffffd2eb : collapse == 1 ? 0xfff7c2ff : 0xffe6c6ff;
        int heart = !seal ? 0xe7fc450b : collapse == 2 ? 0xe6e02678 : collapse == 1 ? 0xd69f2ef5 : 0xc37935ef;

        double sweep = 1.23D + collapse * 0.78D;
        double maxArchPeak = Math.max(8.5D, safeHeadroom - 2.0D);
        double baseArchPeak = Math.min(maxArchPeak, (16.0D + 3.8D * collapse) * Math.min(1.32D, 0.76D + 0.24D * scaleRatio));
        double rootWidth = (collapse == 0 ? 2.12D : collapse == 1 ? 2.42D : 2.68D) * Math.min(1.35D, 0.82D + 0.18D * scaleRatio);
        double outerOrbitRadius = seal ? Math.clamp(rimRadius * 0.52D, 11.0D, 28.0D) : 14.0D;
        double innerOrbitRadius = seal ? Math.clamp(rimRadius * 0.30D, 6.5D, 17.0D) : 8.0D;

        int count = 0;
        for (int i = 0; i < 8; i++) {
            double axis = i * Math.PI / 4.0D;
            for (int orbit = 0; orbit < 2; orbit++) {
                Vec3[] arc = new Vec3[6];
                var widths = new ArrayList<Float>(6);
                int[] colors = new int[6];
                double orbitBase = orbit == 0 ? outerOrbitRadius : innerOrbitRadius;
                for (int k = 0; k < 6; k++) {
                    double a = axis + k * 0.155D + (orbit == 0 ? flow : -flow * 1.18D);
                    double r = orbitBase * (0.55D + 0.45D * reveal) * (1.0D + 0.045D * collapse * Math.sin(flow * 4.0D + i));
                    double waveY = Math.sin(3.0D * a + flow) * (1.6D + 0.35D * collapse) - orbit * Math.min(3.2D, zenithHeight * 0.14D);
                    arc[k] = zenith.add(Math.cos(a) * r, waveY, Math.sin(a) * r);
                    widths.add((float) ((k == 0 || k == 5 ? 0.10D : 0.48D + 0.09D * collapse) * reveal));
                    colors[k] = k == 1 || k == 4 ? edge : heart;
                }
                count += SpellVisualRenderer.tube(out, pose, arc, widths, colors, SECTION);
            }
            if (!seal) continue;
            double rise = Math.clamp(reveal * 1.65D - (i * 5 % 8) * 0.09D, 0.0D, 1.0D);
            if (rise < 0.01D) continue;
            rise = rise * rise * (3.0D - 2.0D * rise);
            // The fissure races out to the dynamic rim root, pulsing hotter as the seal collapses.
            Vec3[] fissure = new Vec3[7];
            var cuts = new ArrayList<Float>(7);
            int[] glow = new int[7];
            double fissureSpan = rimRadius * 0.62D;
            for (int k = 0; k < 7; k++) {
                double r = rimRadius - (6 - k) * (fissureSpan / 6.0D) * rise;
                double a = axis + (k % 2 == 0 ? 0.0D : 0.065D + 0.015D * collapse) * rise;
                fissure[k] = center.add(r * Math.cos(a), 0.08D, r * Math.sin(a));
                cuts.add((float) ((0.05D + 0.024D * k + 0.012D * collapse) * rise));
                glow[k] = k == 6 ? edge
                        : collapse >= 2 && k % 2 == 1 ? 0xffff62a8
                        : rise < 0.92D ? 0xfff0aaff : 0xb88446dc;
            }
            count += SpellVisualRenderer.tube(out, pose, fissure, cuts, glow, SECTION);
            // Embedded roots arch up the outer wall without exceeding the signed ceiling headroom.
            Vec3[] limb = new Vec3[19];
            var widths = new ArrayList<Float>(19);
            int[] colors = new int[19];
            double sectorPeak = Math.min(maxArchPeak, baseArchPeak + (i % 2) * 2.4D);
            for (int k = 0; k < 19; k++) {
                double u = k / 18.0D;
                double reach = u * rise;
                double pulse = Math.sin(flow * 3.4D - u * 5.2D + axis);
                double a = axis + sweep * reach * reach + (0.037D + 0.014D * collapse) * reach * pulse;
                double r = rimRadius + (2.6D * scaleRatio) * Math.sin(reach * 3.4D)
                        - (collapse == 0 ? 3.4D : 1.35D) * scaleRatio * reach * reach
                        + reach * pulse * (1.0D + 0.35D * collapse);
                double y = -1.0D + sectorPeak * Math.sin(reach * 2.18D)
                        + reach * (1.35D * pulse + 2.2D * Math.sin(reach * 9.0D));
                y = Math.min(maxArchPeak, y);
                limb[k] = center.add(r * Math.cos(a), y, r * Math.sin(a));
                widths.add((float) (rise * (rootWidth * Math.pow(1.0D - u, 0.80D) + 0.05D)));
                colors[k] = k == 18 ? edge
                        : collapse >= 2 && k % 4 == 2 ? 0xffff5ca8
                        : collapse > 0 && k % 6 == 3 ? 0xffffb0e8
                        : k % 4 == 2 ? 0xff9d4ee0 : k % 2 == 1 ? 0xff341951 : 0xff552373;
            }
            count += SpellVisualRenderer.tube(out, pose, limb, widths, colors, SECTION);
        }
        // Exact budget preserved: 8 * (2 * 7 + 20 + 8) * 24 = 8064 vertices at full reveal.
        return count;
    }

    static void mantle(PoseStack.Pose pose, VertexConsumer out, Vec3 root, double clock, double strike) {
        // Eight independently phased crown tendrils grow from the dorsal
        // socket. They breathe while idle, then flare wide and whip forward with
        // the authored chest/ground/final-strike clips without detaching.
        double surge = Math.clamp(strike, 0.0D, 1.25D);
        for (int i = 0; i < 8; i++) {
            int side = i % 2 == 0 ? 1 : -1;
            double fan = i / 2;
            double phase = clock * (0.86D + fan * 0.12D + surge * 0.45D) + fan * 1.83D + i * 0.37D;
            Vec3[] limb = new Vec3[11];
            int[] colors = new int[11];
            var widths = new ArrayList<Float>(11);
            for (int k = 0; k < 11; k++) {
                double t = k / 10.0D;
                double curl = Math.sin(phase + t * 4.35D);
                double lash = surge * Math.pow(t, 1.28D) * (1.08D + 0.26D * Math.sin(phase * 2.2D));
                double sideReach = side * (0.16D + t * (1.42D + fan * 0.31D + 0.24D * surge) + curl * t * 0.27D)
                        - side * lash * t * 0.14D;
                double drop = -0.16D - Math.sin(t * 2.52D) * (1.66D - fan * 0.24D)
                        + 0.24D * t * curl - lash * (1.48D - fan * 0.12D);
                double back = 0.08D + Math.sin(t * 3.05D + fan * 0.65D) * (1.02D + 0.18D * surge)
                        - t * t * (0.22D + surge * 2.55D + fan * 0.10D) - lash * 0.36D;
                limb[k] = root.add(sideReach, drop, back);
                widths.add((float) (Math.max(0.014D, (0.176D + 0.028D * surge) * Math.pow(1.0D - t, 0.76D) + 0.011D)));
                colors[k] = k == 10 ? (surge > 0.25D ? 0xffffe6b3 : 0xfffcd3ff)
                        : k == 9 && surge > 0.35D ? 0xffff78c8
                        : k == 8 ? 0xffd682ff : k == 6 ? 0xffa455ef
                        : k == 5 ? 0xffbb68ff : k % 3 == 1 ? 0xff341951 : 0xff542682;
            }
            SpellVisualRenderer.tube(out, pose, limb, widths, colors, SECTION);
        }
    }
}
