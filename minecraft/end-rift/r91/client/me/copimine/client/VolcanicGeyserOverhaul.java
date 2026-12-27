package me.copimine.client;

import java.util.List;

/**
 * R88 Volcanic Geyser Visual Overhaul:
 * Replaces the thin flat 4-sided orange needles (0.24..0.39 radius) with thick roaring volcanic magma columns:
 * - Wide turbulent incandescent core + outer crimson-orange churning magma shell (8-sided)
 * - 6 jagged dark-basalt volcanic crust ribs rising around the lower 45% of the column
 * - Boiling crater crown teeth + arcing molten magma boulders and fiery top spray
 */
public final class VolcanicGeyserOverhaul {
    private static final double TAU = Math.PI * 2.0;

    private VolcanicGeyserOverhaul() {}

    private static GuardianGeyserMesh.P pt(double x, double y, double z) {
        return new GuardianGeyserMesh.P(x, y, z);
    }

    private static int rgba(int rgb, double alpha) {
        int a = Math.clamp((int) Math.round(Math.clamp(alpha, 0.0, 1.0) * 255.0), 0, 255);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    private static void quad(
        List<GuardianGeyserMesh.Face> out,
        GuardianGeyserMesh.P a, GuardianGeyserMesh.P b,
        GuardianGeyserMesh.P c, GuardianGeyserMesh.P d,
        int tile, int color, int light, boolean translucent
    ) {
        out.add(new GuardianGeyserMesh.Face(a, b, c, d, tile, color, light, translucent, 0));
    }

    /**
     * Drop-in replacement hooked at the start of VolcanicGeyserMesh.lavaJet(...).
     * Exact parameter match: (List<Face>, int tile, Vent, P base, double height, double alpha, boolean primary, boolean lowDetail).
     */
    public static void emitColumn(
        List<GuardianGeyserMesh.Face> out,
        int tile,
        VolcanicGeyserMesh.Vent vent,
        GuardianGeyserMesh.P base,
        double height,
        double alpha,
        boolean primary,
        boolean lowDetail
    ) {
        if (height < 0.08 || alpha < 0.02 || out == null || base == null || vent == null) return;
        double local = vent.local();
        double seedAng = (vent.seed() * 0.61803398875) * TAU;
        int sides = lowDetail ? 6 : 8;
        int levels = lowDetail ? 5 : 7;

        double outerBaseR = primary ? 0.78 : 0.56;
        double coreBaseR = primary ? 0.44 : 0.30;
        double bx = base.x(), by = base.y(), bz = base.z();

        // 1. Thick outer churning molten magma shell (8-sided, flares slightly at crater base & boils upward)
        GuardianGeyserMesh.P[][] outer = new GuardianGeyserMesh.P[levels + 1][sides];
        GuardianGeyserMesh.P[][] inner = new GuardianGeyserMesh.P[levels + 1][sides];

        for (int lv = 0; lv <= levels; lv++) {
            double u = (double) lv / levels;
            double y = by + height * u;
            // Boiling bulge wave racing upward along the column
            double surge = 1.0 + .38 * Math.exp(-u*9) + .19 * Math.pow(u,6) + 0.16 * Math.sin(u * 10.5 - local * 0.42 + seedAng)
                + 0.08 * Math.cos(u * 17.0 - local * 0.65);
            // Wide crater skirt at bottom, sturdy column through middle, dramatic plume flare near top before pinching
            double profile = (u < 0.16)
                ? (1.28 - 1.75 * u)
                : (u > 0.84 ? (1.0 - (u - 0.84) * 3.4) : (1.0 - 0.24 * u));
            double rOut = Math.max(0.12, outerBaseR * profile * surge);
            double rIn = Math.max(0.06, coreBaseR * (1.06 - 0.48 * u) * surge);
            double swayX = 0.075 * u * Math.sin(local * 0.22 + u * 4.2 + seedAng);
            double swayZ = 0.075 * u * Math.cos(local * 0.19 - u * 3.8 + seedAng);

            for (int s = 0; s < sides; s++) {
                double ang = TAU * s / sides + seedAng + u * 0.65 + local * 0.03;
                double rib = 1.0 + 0.11 * Math.sin(s * 3.0 + u * 8.0 - local * 0.35);
                double cx = bx + swayX;
                double cz = bz + swayZ;
                outer[lv][s] = pt(cx + Math.cos(ang) * rOut * rib, y, cz + Math.sin(ang) * rOut * rib);
                inner[lv][s] = pt(cx + Math.cos(ang) * rIn, y, cz + Math.sin(ang) * rIn);
            }
        }

        for (int lv = 0; lv < levels; lv++) {
            double uMid = (lv + 0.5) / levels;
            int outerRgb = uMid < 0.30 ? 0xff4c12 : (uMid < 0.72 ? 0xff7e1a : 0xffbe38);
            int coreRgb = uMid < 0.65 ? 0xfff3b2 : 0xffffff;
            int outCol = rgba(outerRgb, Math.min(0.95, alpha * (0.90 - 0.12 * uMid)));
            int coreCol = rgba(coreRgb, Math.min(1.0, alpha * 0.98));

            for (int s = 0; s < sides; s++) {
                int ns = (s + 1) % sides;
                // Outer magma sleeve (translucent glow shell)
                quad(out, outer[lv][s], outer[lv][ns], outer[lv + 1][ns], outer[lv + 1][s],
                    tile, outCol, 15, true);
                // Incandescent white-gold core column inside
                quad(out, inner[lv][s], inner[lv][ns], inner[lv + 1][ns], inner[lv + 1][s],
                    tile, coreCol, 15, false);
            }
        }

        // 2. Jagged dark-basalt volcanic crust ribs gripping the erupting base (6 fins, glowing crimson undersides)
        int ribs = lowDetail ? 4 : 6;
        double crustH = Math.min(height * 0.52, primary ? 3.8 : 2.5);
        if (crustH > 0.35) {
            int basaltDark = rgba(0x281a18, Math.min(0.96, alpha * 0.96));
            int seamGlow = rgba(0xff5212, Math.min(0.92, alpha * 0.88));
            for (int r = 0; r < ribs; r++) {
                double ang = TAU * r / ribs + seedAng * 0.5;
                double ca = Math.cos(ang), sa = Math.sin(ang);
                double tx = -sa, tz = ca;
                double baseRad = outerBaseR * 1.18;
                double tipRad = outerBaseR * 0.72;
                double w = primary ? 0.24 : 0.17;
                double hRib = crustH * (0.72 + 0.28 * Math.sin(r * 2.3 + seedAng));

                GuardianGeyserMesh.P bl = pt(bx + ca * baseRad + tx * w, by, bz + sa * baseRad + tz * w);
                GuardianGeyserMesh.P br = pt(bx + ca * baseRad - tx * w, by, bz + sa * baseRad - tz * w);
                GuardianGeyserMesh.P tip = pt(bx + ca * tipRad, by + hRib, bz + sa * tipRad);
                GuardianGeyserMesh.P crest = pt(bx + ca * (baseRad + 0.28), by + hRib * 0.42, bz + sa * (baseRad + 0.28));

                quad(out, bl, crest, tip, bl, 0, basaltDark, 6, false);
                quad(out, crest, br, tip, crest, 0, basaltDark, 6, false);
                // Glowing magma fissure along inner rib edge
                GuardianGeyserMesh.P in0 = pt(bx + ca * (baseRad - 0.14), by + 0.06, bz + sa * (baseRad - 0.14));
                GuardianGeyserMesh.P in1 = pt(bx + ca * (tipRad - 0.06), by + hRib * 0.92, bz + sa * (tipRad - 0.06));
                quad(out, in0, in0.plus(tx * 0.08, 0, tz * 0.08), in1.plus(tx * 0.03, 0, tz * 0.03), in1,
                    tile, seamGlow, 15, true);
            }
        }

        // 3. Explosive volcanic crown & arcing magma shards at the top of the column
        int drops = lowDetail ? 4 : 6;
        double topY = by + height;
        for (int d = 0; d < drops; d++) {
            double ang = TAU * d / drops + local * 0.12 + seedAng;
            double cycle = (local * 0.085 + d * 0.21) % 1.0;
            double dist = outerBaseR * (0.65 + 2.1 * cycle);
            double dy = 0.55 * Math.sin(cycle * Math.PI) - 1.35 * cycle * cycle;
            double gx = bx + Math.cos(ang) * dist;
            double gy = Math.max(by + 0.2, topY + dy);
            double gz = bz + Math.sin(ang) * dist;
            double sz = (primary ? 0.22 : 0.15) * (1.0 - 0.45 * cycle);
            int dropCol = rgba(d % 2 == 0 ? 0xffd260 : 0xff5a16, alpha * (1.0 - cycle * 0.75));

            GuardianGeyserMesh.P pTop = pt(gx, gy + sz * 1.4, gz);
            GuardianGeyserMesh.P pBot = pt(gx, gy - sz * 1.1, gz);
            GuardianGeyserMesh.P p1 = pt(gx + sz, gy, gz);
            GuardianGeyserMesh.P p2 = pt(gx, gy, gz + sz);
            GuardianGeyserMesh.P p3 = pt(gx - sz, gy, gz);
            GuardianGeyserMesh.P p4 = pt(gx, gy, gz - sz);
            quad(out, p1, p2, pTop, p1, tile, dropCol, 15, true);
            quad(out, p2, p3, pTop, p2, tile, dropCol, 15, true);
            quad(out, p3, p4, pBot, p3, tile, dropCol, 15, true);
            quad(out, p4, p1, pBot, p4, tile, dropCol, 15, true);
        }
    }
}
