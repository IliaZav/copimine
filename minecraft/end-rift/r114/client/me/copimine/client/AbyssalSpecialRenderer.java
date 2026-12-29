package me.copimine.client;

import java.util.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.AbyssalSpecials;
import me.copimine.fabric.event.ArenaFrame;
import static me.copimine.client.AstralVault.*;
import static me.copimine.client.SealSceneKaguneMesh.*;

/**
 * R112 Renders ALL THREE monumental Phase IV arena-scale cataclysms on the R=58 dome:
 *  7 = ABYSSAL_CROSS   (sky-splitting fractures, levitating obsidian monoliths, 45° rotating zenith compass, sky-to-floor lightning)
 *  8 = VOID_IMPLOSION  (Gargantua black hole lensing, spiraling torn floor monoliths, relativistic shockwave + twin quasar jets)
 *  9 = CELESTIAL_STORM (3-wave overhead sky tears, 3D plummeting obsidian-amethyst comets, 1:1 shrinking floor rings, 24m impact spires)
 */
final class AbyssalSpecialRenderer {
    private static final double TWO_PI = Math.PI * 2.0;

    static boolean active(ArenaFrame f) {
        return f.phase() == 3 && f.engaged() > 0
                && (f.family() == AbyssalSpecials.FAMILY_CROSS
                    || f.family() == AbyssalSpecials.FAMILY_IMPLOSION
                    || f.family() == AbyssalSpecials.FAMILY_STORM);
    }

    static double rise(double age, double first, double strike, double end, double gone) {
        double u = ease((age - first) / (strike - first));
        return (.36 * u + .64 * ease((age - strike + 6) / 6)) * (1 - ease((age - end) / (gone - end)));
    }

    static void splitSky(SealSceneMesh.Sink sink, Vec3 center, double radius, double age) {
        boolean diagonal = age >= AbyssalSpecials.CROSS_WARN2 - 20;
        double strike = diagonal ? AbyssalSpecials.CROSS_WARN2 : AbyssalSpecials.CROSS_WARN1;
        double end = diagonal ? AbyssalSpecials.CROSS_STRIKE2 : AbyssalSpecials.CROSS_STRIKE1;
        double open = rise(age, diagonal ? 65 : 0, strike, end, diagonal ? 118 : 65);
        if (open < .002) return;
        double strikeSurge = ease((age - strike + 7) / 7.0) * (1.0 - ease((age - end) / 14.0));

        // 1. Towering spatial fracture sheets & jagged tilted prisms tearing upward along all 4 corridors
        for (int arm = 0; arm < 4; arm++) {
            double az = arm * Math.PI * .5 + (diagonal ? Math.PI * .25 : 0);
            Vec3 d = spoke(az), tangent = new Vec3(-d.z, 0, d.x);
            Vec3 prev = null;
            for (int j = 0; j <= 18; j++) {
                double u = j / 18.0, dist = 2.2 + (radius * .96 - 2.2) * u;
                double n = Math.sin(arm * 17 + j * 43.2);
                Vec3 p = center.add(d.scale(dist)).add(tangent.scale(n * .48)).add(0, .27, 0);
                if (prev != null) {
                    double surge = ease((age - strike + 13 - 8 * (1 - u)) / 5);
                    double w = (.16 + 1.05 * surge) * open;
                    line(sink, prev, p, w, w, rgba(0x16072d, .98 * open));
                    for (int side = -1; side <= 1; side += 2) {
                        Vec3 shift = tangent.scale(side * w);
                        Vec3 left = prev.add(shift), right = p.add(shift);
                        int edge = side > 0 ? 0xff78c2 : 0xa99aff;
                        line(sink, left, right, .14, .10, rgba(edge, open));
                        double h = (4.5 + u * 23.0 + 6.0 * (1 + n)) * open * (.28 + .72 * surge);
                        Vec3 tip = left.lerp(right, .58).add(shift.scale(1.4 + u * 3.4)).add(d.scale(n * 1.8)).add(0, h, 0);
                        Vec3 ridge = left.lerp(tip, .62).add(shift.scale(-.75));
                        sink.face(left, right, tip, ridge, 0, rgba(0x14082b, open * (.36 + .16 * n)), true);
                        line(sink, ridge, tip, .13 * open, .018, rgba(edge, open * .95));
                        if ((j + arm) % 3 == 0) {
                            double hover = 1.8 + 2.4 * Math.sin(age * .15 + j * 1.1 + arm);
                            Vec3 chip = tip.add(d.scale(.5 + n)).add(0, open * hover, 0);
                            facet(sink, chip, chip.add(shift.scale(1.1)).add(0, open * 3.8, 0), open * .66, .018, 0x5c3790, open * .92);
                            line(sink, chip, chip.add(0, open * 3.8, 0), .07 * open, .012, rgba(0xfff1d2, open * .88));
                        }
                    }
                    line(sink, prev.add(0, .15, 0), p.add(0, .15, 0), .11, .04, rgba(0xfff3dc, surge * open));
                }
                prev = p;
            }

            // R112: 3 massive levitating obsidian monolith slabs per arm ripping upward and snapping inward at strike!
            for (int m = 0; m < 3; m++) {
                double mDist = 14.0 + m * 15.0;
                if (mDist > radius * 0.88) continue;
                double sideOff = (m % 2 == 0 ? 1 : -1) * (4.2 - 2.3 * strikeSurge);
                double liftY = (3.5 + m * 2.2 + 5.5 * strikeSurge + 1.1 * Math.sin(age * 0.14 + m + arm)) * open;
                Vec3 mBase = center.add(d.scale(mDist)).add(tangent.scale(sideOff)).add(0, liftY, 0);
                Vec3 mTop = mBase.add(tangent.scale(-sideOff * 0.18)).add(0, 4.6 * open, 0);
                facet(sink, mBase, mTop, 0.85 * open, 0.25 * open, 0x261042, open * 0.94);
                line(sink, mBase, mTop, 0.12 * open, 0.03, rgba(0xffe09c, open * 0.92));
            }

            // R112: Jagged sky-to-floor lightning bolts discharging from overhead arch into corridor during strike!
            if (strikeSurge > 0.18) {
                double bDist = radius * 0.56;
                Vec3 topBolt = center.add(d.scale(bDist)).add(0, 22.0 * open, 0);
                Vec3 botBolt = center.add(d.scale(bDist)).add(0, 0.4, 0);
                Vec3 bPrev = topBolt;
                for (int s = 1; s <= 6; s++) {
                    double bu = s / 6.0;
                    double jag = s == 6 ? 0.0 : Math.sin(s * 6.3 + arm * 2.7 + age * 0.85) * 1.65;
                    Vec3 bCur = topBolt.lerp(botBolt, bu).add(tangent.scale(jag));
                    line(sink, bPrev, bCur, 0.24 * strikeSurge, 0.16 * strikeSurge, rgba(0xfff5dc, strikeSurge * 0.98));
                    line(sink, bPrev, bCur, 0.52 * strikeSurge, 0.36 * strikeSurge, rgba(0xd870ff, strikeSurge * 0.55));
                    bPrev = bCur;
                }
            }
        }

        // 2. Overhead sky-splitting dimensional arches + rotating 8-point Zenith Compass snapping +45°!
        if (open > 0.12) {
            double apexH = 26.0 + 11.0 * strikeSurge;
            for (int pair = 0; pair < 2; pair++) {
                double az = pair * Math.PI * 0.5 + (diagonal ? Math.PI * 0.25 : 0.0);
                Vec3 dir = spoke(az);
                Vec3 perp = new Vec3(-dir.z, 0, dir.x);
                Vec3 prevArc = null;
                for (int k = 0; k <= 24; k++) {
                    double s = (k / 24.0) * 2.0 - 1.0;
                    double archY = (1.0 - s * s) * apexH * open + 1.5;
                    double jag = Math.sin(k * 7.3 + pair * 3.1 + age * 0.06) * (0.85 + 1.3 * strikeSurge);
                    Vec3 cur = center.add(dir.scale(s * radius * 0.90)).add(perp.scale(jag)).add(0, archY, 0);
                    if (prevArc != null) {
                        double coreW = (0.22 + 0.55 * strikeSurge) * open;
                        line(sink, prevArc, cur, coreW * 2.1, coreW * 1.9, rgba(0x1b0836, open * 0.88));
                        line(sink, prevArc, cur, coreW * 0.72, coreW * 0.65, rgba(pair == 0 ? 0xff8ad8 : 0xb39eff, open * 0.95));
                        line(sink, prevArc.add(0, 0.12, 0), cur.add(0, 0.12, 0), coreW * 0.24, coreW * 0.20, rgba(0xfff6e5, strikeSurge * open));
                    }
                    prevArc = cur;
                }
            }
            // Rotating Zenith Compass Halo visually snapping +45° between Wave 1 and Wave 2
            Vec3 zenith = center.add(0, apexH * open + 1.5, 0);
            double compassTwist = ease((age - 55.0) / 16.0) * (Math.PI * 0.25);
            double compR = (7.5 + 4.5 * strikeSurge) * open;
            for (int i = 0; i < 16; i++) {
                double a0 = i * (TWO_PI / 16.0) + compassTwist;
                double a1 = (i + 1) * (TWO_PI / 16.0) + compassTwist;
                line(sink, zenith.add(spoke(a0).scale(compR)), zenith.add(spoke(a1).scale(compR)),
                    0.18 * open, 0.18 * open, rgba(i % 2 == 0 ? 0xffe6a6 : 0xd280ff, open * 0.94));
                if (i % 4 == 0) {
                    line(sink, zenith, zenith.add(spoke(a0).scale(compR * 1.65)),
                        0.22 * open, 0.03, rgba(0xfff3d4, open * 0.95));
                }
            }
        }
    }

    static Vec3 lensPoint(Vec3 c, double a, double r, double tilt) {
        return c.add(Math.cos(a) * r, Math.sin(a) * r * Math.sin(tilt), Math.sin(a) * r * Math.cos(tilt));
    }

    static void gravityWell(SealSceneMesh.Sink sink, Vec3 center, double radius, double t) {
        if (t <= 0 || t >= AbyssalSpecials.IMP_END) return;
        double pull = ease((t - 65) / 45), release = ease((t - 120) / 20);
        double outer = rise(t, 0, 55, 65, 84), inner = rise(t, 65, 110, 120, 140);
        double opacity = ease(t / 24) * (1 - release);
        Vec3 hub = center.add(0, 16 + 8 * outer - 4.5 * pull + 14 * release, 0);
        double size = (3.4 + outer * 4.4 + inner * 6.8) * (1 - release);

        // 1. Gargantua relativistic lensing planes + blinding white-gold photon ring around pitch-black core
        for (int band = -1; band <= 1; band++) {
            double tilt = band == 0
                ? (0.12 * Math.cos(t * 0.045))
                : band * (.46 + .68 * pull) + .16 * Math.sin(t * .035);
            double scaleR = band == 0 ? 1.58 : 1.34;
            for (int i = 0; i < 48; i++) {
                double a = (i / 48.0 + (band == 0 ? -1.6 : band) * t * .0048) * TWO_PI;
                double b = a + TWO_PI / 48.0;
                double r = size * (scaleR + .09 * Math.cos(a * 3 + band * t * .18));
                Vec3 p = lensPoint(hub, a, r, tilt), q = lensPoint(hub, b, r, tilt);
                int col = band == 0 ? 0xffe8b0 : (band > 0 ? 0xff9fd0 : 0x8ce8ff);
                line(sink, p, q, .15, .17, rgba(col, opacity * (.78 + .22 * Math.sin(a * 4))));
                if ((i % 6) < 4) {
                    line(sink, lensPoint(hub, a, r * 1.18, tilt), lensPoint(hub, b, r * 1.18, tilt),
                            .075, .035, rgba(0xfff4e2, opacity * .92));
                }
                if (band == 1) {
                    Vec3 v = hub.add(spoke(a).scale(size)), w = hub.add(spoke(b).scale(size));
                    for (int sign = -1; sign <= 1; sign += 2) {
                        Vec3 mid = hub.add(0, sign * size * .96, 0);
                        sink.face(v, w, mid.add(spoke(b).scale(.015)), mid.add(spoke(a).scale(.015)), 0, rgba(0x0a0414, opacity * .99), true);
                    }
                }
            }
        }
        // Bright Gargantua photon-sphere rim (vertical halo bending over & under the singularity)
        for (int i = 0; i < 32; i++) {
            double a0 = i * (TWO_PI / 32.0), a1 = (i + 1) * (TWO_PI / 32.0);
            Vec3 p0 = lensPoint(hub, a0, size * 1.07, Math.PI * 0.48);
            Vec3 p1 = lensPoint(hub, a1, size * 1.07, Math.PI * 0.48);
            line(sink, p0, p1, 0.14 * opacity, 0.14 * opacity, rgba(0xfff4d6, opacity * 0.94));
        }

        // 1.5 R114: Crisp turquoise-gold safe-corridor boundary ring at R=28m (between inner 26m & outer 30m blast zones!)
        if (t >= 8 && t <= 128) {
            double safeR = 28.0;
            double safeA = opacity * (0.68 + 0.24 * Math.sin(t * 0.22));
            Vec3 floor = center.add(0, 0.18, 0);
            for (int i = 0; i < 32; i++) {
                double a0 = i * (TWO_PI / 32.0) + t * 0.015;
                double a1 = (i + 1) * (TWO_PI / 32.0) + t * 0.015;
                line(sink, floor.add(spoke(a0).scale(safeR)), floor.add(spoke(a1).scale(safeR)),
                    0.13 * opacity, 0.13 * opacity, rgba(i % 2 == 0 ? 0x6effd4 : 0xffe4a0, safeA));
            }
        }

        // 2. Dimensional horizon filaments + 16 torn obsidian monoliths spiraling INWARD into the singularity!
        for (int i = 0; i < 28; i++) {
            double a = i * TWO_PI / 28, phase = Math.sin(31 * i);
            double f = ease((t - 48 - 7 * phase) / 56);
            double power = opacity * (.28 + .72 * ease((t - 32) / 20)) * (1 - ease((t - 110) / 17));
            Vec3 prev = null;
            for (int j = 0; j <= 10; j++) {
                double u = sat(f * .88 + j * .045 - .29), dist = radius * (.95 - u * .91);
                double cur = a + u * u * 1.95 + t * .007;
                Vec3 p = center.add(spoke(cur).scale(dist)).add(0, 4.5 + (hub.y - center.y - 4.5) * u +
                    (11.5 + 6.5 * phase) * Math.sin(Math.PI * u) + outer * (1 + phase) * 4.5, 0);
                if (prev != null && p.distanceToSqr(prev) > .001) {
                    line(sink, prev, p, .026 + j * .014, .030 + j * .014, rgba(i % 3 == 0 ? 0xffb89e : 0xb080ff, power * j * .1));
                    if (j == 10) {
                        facet(sink, prev, p, .72 * power, .045, 0x57387f, power);
                        line(sink, prev, p, .16, .022, rgba(0xfff2d2, power));
                    }
                }
                prev = p;
            }
        }
        if (t >= 48 && t <= 114) {
            double sp = ease((t - 48) / 62.0);
            double mAlpha = opacity * (1.0 - ease((t - 104) / 10.0));
            if (mAlpha > 0.04) {
                for (int i = 0; i < 16; i++) {
                    double ang = i * (TWO_PI / 16.0) + sp * 3.4 + t * 0.015;
                    double d = (radius * 0.88) * (1.0 - sp * 0.84);
                    double y = 1.6 + (hub.y - center.y) * sp + 3.2 * Math.sin(sp * Math.PI + i);
                    Vec3 p0 = center.add(spoke(ang).scale(d)).add(0, y, 0);
                    Vec3 p1 = p0.add(spoke(ang + 0.5).scale(1.8)).add(0, 2.6, 0);
                    facet(sink, p0, p1, 0.78 * mAlpha, 0.16 * mAlpha, 0x240c3c, mAlpha * 0.96);
                    line(sink, p0, p1, 0.09 * mAlpha, 0.02, rgba(0xffdf9c, mAlpha * 0.9));
                }
            }
        }

        // 3. Monumental inner-core implosion burst + double relativistic shockwave + twin quasar jets!
        if (t > 108) {
            double burst = ease((t - 108) / 30.0);
            double waveAlpha = opacity * ease((t - 108) / 5.0);
            double waveR = 5.0 + radius * 0.90 * burst;
            double waveR2 = 3.0 + radius * 0.65 * burst;
            for (int i = 0; i < 40; i++) {
                double a0 = i * (TWO_PI / 40.0), a1 = (i + 1) * (TWO_PI / 40.0);
                Vec3 p0 = hub.add(spoke(a0).scale(waveR)), p1 = hub.add(spoke(a1).scale(waveR));
                line(sink, p0, p1, 0.38 * (1.0 - burst * 0.55), 0.38 * (1.0 - burst * 0.55), rgba(0xffe6ff, waveAlpha * 0.95));
                Vec3 q0 = center.add(spoke(a0).scale(waveR2)).add(0, 1.2, 0), q1 = center.add(spoke(a1).scale(waveR2)).add(0, 1.2, 0);
                line(sink, q0, q1, 0.28 * (1.0 - burst * 0.5), 0.28 * (1.0 - burst * 0.5), rgba(0x88f0ff, waveAlpha * 0.88));
                if (i % 2 == 0) {
                    Vec3 axis = spoke(a0).add(0, .20 + .34 * Math.sin(i * 9), 0);
                    Vec3 tip = hub.add(axis.scale(6.0 + radius * .88 * burst));
                    line(sink, tip.subtract(axis.scale(3.5 + burst * 9.5)), tip, .23, .03, rgba(0xffd5ec, waveAlpha));
                }
            }
            // Twin vertical quasar collapse jets anchoring the black hole from floor to ceiling!
            Vec3 skyTop = hub.add(0, 28.0 * (1.0 - release), 0);
            line(sink, center.add(0, 0.4, 0), skyTop, 1.65 * waveAlpha, 0.62 * waveAlpha, rgba(0x280d4f, waveAlpha * 0.78));
            line(sink, center.add(0, 0.4, 0), skyTop, 0.58 * waveAlpha, 0.20 * waveAlpha, rgba(0xfff4d4, waveAlpha * 0.98));
        }
    }

    /**
     * R112 NEW FAMILY_STORM (9 = "Разлом Небес"): 3 accelerating waves of celestial void meteors
     * tearing down from overhead sky rifts onto 1:1 server-matched golden countdown landing rings!
     */
    static void celestialStorm(SealSceneMesh.Sink sink, Vec3 center, double radius, Vec3 heading, double age) {
        if (age < 0 || age >= AbyssalSpecials.STORM_END) return;
        drawStormWave(sink, center, radius, heading, age, 1, AbyssalSpecials.STORM_W1_START, AbyssalSpecials.STORM_W1_STRIKE, AbyssalSpecials.STORM_W1_END);
        drawStormWave(sink, center, radius, heading, age, 2, AbyssalSpecials.STORM_W2_START, AbyssalSpecials.STORM_W2_STRIKE, AbyssalSpecials.STORM_W2_END);
        drawStormWave(sink, center, radius, heading, age, 3, AbyssalSpecials.STORM_W3_START, AbyssalSpecials.STORM_W3_STRIKE, AbyssalSpecials.STORM_W3_END);
    }

    private static void drawStormWave(SealSceneMesh.Sink sink, Vec3 center, double radius, Vec3 heading, double age,
                                      int wave, double startT, double strikeT, double endT) {
        double goneT = endT + 14.0;
        if (age < startT || age > goneT) return;
        List<Vec3> impacts = AbyssalSpecials.stormImpacts(center, radius, heading, wave);
        double warnProg = sat((age - startT) / Math.max(1.0, strikeT - startT));
        double afterStrike = age - strikeT;
        double fade = age <= endT ? ease((age - startT) / 6.0) : (1.0 - ease((age - endT) / 14.0));
        if (fade <= 0.02) return;

        double hitR = AbyssalSpecials.STORM_RADIUS;
        int ringSegs = 16;
        for (int idx = 0; idx < impacts.size(); idx++) {
            Vec3 floor = impacts.get(idx).add(0, 0.16, 0);
            Vec3 skyOrigin = impacts.get(idx).add(Math.cos(idx * 1.7 + wave) * 6.5, 34.0, Math.sin(idx * 1.7 + wave) * 6.5);

            // 1. Crisp 1:1 floor landing zone + shrinking inner countdown ring reaching 0 at exact strike!
            int rimCol = afterStrike >= 0 ? 0xfff0c2 : (wave == 3 ? 0xff70b8 : 0xffd27a);
            double innerR = Math.max(0.25, hitR * (1.0 - warnProg));
            for (int i = 0; i < ringSegs; i++) {
                double a0 = i * (TWO_PI / ringSegs) + age * 0.03;
                double a1 = (i + 1) * (TWO_PI / ringSegs) + age * 0.03;
                line(sink, floor.add(spoke(a0).scale(hitR)), floor.add(spoke(a1).scale(hitR)),
                    0.13 * fade, 0.13 * fade, rgba(rimCol, 0.88 * fade));
                if (afterStrike < 0) {
                    line(sink, floor.add(spoke(a0).scale(innerR)), floor.add(spoke(a1).scale(innerR)),
                        0.09 * fade, 0.09 * fade, rgba(0xd084ff, 0.72 * fade));
                }
            }

            // 2. Jagged overhead sky tear opening above the impact zone
            if (age < strikeT + 8.0) {
                double tearA = fade * (1.0 - ease((age - strikeT) / 8.0));
                double tearR = (2.8 + 2.2 * warnProg) * tearA;
                for (int i = 0; i < 8; i++) {
                    double a0 = i * (TWO_PI / 8.0) - age * 0.08 + idx;
                    double a1 = (i + 1) * (TWO_PI / 8.0) - age * 0.08 + idx;
                    line(sink, skyOrigin.add(spoke(a0).scale(tearR)), skyOrigin.add(spoke(a1).scale(tearR)),
                        0.22 * tearA, 0.22 * tearA, rgba(0xba6cff, 0.92 * tearA));
                }
                if (wave == 3 && idx == impacts.size() - 1) {
                    // Grand overhead zenith sky-crack cross above the final center meteor!
                    for (int arm = 0; arm < 4; arm++) {
                        double aa = arm * (Math.PI * 0.5) + age * 0.04;
                        line(sink, skyOrigin, skyOrigin.add(spoke(aa).scale(tearR * 2.8)),
                            0.28 * tearA, 0.04, rgba(0xffe6a6, 0.96 * tearA));
                    }
                }
            }

            // 3. Plummeting 3D faceted obsidian-amethyst comet accelerating from sky tear to floor!
            if (afterStrike <= 1.5) {
                double fallU = Math.pow(warnProg, 1.65);
                Vec3 cometPos = skyOrigin.lerp(floor.add(0, 0.6, 0), fallU);
                Vec3 tailDir = skyOrigin.subtract(floor).normalize();
                Vec3 tailEnd = cometPos.add(tailDir.scale(5.5 + 4.5 * fallU));
                facet(sink, cometPos.subtract(tailDir.scale(0.9)), cometPos.add(tailDir.scale(1.8)),
                    1.15 * fade, 0.22 * fade, 0x240b3e, 0.98 * fade);
                line(sink, cometPos, tailEnd, 0.42 * fade, 0.04, rgba(0xd868ff, 0.84 * fade));
                line(sink, cometPos, cometPos.add(tailDir.scale(4.2)), 0.19 * fade, 0.02, rgba(0xfff5d8, 0.98 * fade));
            }

            // 4. Cataclysmic impact rupture spire (24m tall!) + expanding shockwave ring on impact
            if (afterStrike >= -1.0 && afterStrike <= 18.0) {
                double impProg = ease((afterStrike + 1.0) / 18.0);
                double impA = ease((afterStrike + 1.0) / 3.0) * (1.0 - ease((afterStrike - 4.0) / 14.0));
                if (impA > 0.03) {
                    double spireH = (wave == 3 && idx == impacts.size() - 1 ? 30.0 : 22.0) * impA;
                    line(sink, floor, floor.add(0, spireH, 0), 1.05 * impA, 0.18 * impA, rgba(0x3a0f70, 0.78 * impA));
                    line(sink, floor, floor.add(0, spireH * 0.92, 0), 0.36 * impA, 0.06 * impA, rgba(0xfff4d6, 0.98 * impA));
                    double blastR = hitR * (0.45 + 1.05 * impProg);
                    for (int i = 0; i < 12; i++) {
                        double a0 = i * (TWO_PI / 12.0), a1 = (i + 1) * (TWO_PI / 12.0);
                        line(sink, floor.add(spoke(a0).scale(blastR)), floor.add(spoke(a1).scale(blastR)),
                            0.24 * impA, 0.24 * impA, rgba(0xffe094, 0.92 * impA));
                    }
                }
            }
        }
    }

    static List<Rail> crossRails(Vec3 center, double radius, double age) {
        if (age < 0 || age >= AbyssalSpecials.CROSS_END || radius < 8 || radius > 128) return List.of();
        boolean wave2 = age >= AbyssalSpecials.CROSS_STRIKE1 + 10;
        double angleOffset = wave2 ? Math.PI * 0.25 : 0.0;
        double warnAt = wave2 ? AbyssalSpecials.CROSS_WARN2 : AbyssalSpecials.CROSS_WARN1;
        double strikeEnd = wave2 ? AbyssalSpecials.CROSS_STRIKE2 : AbyssalSpecials.CROSS_STRIKE1;
        double emerge = rise(age, wave2 ? 65 : 0, warnAt, strikeEnd, wave2 ? 118 : 65);
        if (emerge < 0.08) return List.of();
        var rails = new ArrayList<Rail>(56);
        double maxR = radius * 0.94;
        for (int arm = 0; arm < 4; arm++) {
            double ang = angleOffset + arm * (Math.PI * 0.5);
            double dx = Math.cos(ang), dz = Math.sin(ang);
            for (double d = AbyssalSpecials.CROSS_MIN_R + 3.0; d <= maxR; d += 5.0) {
                double sway = 0.28 * Math.sin(age * 0.18 + d * 0.4 + arm);
                double h = (28.0 * emerge) * (0.86 + 0.14 * Math.sin(d * 0.20));
                Vec3 foot = center.add(dx * d, 0, dz * d);
                rails.add(new Rail(
                        foot,
                        foot.add(-dz * sway, h * 0.34, dx * sway),
                        foot.add(dz * sway, h * 0.72, -dx * sway),
                        foot.add(dx * 0.85, h, dz * 0.85),
                        0.84 * Math.sqrt(emerge),
                        ang));
            }
        }
        return rails;
    }

    static List<Rail> implosionRails(Vec3 center, double radius, double age) {
        if (age < 0 || age >= AbyssalSpecials.IMP_END || radius < 8 || radius > 128) return List.of();
        boolean inner = age >= AbyssalSpecials.IMP_OUTER_END + 1;
        double warnAt = inner ? AbyssalSpecials.IMP_INNER_WARN : AbyssalSpecials.IMP_OUTER_WARN;
        double endAt = inner ? AbyssalSpecials.IMP_INNER_END : AbyssalSpecials.IMP_OUTER_END;
        double emerge = rise(age, inner ? 65 : 0, warnAt, endAt, inner ? 140 : 66);
        if (emerge < 0.08) return List.of();
        double ringR = inner ? AbyssalSpecials.IMP_INNER_MAX * (0.95 - .33 * emerge)
                : radius * .94 - (radius * .94 - AbyssalSpecials.IMP_OUTER_MIN - 4) * emerge;
        int count = inner ? 28 : 44;
        var rails = new ArrayList<Rail>(count);
        for (int i = 0; i < count; i++) {
            double ang = i * (TWO_PI / count) + (inner ? age * 0.032 : -age * 0.016);
            double dx = Math.cos(ang), dz = Math.sin(ang);
            double lean = -(inner ? 7.0 : 10.5) * emerge;
            double h = (30.0 * emerge) * (0.85 + 0.15 * Math.sin(ang * 4.0 + age * 0.2));
            Vec3 foot = center.add(dx * ringR, 0, dz * ringR);
            rails.add(new Rail(
                    foot,
                    foot.add(dx * lean * 0.28, h * 0.35, dz * lean * 0.28),
                    foot.add(dx * lean * 0.68, h * 0.72, dz * lean * 0.68),
                    foot.add(dx * lean, h, dz * lean),
                    0.85 * Math.sqrt(emerge),
                    ang + Math.PI));
        }
        return rails;
    }

    /** Towering artist-textured fracture spires bursting from each active Celestial Storm meteor crater on impact. */
    static List<Rail> stormRails(Vec3 relCenter, double radius, Vec3 heading, double age) {
        if (age < 0 || age >= AbyssalSpecials.STORM_END || radius < 8 || radius > 128) return List.of();
        var rails = new ArrayList<Rail>(36);
        double[][] waves = {
            {1, AbyssalSpecials.STORM_W1_STRIKE, AbyssalSpecials.STORM_W1_END},
            {2, AbyssalSpecials.STORM_W2_STRIKE, AbyssalSpecials.STORM_W2_END},
            {3, AbyssalSpecials.STORM_W3_STRIKE, AbyssalSpecials.STORM_W3_END}
        };
        for (double[] w : waves) {
            double dt = age - w[1];
            if (dt < -2.0 || dt > 16.0) continue;
            double emerge = ease((dt + 2.0) / 4.0) * (1.0 - ease((dt - 5.0) / 11.0));
            if (emerge < 0.08) continue;
            var impacts = AbyssalSpecials.stormImpacts(relCenter, radius, heading, (int) w[0]);
            for (int i = 0; i < impacts.size(); i++) {
                Vec3 foot = impacts.get(i);
                for (int s = 0; s < 3; s++) {
                    double ang = s * (TWO_PI / 3.0) + i * 0.9;
                    double dx = Math.cos(ang), dz = Math.sin(ang);
                    double h = (18.0 + (w[0] == 3 ? 5.0 : 0.0)) * emerge;
                    Vec3 root = foot.add(dx * 1.6, 0, dz * 1.6);
                    rails.add(new Rail(
                        root,
                        root.add(dx * 1.2, h * 0.35, dz * 1.2),
                        root.add(dx * 2.4, h * 0.72, dz * 2.4),
                        root.add(dx * 3.4, h, dz * 3.4),
                        0.72 * Math.sqrt(emerge),
                        ang
                    ));
                }
            }
        }
        return rails;
    }

    static void draw(SubmitNodeCollector out, SealSceneMesh.Sink sink, Vec3 eye, ArenaFrame f, double dt) {
        if (!active(f)) return;
        double age = f.clock().age() + Math.min(4.0, dt);
        Vec3 worldCenter = f.center();
        Vec3 relCenter = worldCenter.subtract(eye);
        double r = f.radius();
        List<Rail> rails;
        if (f.family() == AbyssalSpecials.FAMILY_CROSS) {
            drawCrossRibbons(sink, worldCenter, r, age);
            splitSky(sink, worldCenter, r, age);
            rails = crossRails(relCenter, r, age);
        } else if (f.family() == AbyssalSpecials.FAMILY_IMPLOSION) {
            drawImplosionRibbons(sink, worldCenter, r, age);
            gravityWell(sink, worldCenter, r, age);
            rails = implosionRails(relCenter, r, age);
        } else {
            celestialStorm(sink, worldCenter, r, f.clock().heading(), age);
            rails = stormRails(relCenter, r, f.clock().heading(), age);
        }
        if (rails.isEmpty()) return;
        var faces = faces();
        out.submitCustomGeometry(new PoseStack(), RenderTypes.entityCutout(LastSealLimbRender.ATLAS), (pose, buf) -> {
            var cache = new HashMap<Vec3, Vec3>(64);
            for (var rail : rails) {
                cache.clear();
                for (var face : faces) {
                    var verts = face.vertices();
                    for (var v : verts) if (!cache.containsKey(v.source())) cache.put(v.source(), rail.warp(v.source()));
                    var a = cache.get(verts.getFirst().source());
                    var n = cache.get(verts.get(1).source()).subtract(a).cross(cache.get(verts.get(2).source()).subtract(a)).normalize();
                    for (var v : verts) {
                        Vec3 p = cache.get(v.source());
                        buf.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                                .setColor(-1).setUv(v.u(), v.v())
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
                                .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
                    }
                }
            }
        });
    }

    private static void drawCrossRibbons(SealSceneMesh.Sink sink, Vec3 center, double radius, double age) {
        boolean wave2 = age >= AbyssalSpecials.CROSS_STRIKE1 + 10;
        double angOff = wave2 ? Math.PI * 0.25 : 0.0;
        double warnAt = wave2 ? AbyssalSpecials.CROSS_WARN2 : AbyssalSpecials.CROSS_WARN1;
        double strikeEnd = wave2 ? AbyssalSpecials.CROSS_STRIKE2 : AbyssalSpecials.CROSS_STRIKE1;
        boolean striking = age >= warnAt && age <= strikeEnd;
        double alpha = (.48 + .48 * ease((age - (wave2 ? 65 : 0)) / (warnAt - (wave2 ? 65 : 0)))) * (1 - ease((age - strikeEnd) / ((wave2 ? 118 : 65) - strikeEnd)));
        int fillRgb = striking ? 0xff70d8 : 0x9b46d4;
        int rimRgb = striking ? 0xffe6a3 : 0xd8a8ff;
        double maxR = Math.sqrt(Math.pow(radius * .96, 2) - Math.pow(AbyssalSpecials.CROSS_HALF_WIDTH, 2));
        double hw = AbyssalSpecials.CROSS_HALF_WIDTH;
        Vec3 floor = center.add(0, 0.14, 0);
        if (age >= AbyssalSpecials.CROSS_STRIKE1 && age <= AbyssalSpecials.CROSS_WARN2) {
            double flash = Math.sin(Math.PI * (age - AbyssalSpecials.CROSS_STRIKE1) / (AbyssalSpecials.CROSS_WARN2 - AbyssalSpecials.CROSS_STRIKE1));
            if (flash > 0.05) {
                double fr = radius * 0.42 + 8.0 * flash;
                for (int i = 0; i < 24; i++) {
                    double a0 = i * (TWO_PI / 24.0) + angOff, a1 = (i + 1) * (TWO_PI / 24.0) + angOff;
                    line(sink, floor.add(spoke(a0).scale(fr)), floor.add(spoke(a1).scale(fr)), 0.14, 0.14, rgba(0xffe096, flash * 0.85));
                }
            }
        }
        for (int arm = 0; arm < 4; arm++) {
            double ang = angOff + arm * (Math.PI * 0.5);
            Vec3 d = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            Vec3 s = new Vec3(-d.z, 0, d.x).scale(hw);
            Vec3 p0 = floor.add(d.scale(AbyssalSpecials.CROSS_MIN_R)).add(s);
            Vec3 p1 = floor.add(d.scale(AbyssalSpecials.CROSS_MIN_R)).subtract(s);
            Vec3 p2 = floor.add(d.scale(maxR)).subtract(s);
            Vec3 p3 = floor.add(d.scale(maxR)).add(s);
            sink.face(p0, p1, p2, p3, 0, rgba(fillRgb, alpha * (striking ? 0.58 : 0.28)), true);
            line(sink, p0, p3, 0.15, 0.15, rgba(rimRgb, alpha));
            line(sink, p1, p2, 0.15, 0.15, rgba(rimRgb, alpha));
            line(sink, p0.add(0, 0.04, 0), p3.add(0, 0.04, 0), 0.06, 0.06, rgba(0xffffff, alpha * 0.85));
            line(sink, p1.add(0, 0.04, 0), p2.add(0, 0.04, 0), 0.06, 0.06, rgba(0xffffff, alpha * 0.85));
            line(sink, p0, p1, 0.14, 0.14, rgba(rimRgb, alpha));
            line(sink, p2, p3, 0.16, 0.16, rgba(rimRgb, alpha));
            for (int c = 0; c < 5; c++) {
                double u = 1.0 - (((age * 0.045) + c * 0.2) % 1.0);
                double cd = AbyssalSpecials.CROSS_MIN_R + (maxR - AbyssalSpecials.CROSS_MIN_R) * u;
                double back = Math.min(maxR, cd + 2.8);
                Vec3 tip = floor.add(d.scale(cd)).add(0, 0.08, 0);
                line(sink, floor.add(d.scale(back)).add(s.scale(0.85)), tip, 0.09, 0.05, rgba(0xfff0cc, alpha * 0.9));
                line(sink, floor.add(d.scale(back)).subtract(s.scale(0.85)), tip, 0.09, 0.05, rgba(0xfff0cc, alpha * 0.9));
            }
        }
    }

    private static void drawImplosionRibbons(SealSceneMesh.Sink sink, Vec3 center, double radius, double age) {
        boolean inner = age >= AbyssalSpecials.IMP_OUTER_END + 1;
        double rMin = inner ? 0.01 : AbyssalSpecials.IMP_OUTER_MIN;
        double rMax = inner ? AbyssalSpecials.IMP_INNER_MAX : radius * 0.97;
        double warnAt = inner ? AbyssalSpecials.IMP_INNER_WARN : AbyssalSpecials.IMP_OUTER_WARN;
        double endAt = inner ? AbyssalSpecials.IMP_INNER_END : AbyssalSpecials.IMP_OUTER_END;
        boolean striking = age >= warnAt && age <= endAt;
        double alpha = (.46 + .48 * ease((age - (inner ? 65 : 0)) / (warnAt - (inner ? 65 : 0)))) * (1 - ease((age - endAt) / 20));
        int fillRgb = striking ? 0xe05cff : 0x7b2cbf;
        int rimRgb = striking ? 0xffe296 : 0xcfa0ff;
        Vec3 floor = center.add(0, 0.15, 0);
        int segs = 80;
        for (int i = 0; i < segs; i++) {
            double a0 = i * (TWO_PI / segs), a1 = (i + 1) * (TWO_PI / segs);
            Vec3 d0 = spoke(a0), d1 = spoke(a1);
            Vec3 in0 = floor.add(d0.scale(rMin)), in1 = floor.add(d1.scale(rMin));
            Vec3 out0 = floor.add(d0.scale(rMax)), out1 = floor.add(d1.scale(rMax));
            sink.face(in0, in1, out1, out0, 0, rgba(fillRgb, alpha * (striking ? 0.54 : 0.25)), true);
            line(sink, in0, in1, 0.13, 0.13, rgba(rimRgb, alpha));
            line(sink, out0, out1, 0.16, 0.16, rgba(rimRgb, alpha));
        }
        if (inner && age < AbyssalSpecials.IMP_INNER_WARN) {
            double p = (age - AbyssalSpecials.IMP_OUTER_END) / Math.max(1.0, AbyssalSpecials.IMP_INNER_WARN - AbyssalSpecials.IMP_OUTER_END);
            for (int k = 0; k < 16; k++) {
                double ang = k * (TWO_PI / 16.0) + age * 0.04;
                double rOuter = Math.max(AbyssalSpecials.IMP_INNER_MAX + 2.0, (radius * 0.93) * (1.0 - 0.55 * p));
                double rInner = Math.max(3.0, rOuter - 9.0);
                Vec3 pOut = floor.add(spoke(ang).scale(rOuter)).add(0, 1.8 * Math.sin(p * Math.PI), 0);
                Vec3 pIn = floor.add(spoke(ang + 0.12).scale(rInner)).add(0, 0.25, 0);
                line(sink, pOut, pIn, 0.11, 0.04, rgba(0xffdf99, 0.78 * Math.sin(p * Math.PI + 0.2)));
            }
        }
    }
}
