package me.copimine.client;

import me.copimine.fabric.SealSceneTimeline;
import me.copimine.fabric.event.AbyssalSpecials;
import me.copimine.fabric.event.ArenaFrame;
import net.minecraft.world.phys.Vec3;
import static me.copimine.client.AstralVault.*;

/**
 * R112 Monumental Phase IV Spectacle Layer:
 *  - Cinematic III->IV arena-shattering VFX (ascension vortex, metamorphosis supernova,
 *    8 synchronized wall-tearing beams + tumbling obsidian debris, colossal landing shockwave)
 *  - Active Phase IV combat atmosphere (Sovereign floor resonance sigil reacting to specials & Enrage <20% HP,
 *    live 4-player GRAB_THROW void tethers + throw arcs toward center, subtle R=58 rising abyss embers).
 * Keeps zero fake wings/shoulders and zero legacy overlays; every element is strictly anchored to live boss/arena state.
 */
final class PhaseFourSpectacle {
    private static final double TWO_PI = Math.PI * 2.0;

    private PhaseFourSpectacle() {}

    private static double bell(double t, double peak, double width) {
        double d = (t - peak) / width;
        return Math.exp(-d * d);
    }

    /** Monumental III -> IV arena-shattering cutscene visuals synced to SealSceneTimeline (cast == 16, t = 0..572). */
    static void cinematic(SealSceneMesh.Sink sink, ArenaFrame f, Vec3 bossPos, double height, double age, double time, double fade) {
        if (sink == null || f == null || fade <= 0.01 || age < 16 || age > SealSceneTimeline.TICKS + 4) return;
        Vec3 center = f.center();
        double r = Math.clamp(f.radius(), 18.0, 64.0);
        Vec3 torso = bossPos.add(0, height * 0.56, 0);

        // 1. Rupture & Ascension Double-Helix Vortex (t = 28 .. 248)
        if (age >= 28 && age <= 252) {
            double vAlpha = ease((age - 28) / 28.0) * (1.0 - ease((age - 220) / 32.0)) * fade;
            if (vAlpha > 0.02) {
                for (int strand = 0; strand < 4; strand++) {
                    Vec3 prev = null;
                    double baseA = strand * (Math.PI * 0.5) + time * 0.14;
                    int col = strand % 2 == 0 ? 0xd57aff : 0xffdf99;
                    for (int k = 0; k <= 14; k++) {
                        double u = k / 14.0;
                        double ang = baseA + u * 5.2;
                        double rad = (1.6 + 3.4 * Math.sin(u * Math.PI)) * (1.0 + 0.35 * ease((age - 126) / 90.0));
                        Vec3 cur = bossPos.add(Math.cos(ang) * rad, u * (height + 7.5) - 0.6, Math.sin(ang) * rad);
                        if (prev != null) {
                            line(sink, prev, cur, 0.13 * vAlpha, 0.09 * vAlpha, rgba(col, vAlpha * 0.90));
                        }
                        prev = cur;
                    }
                }
                // Overhead fracturing ceiling halo opening above the rising Sovereign
                Vec3 skyHub = center.add(0, 26.0, 0);
                double ringR = 5.5 + 11.5 * ease((age - 42) / 140.0);
                for (int i = 0; i < 24; i++) {
                    double a0 = i * (TWO_PI / 24.0) - time * 0.04;
                    double a1 = (i + 1) * (TWO_PI / 24.0) - time * 0.04;
                    line(sink, skyHub.add(spoke(a0).scale(ringR)), skyHub.add(spoke(a1).scale(ringR)),
                        0.22 * vAlpha, 0.22 * vAlpha, rgba(i % 2 == 0 ? 0xb46cff : 0xffe4a8, vAlpha * 0.85));
                }
                // R114: 8 glowing floor-fracture cracks radiating outward across the small arena before wall shatter!
                double crackLen = 3.5 + Math.min(r * 0.56, 26.0) * ease((age - 42) / 170.0);
                Vec3 fFloor = center.add(0, 0.16, 0);
                for (int i = 0; i < 8; i++) {
                    double ca = i * (Math.PI * 0.25);
                    Vec3 dir = spoke(ca), perp = new Vec3(-dir.z, 0, dir.x);
                    Vec3 midC = fFloor.add(dir.scale(crackLen * 0.52)).add(perp.scale(Math.sin(i * 3.7) * 0.9));
                    Vec3 endC = fFloor.add(dir.scale(crackLen));
                    line(sink, fFloor.add(dir.scale(2.0)), midC, 0.16 * vAlpha, 0.12 * vAlpha, rgba(0xd870ff, vAlpha * 0.88));
                    line(sink, midC, endC, 0.12 * vAlpha, 0.03 * vAlpha, rgba(0xffe2a0, vAlpha * 0.92));
                }
            }
        }

        // 2. Metamorphosis Supernova Burst as 1.75x Giant Form & 4 Authored Kagune erupt (t = 228 .. 310)
        if (age >= 228 && age <= 312) {
            double burst = ease((age - 232) / 42.0);
            double bAlpha = ease((age - 228) / 8.0) * (1.0 - ease((age - 275) / 36.0)) * fade;
            if (bAlpha > 0.02) {
                double shellR = 2.0 + 18.0 * burst;
                for (int i = 0; i < 20; i++) {
                    double a0 = i * (TWO_PI / 20.0) + time * 0.05;
                    double a1 = (i + 1) * (TWO_PI / 20.0) + time * 0.05;
                    line(sink, torso.add(spoke(a0).scale(shellR)), torso.add(spoke(a1).scale(shellR)),
                        0.28 * bAlpha, 0.28 * bAlpha, rgba(0xfff0cc, bAlpha * 0.94));
                    // Second tilted meridian shock ring curving vertically over the boss
                    Vec3 m0 = torso.add(Math.cos(a0) * shellR * 0.82, Math.sin(a0) * shellR * 0.65, Math.sin(a0) * shellR * 0.50);
                    Vec3 m1 = torso.add(Math.cos(a1) * shellR * 0.82, Math.sin(a1) * shellR * 0.65, Math.sin(a1) * shellR * 0.50);
                    line(sink, m0, m1, 0.20 * bAlpha, 0.20 * bAlpha, rgba(0x88ecff, bAlpha * 0.85));
                    if (i % 2 == 0) {
                        Vec3 dir = spoke(a0).add(0, 0.35 * Math.sin(i * 1.9), 0).normalize();
                        Vec3 tip = torso.add(dir.scale(shellR * 1.35));
                        line(sink, torso.add(dir.scale(shellR * 0.45)), tip, 0.18 * bAlpha, 0.02, rgba(0xe480ff, bAlpha * 0.92));
                        facet(sink, torso.add(dir.scale(shellR * 0.72)), tip, 0.42 * bAlpha, 0.04, 0x4b1d7a, bAlpha * 0.90);
                    }
                }
            }
        }

        // 3. 8 Synchronized Wall-Shattering Dimensional Tear Beams & Flying Monolith Shards (t = 295 .. 468)
        if (age >= 292 && age <= 470) {
            double wallR = Math.min(Math.max(r * 0.62, 28.0), 38.0);
            for (int i = 0; i < SealSceneTimeline.IMPACTS; i++) {
                double imp = SealSceneTimeline.impact(i);
                double dt = age - imp;
                if (dt < -14.0 || dt > 44.0) continue;
                double ang = i * (Math.PI * 0.25);
                Vec3 dir = spoke(ang);
                Vec3 perp = new Vec3(-dir.z, 0, dir.x);
                Vec3 wallPt = center.add(dir.scale(wallR)).add(0, 7.0 + 1.8 * (i % 2), 0);

                // Blazing jagged rupture beam firing from boss torso straight into the shattering wall
                double beamW = bell(dt, 0.0, 9.5) * fade;
                if (beamW > 0.04) {
                    Vec3 prev = torso;
                    for (int s = 1; s <= 7; s++) {
                        double u = s / 7.0;
                        double jag = s == 7 ? 0.0 : Math.sin(s * 5.7 + i * 2.3 + time * 0.5) * 1.15 * beamW;
                        Vec3 cur = torso.lerp(wallPt, u).add(perp.scale(jag)).add(0, Math.sin(u * Math.PI) * 2.2 * beamW, 0);
                        line(sink, prev, cur, 0.48 * beamW, 0.36 * beamW, rgba(0x3a0e6e, beamW * 0.85));
                        line(sink, prev, cur, 0.16 * beamW, 0.11 * beamW, rgba(0xfff0d4, beamW * 0.98));
                        prev = cur;
                    }
                    // Blinding radial fracture burst directly on the shattering wall section!
                    for (int k = 0; k < 10; k++) {
                        double ca = k * (TWO_PI / 10.0) + i * 0.5;
                        Vec3 ray = perp.scale(Math.cos(ca) * (4.5 + 3.5 * beamW)).add(0, Math.sin(ca) * (4.5 + 3.5 * beamW), 0);
                        line(sink, wallPt, wallPt.add(ray), 0.24 * beamW, 0.03, rgba(k % 2 == 0 ? 0xffe6a8 : 0xd870ff, beamW * 0.95));
                    }
                }

                // Shattering obsidian monolith debris tumbling outward into the newly uncovered R=58 arena
                if (dt >= -2.0 && dt <= 42.0) {
                    double dProg = ease((dt + 2.0) / 40.0);
                    double dAlpha = (1.0 - ease((dt - 20.0) / 22.0)) * fade;
                    if (dAlpha > 0.03) {
                        for (int k = 0; k < 5; k++) {
                            double side = (k - 2) * 2.6;
                            double outPush = dProg * (10.5 + (k % 3) * 4.5);
                            double arcY = 2.0 + (k % 3) * 2.4 + 6.5 * Math.sin(dProg * Math.PI) - dProg * dProg * 5.5;
                            Vec3 p0 = wallPt.add(dir.scale(outPush)).add(perp.scale(side * (1.0 + dProg * 0.5))).add(0, arcY, 0);
                            Vec3 axis = dir.add(perp.scale(Math.sin(time * 0.25 + k * 1.7 + i))).add(0, Math.cos(time * 0.22 + k), 0).normalize();
                            Vec3 p1 = p0.add(axis.scale(2.4 + (k % 2) * 1.1));
                            facet(sink, p0, p1, 0.65 * dAlpha, 0.12 * dAlpha, k % 2 == 0 ? 0x261040 : 0x5c2b96, dAlpha * 0.95);
                            line(sink, p0, p1, 0.09 * dAlpha, 0.02, rgba(0xffdf99, dAlpha * 0.88));
                        }
                    }
                }
            }
        }

        // 3.5 R114: Descending Sovereign Gravity-Comet Aura & R=58 Landing Target Sigil (t = 462 .. 538)
        if (age >= 462 && age <= 540) {
            double dProg = ease((age - 462) / 74.0);
            double dAlpha = ease((age - 462) / 14.0) * (1.0 - ease((age - 534) / 6.0)) * fade;
            if (dAlpha > 0.02) {
                Vec3 floor = center.add(0, 0.20, 0);
                double sigR = 16.0 - 9.5 * dProg;
                for (int i = 0; i < 20; i++) {
                    double a0 = i * (TWO_PI / 20.0) - time * 0.07;
                    double a1 = (i + 1) * (TWO_PI / 20.0) - time * 0.07;
                    line(sink, floor.add(spoke(a0).scale(sigR)), floor.add(spoke(a1).scale(sigR)),
                        0.20 * dAlpha, 0.20 * dAlpha, rgba(i % 2 == 0 ? 0xffdf99 : 0xc66eff, dAlpha * 0.90));
                }
                for (int k = 0; k < 6; k++) {
                    double ang = k * (TWO_PI / 6.0) + time * 0.16;
                    Vec3 streakBot = bossPos.add(spoke(ang).scale(2.6 * (1.0 - 0.35 * dProg))).add(0, 0.5, 0);
                    Vec3 streakTop = streakBot.add(spoke(ang).scale(1.4)).add(0, 7.5 + 4.5 * dProg, 0);
                    line(sink, streakBot, streakTop, 0.22 * dAlpha, 0.03, rgba(k % 2 == 0 ? 0xfff0cc : 0x90e8ff, dAlpha * 0.88));
                }
            }
        }

        // 4. Colossal Sovereign Landing Shockwave Dome (t = 532 .. 572)
        if (age >= 530 && age <= 572) {
            double prog = ease((age - 532) / 38.0);
            double lAlpha = ease((age - 530) / 5.0) * (1.0 - ease((age - 550) / 22.0)) * fade;
            if (lAlpha > 0.02) {
                double rOuter = 3.0 + Math.min(r * 0.82, 46.0) * prog;
                double rInner = Math.max(1.5, rOuter * 0.62);
                Vec3 floor = center.add(0, 0.24, 0);
                int segs = 36;
                for (int i = 0; i < segs; i++) {
                    double a0 = i * (TWO_PI / segs), a1 = (i + 1) * (TWO_PI / segs);
                    line(sink, floor.add(spoke(a0).scale(rOuter)), floor.add(spoke(a1).scale(rOuter)),
                        0.42 * lAlpha, 0.42 * lAlpha, rgba(0xffdf99, lAlpha * 0.96));
                    line(sink, floor.add(spoke(a0).scale(rInner)), floor.add(spoke(a1).scale(rInner)),
                        0.28 * lAlpha, 0.28 * lAlpha, rgba(0xcf6dff, lAlpha * 0.85));
                    if (i % 3 == 0) {
                        Vec3 base = floor.add(spoke(a0).scale(rOuter));
                        facet(sink, base, base.add(0, (3.2 + 3.5 * (1.0 - prog)) * lAlpha, 0), 0.34 * lAlpha, 0.04, 0x3b1566, lAlpha * 0.9);
                    }
                }
            }
        }
    }

    /** Active Phase IV combat presence: floor Sovereign sigil, live 4-player grab tethers & R=58 perimeter embers. */
    static void combat(SealSceneMesh.Sink sink, ArenaFrame f, Vec3 bossPos, double height, boolean enraged, double dt, double time, double fade) {
        if (sink == null || f == null || fade <= 0.01 || f.engaged() <= 0) return;
        int fam = f.family();
        boolean grandSpecial = fam == AbyssalSpecials.FAMILY_CROSS || fam == AbyssalSpecials.FAMILY_IMPLOSION || fam == AbyssalSpecials.FAMILY_STORM;

        // 1. Sovereign Ground Resonance Sigil directly under the boss's feet (never blocks floor dodge lanes)
        Vec3 floor = bossPos.add(0, 0.12, 0);
        double sigilR = grandSpecial ? 5.6 : enraged ? 5.0 : 4.1;
        double pulse = 0.78 + 0.22 * Math.sin(time * (enraged ? 0.24 : 0.11));
        int primary = enraged ? 0xff4c7a : grandSpecial ? 0xffdf8c : 0xc072ff;
        int secondary = enraged ? 0xffcf70 : grandSpecial ? 0x86e8ff : 0x7a34cc;
        double sAlpha = (grandSpecial ? 0.88 : enraged ? 0.84 : 0.62) * pulse * fade;
        int segs = 16;
        for (int i = 0; i < segs; i++) {
            double a0 = i * (TWO_PI / segs) + time * (enraged ? 0.045 : 0.022);
            double a1 = (i + 1) * (TWO_PI / segs) + time * (enraged ? 0.045 : 0.022);
            line(sink, floor.add(spoke(a0).scale(sigilR)), floor.add(spoke(a1).scale(sigilR)),
                0.11, 0.11, rgba(primary, sAlpha));
            if (i % 2 == 0) {
                double a2 = a0 + Math.PI * 0.5;
                line(sink, floor.add(spoke(a0).scale(sigilR * 0.94)), floor.add(spoke(a2).scale(sigilR * 0.94)),
                    0.06, 0.06, rgba(secondary, sAlpha * 0.75));
            }
        }
        // Enrage crackling floor-to-lower-stance energy spikes (< 20% HP)
        if (enraged) {
            for (int k = 0; k < 6; k++) {
                double ang = k * (TWO_PI / 6.0) - time * 0.08;
                Vec3 root = floor.add(spoke(ang).scale(sigilR * 0.92));
                Vec3 mid = root.add(spoke(ang + 0.25).scale(-1.1)).add(0, 1.4 + 0.6 * Math.sin(time * 0.35 + k), 0);
                Vec3 tip = bossPos.add(spoke(ang).scale(1.2)).add(0, 2.4, 0);
                line(sink, root, mid, 0.09, 0.05, rgba(0xff6b90, 0.82 * fade));
                line(sink, mid, tip, 0.05, 0.02, rgba(0xffe6a8, 0.88 * fade));
            }
        }

        // 2. Live 4-Player GRAB_THROW Void Tethers & Throw Trajectory Preview toward Center!
        if (fam == 5 && !f.grips().isEmpty()) {
            Vec3 backHub = bossPos.add(0, height * 0.62, 0);
            Vec3 arenaCtr = f.center().add(0, 1.5, 0);
            for (var grip : f.grips()) {
                Vec3 anchor = grip.anchor().add(0, 1.15, 0);
                boolean held = grip.stage() == 1 || grip.stage() == 3;
                boolean throwing = grip.stage() == 4;
                int tetherCol = throwing ? 0xffe49c : held ? 0xff70d0 : 0xb378ff;
                // Crackling void chain linking boss back to capture point
                Vec3 prev = backHub;
                Vec3 delta = anchor.subtract(backHub);
                Vec3 side = new Vec3(-delta.z, 0, delta.x);
                if (side.lengthSqr() > 1e-4) side = side.normalize(); else side = EAST;
                for (int s = 1; s <= 6; s++) {
                    double u = s / 6.0;
                    double whip = Math.sin(u * Math.PI) * Math.sin(time * 0.38 + grip.slot() * 1.9 - u * 5.0) * 0.55;
                    Vec3 cur = backHub.lerp(anchor, u).add(side.scale(whip)).add(0, Math.sin(u * Math.PI) * 1.4, 0);
                    line(sink, prev, cur, 0.11, 0.07, rgba(tetherCol, 0.90 * fade));
                    prev = cur;
                }
                // Pulsing capture ring around held/targeted player
                for (int i = 0; i < 12; i++) {
                    double a0 = i * (TWO_PI / 12.0) + time * 0.12;
                    double a1 = (i + 1) * (TWO_PI / 12.0) + time * 0.12;
                    double gr = held ? 1.35 : 1.75;
                    line(sink, anchor.add(spoke(a0).scale(gr)), anchor.add(spoke(a1).scale(gr)),
                        0.08, 0.08, rgba(tetherCol, 0.86 * fade));
                }
                // Glowing throw arc preview curving toward arena center during hold/throw!
                if (held || throwing) {
                    Vec3 pPrev = anchor;
                    for (int s = 1; s <= 6; s++) {
                        double u = s / 6.0;
                        Vec3 cur = anchor.lerp(arenaCtr, u).add(0, Math.sin(u * Math.PI) * 4.5, 0);
                        line(sink, pPrev, cur, 0.07, 0.04, rgba(0xffe094, (throwing ? 0.92 : 0.45) * fade));
                        pPrev = cur;
                    }
                }
            }
        }

        // 3. Subtle R=58 Far-Perimeter Rising Abyssal Embers (adds monumental vertical scale to the dome, ~64 quads)
        double r = f.radius();
        if (r >= 40.0) {
            Vec3 c = f.center();
            int pillars = 16;
            for (int i = 0; i < pillars; i++) {
                double ang = i * (TWO_PI / pillars) + Math.sin(i * 3.1) * 0.08;
                double dist = r - 2.2 - (i % 3) * 1.1;
                double cycle = ((time * (0.012 + (i % 3) * 0.003)) + i * 0.19) % 1.0;
                double y0 = 1.5 + cycle * 24.0;
                double len = 3.2 + (grandSpecial ? 2.4 : 0.0);
                double eAlpha = Math.sin(cycle * Math.PI) * (grandSpecial ? 0.62 : 0.40) * fade;
                if (eAlpha < 0.05) continue;
                Vec3 p0 = c.add(spoke(ang).scale(dist)).add(0, y0, 0);
                int eCol = enraged ? 0xff7098 : (i % 3 == 0 ? 0xffe4a8 : i % 2 == 0 ? 0x86e0ff : 0xc87aff);
                line(sink, p0, p0.add(0, len, 0), 0.12, 0.02, rgba(eCol, eAlpha));
            }
        }
    }
}
