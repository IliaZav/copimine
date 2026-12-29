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

/** Renders monumental Phase IV arena-scale specials (7=ABYSSAL_CROSS, 8=VOID_IMPLOSION)
 *  using authentic authored kagune spire geometry and floor telegraph ribbons matched 1:1 to server hitboxes. */
final class AbyssalSpecialRenderer {
    private static final double TWO_PI = Math.PI * 2.0;

    static boolean active(ArenaFrame f) {
        return f.phase() == 3 && f.engaged() > 0
                && (f.family() == AbyssalSpecials.FAMILY_CROSS || f.family() == AbyssalSpecials.FAMILY_IMPLOSION);
    }

    static List<Rail> crossRails(Vec3 center, double radius, double age) {
        if (age < 0 || age >= AbyssalSpecials.CROSS_END || radius < 8 || radius > 128) return List.of();
        boolean wave2 = age >= AbyssalSpecials.CROSS_STRIKE1 + 10;
        double angleOffset = wave2 ? Math.PI * 0.25 : 0.0;
        double warnAt = wave2 ? AbyssalSpecials.CROSS_WARN2 : AbyssalSpecials.CROSS_WARN1;
        double strikeEnd = wave2 ? AbyssalSpecials.CROSS_STRIKE2 : AbyssalSpecials.CROSS_STRIKE1;
        double emerge = age < warnAt ? 0.22 + 0.28 * ease(age / Math.max(1.0, warnAt))
                : age <= strikeEnd ? 1.0 : Math.max(0.0, 1.0 - (age - strikeEnd) / 18.0);
        if (emerge < 0.08) return List.of();
        var rails = new ArrayList<Rail>(56);
        double maxR = radius * 0.94;
        for (int arm = 0; arm < 4; arm++) {
            double ang = angleOffset + arm * (Math.PI * 0.5);
            double dx = Math.cos(ang), dz = Math.sin(ang);
            for (double d = AbyssalSpecials.CROSS_MIN_R + 3.0; d <= maxR; d += 5.0) {
                double sway = 0.28 * Math.sin(age * 0.18 + d * 0.4 + arm);
                double h = (6.0 + 16.0 * emerge) * (0.86 + 0.14 * Math.sin(d * 0.20));
                Vec3 foot = center.add(dx * d, 0, dz * d);
                rails.add(new Rail(
                        foot,
                        foot.add(-dz * sway, h * 0.34, dx * sway),
                        foot.add(dz * sway, h * 0.72, -dx * sway),
                        foot.add(dx * 0.85, h, dz * 0.85),
                        Math.min(0.76, 0.42 + 0.34 * emerge),
                        ang));
            }
        }
        return rails;
    }

    static List<Rail> implosionRails(Vec3 center, double radius, double age) {
        if (age < 0 || age >= AbyssalSpecials.IMP_END || radius < 8 || radius > 128) return List.of();
        boolean inner = age > AbyssalSpecials.IMP_OUTER_END;
        double warnAt = inner ? AbyssalSpecials.IMP_INNER_WARN : AbyssalSpecials.IMP_OUTER_WARN;
        double endAt = inner ? AbyssalSpecials.IMP_INNER_END : AbyssalSpecials.IMP_OUTER_END;
        double emerge = age < warnAt ? 0.20 + 0.30 * ease(age / Math.max(1.0, warnAt))
                : age <= endAt ? 1.0 : Math.max(0.0, 1.0 - (age - endAt) / 18.0);
        if (emerge < 0.08) return List.of();
        double ringR = inner ? AbyssalSpecials.IMP_INNER_MAX * 0.72 : (AbyssalSpecials.IMP_OUTER_MIN + radius * 0.94) * 0.5;
        int count = inner ? 28 : 44;
        var rails = new ArrayList<Rail>(count);
        for (int i = 0; i < count; i++) {
            double ang = i * (TWO_PI / count) + (inner ? age * 0.032 : -age * 0.016);
            double dx = Math.cos(ang), dz = Math.sin(ang);
            double lean = inner ? -2.2 : 1.8;
            double h = (7.0 + 17.0 * emerge) * (0.85 + 0.15 * Math.sin(ang * 4.0 + age * 0.2));
            Vec3 foot = center.add(dx * ringR, 0, dz * ringR);
            rails.add(new Rail(
                    foot,
                    foot.add(dx * lean * 0.28, h * 0.35, dz * lean * 0.28),
                    foot.add(dx * lean * 0.68, h * 0.72, dz * lean * 0.68),
                    foot.add(dx * lean, h, dz * lean),
                    Math.min(0.80, 0.44 + 0.36 * emerge),
                    ang + Math.PI));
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
            rails = crossRails(relCenter, r, age);
        } else {
            drawImplosionRibbons(sink, worldCenter, r, age);
            rails = implosionRails(relCenter, r, age);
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
        double alpha = striking ? 0.96 : 0.42 + 0.45 * ease(age / Math.max(1.0, warnAt));
        int fillRgb = striking ? 0xff70d8 : 0x9b46d4;
        int rimRgb = striking ? 0xffe6a3 : 0xd8a8ff;
        double maxR = radius * 0.96;
        double hw = AbyssalSpecials.CROSS_HALF_WIDTH;
        Vec3 floor = center.add(0, 0.14, 0);
        // 45-degree twist floor flash ring when switching between Wave 1 and Wave 2
        if (age >= AbyssalSpecials.CROSS_STRIKE1 && age <= AbyssalSpecials.CROSS_WARN2) {
            double flash = 1.0 - Math.abs((age - (AbyssalSpecials.CROSS_STRIKE1 + 14.0)) / 14.0);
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
            // Inward-moving energy chevrons surging along each corridor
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
        boolean inner = age > AbyssalSpecials.IMP_OUTER_END;
        double rMin = inner ? 0.5 : AbyssalSpecials.IMP_OUTER_MIN;
        double rMax = inner ? AbyssalSpecials.IMP_INNER_MAX : radius * 0.97;
        double warnAt = inner ? AbyssalSpecials.IMP_INNER_WARN : AbyssalSpecials.IMP_OUTER_WARN;
        double endAt = inner ? AbyssalSpecials.IMP_INNER_END : AbyssalSpecials.IMP_OUTER_END;
        boolean striking = age >= warnAt && age <= endAt;
        double alpha = striking ? 0.94 : 0.40 + 0.46 * ease(age / Math.max(1.0, warnAt));
        int fillRgb = striking ? 0xe05cff : 0x7b2cbf;
        int rimRgb = striking ? 0xffe296 : 0xcfa0ff;
        Vec3 floor = center.add(0, 0.15, 0);
        int segs = 36;
        for (int i = 0; i < segs; i++) {
            double a0 = i * (TWO_PI / segs), a1 = (i + 1) * (TWO_PI / segs);
            Vec3 d0 = spoke(a0), d1 = spoke(a1);
            Vec3 in0 = floor.add(d0.scale(rMin)), in1 = floor.add(d1.scale(rMin));
            Vec3 out0 = floor.add(d0.scale(rMax)), out1 = floor.add(d1.scale(rMax));
            sink.face(in0, in1, out1, out0, 0, rgba(fillRgb, alpha * (striking ? 0.54 : 0.25)), true);
            line(sink, in0, in1, 0.13, 0.13, rgba(rimRgb, alpha));
            line(sink, out0, out1, 0.16, 0.16, rgba(rimRgb, alpha));
        }
        // Inward gravity pull arcs sweeping from R=54 to R=24 between outer hit and inner detonation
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
