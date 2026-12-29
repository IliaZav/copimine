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

/** Renders Phase IV arena-scale specials (7=ABYSSAL_CROSS, 8=VOID_IMPLOSION) using authentic
 *  authored kagune spire geometry and crisp floor telegraph ribbons matched 1:1 to server hitboxes. */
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
        double emerge = age < warnAt ? 0.18 + 0.24 * ease(age / Math.max(1.0, warnAt))
                : age <= strikeEnd ? 1.0 : Math.max(0.0, 1.0 - (age - strikeEnd) / 18.0);
        if (emerge < 0.08) return List.of();
        var rails = new ArrayList<Rail>(48);
        double maxR = radius * 0.94;
        for (int arm = 0; arm < 4; arm++) {
            double ang = angleOffset + arm * (Math.PI * 0.5);
            double dx = Math.cos(ang), dz = Math.sin(ang);
            for (double d = AbyssalSpecials.CROSS_MIN_R + 3.0; d <= maxR; d += 5.5) {
                double sway = 0.25 * Math.sin(age * 0.18 + d * 0.4 + arm);
                double h = (4.5 + 11.5 * emerge) * (0.85 + 0.15 * Math.sin(d * 0.22));
                Vec3 foot = center.add(dx * d, 0, dz * d);
                rails.add(new Rail(
                        foot,
                        foot.add(-dz * sway, h * 0.34, dx * sway),
                        foot.add(dz * sway, h * 0.72, -dx * sway),
                        foot.add(dx * 0.65, h, dz * 0.65),
                        Math.min(0.62, 0.36 + 0.26 * emerge),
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
        double emerge = age < warnAt ? 0.16 + 0.26 * ease(age / Math.max(1.0, warnAt))
                : age <= endAt ? 1.0 : Math.max(0.0, 1.0 - (age - endAt) / 18.0);
        if (emerge < 0.08) return List.of();
        double ringR = inner ? AbyssalSpecials.IMP_INNER_MAX * 0.72 : (AbyssalSpecials.IMP_OUTER_MIN + radius * 0.94) * 0.5;
        int count = inner ? 24 : 36;
        var rails = new ArrayList<Rail>(count);
        for (int i = 0; i < count; i++) {
            double ang = i * (TWO_PI / count) + (inner ? age * 0.03 : -age * 0.015);
            double dx = Math.cos(ang), dz = Math.sin(ang);
            double lean = inner ? -1.4 : 1.4;
            double h = (5.0 + 12.5 * emerge) * (0.85 + 0.15 * Math.sin(ang * 4.0 + age * 0.2));
            Vec3 foot = center.add(dx * ringR, 0, dz * ringR);
            rails.add(new Rail(
                    foot,
                    foot.add(dx * lean * 0.25, h * 0.35, dz * lean * 0.25),
                    foot.add(dx * lean * 0.65, h * 0.72, dz * lean * 0.65),
                    foot.add(dx * lean, h, dz * lean),
                    Math.min(0.68, 0.40 + 0.28 * emerge),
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
        double alpha = striking ? 0.92 : 0.38 + 0.42 * ease(age / Math.max(1.0, warnAt));
        int fillRgb = striking ? 0xff70d8 : 0x9b46d4;
        int rimRgb = striking ? 0xffe6a3 : 0xd8a8ff;
        double maxR = radius * 0.96;
        double hw = AbyssalSpecials.CROSS_HALF_WIDTH;
        Vec3 floor = center.add(0, 0.14, 0);
        for (int arm = 0; arm < 4; arm++) {
            double ang = angOff + arm * (Math.PI * 0.5);
            Vec3 d = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            Vec3 s = new Vec3(-d.z, 0, d.x).scale(hw);
            Vec3 p0 = floor.add(d.scale(AbyssalSpecials.CROSS_MIN_R)).add(s);
            Vec3 p1 = floor.add(d.scale(AbyssalSpecials.CROSS_MIN_R)).subtract(s);
            Vec3 p2 = floor.add(d.scale(maxR)).subtract(s);
            Vec3 p3 = floor.add(d.scale(maxR)).add(s);
            sink.face(p0, p1, p2, p3, 0, rgba(fillRgb, alpha * (striking ? 0.52 : 0.24)), true);
            line(sink, p0, p3, 0.12, 0.12, rgba(rimRgb, alpha));
            line(sink, p1, p2, 0.12, 0.12, rgba(rimRgb, alpha));
            line(sink, p0, p1, 0.12, 0.12, rgba(rimRgb, alpha));
            line(sink, p2, p3, 0.14, 0.14, rgba(rimRgb, alpha));
        }
    }

    private static void drawImplosionRibbons(SealSceneMesh.Sink sink, Vec3 center, double radius, double age) {
        boolean inner = age > AbyssalSpecials.IMP_OUTER_END;
        double rMin = inner ? 0.5 : AbyssalSpecials.IMP_OUTER_MIN;
        double rMax = inner ? AbyssalSpecials.IMP_INNER_MAX : radius * 0.97;
        double warnAt = inner ? AbyssalSpecials.IMP_INNER_WARN : AbyssalSpecials.IMP_OUTER_WARN;
        double endAt = inner ? AbyssalSpecials.IMP_INNER_END : AbyssalSpecials.IMP_OUTER_END;
        boolean striking = age >= warnAt && age <= endAt;
        double alpha = striking ? 0.90 : 0.36 + 0.44 * ease(age / Math.max(1.0, warnAt));
        int fillRgb = striking ? 0xe05cff : 0x7b2cbf;
        int rimRgb = striking ? 0xffe296 : 0xcfa0ff;
        Vec3 floor = center.add(0, 0.15, 0);
        int segs = 36;
        for (int i = 0; i < segs; i++) {
            double a0 = i * (TWO_PI / segs), a1 = (i + 1) * (TWO_PI / segs);
            Vec3 d0 = spoke(a0), d1 = spoke(a1);
            Vec3 in0 = floor.add(d0.scale(rMin)), in1 = floor.add(d1.scale(rMin));
            Vec3 out0 = floor.add(d0.scale(rMax)), out1 = floor.add(d1.scale(rMax));
            sink.face(in0, in1, out1, out0, 0, rgba(fillRgb, alpha * (striking ? 0.48 : 0.22)), true);
            line(sink, in0, in1, 0.11, 0.11, rgba(rimRgb, alpha));
            line(sink, out0, out1, 0.13, 0.13, rgba(rimRgb, alpha));
        }
    }
}
