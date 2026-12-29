package me.copimine.client;

import java.util.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.ArenaFrame;
import me.copimine.fabric.PhaseFourRingMath;
import me.copimine.fabric.SealSpellShape;
import static me.copimine.client.AstralVault.*;
import static me.copimine.client.SealSceneKaguneMesh.*;

/** One batch per wave. Both wave directions use the same accessible sectors as server contact,
 *  with crisp glowing ground-fracture bands strictly matching SealSpellShape.ringBand,
 *  R112 lateral energy lightning filaments between artist tentacles, and bright safe-lane beacons. */
final class ArtistWave {
    private static final double GAP = .38;
    static int perArc(double radius) { return Math.max(1, (int) Math.ceil((Math.PI - 2 * GAP) * radius / 1.05)); }
    static boolean active(ArenaFrame frame) { return frame.phase() == 3 && frame.engaged() > 0 && frame.family() == 2; }
    static List<Rail> rails(Vec3 center, double limit, double axis, double age) {
        if (age < 0 || age >= 192 || limit < 4 || limit > 128) return List.of();
        int wave = (int) (age / 64) + 1;
        double local = age % 64;
        double t = PhaseFourRingMath.visualAge(local, wave);
        var band = SealSpellShape.ringBand(limit, t);
        double radius = (band.inner() + band.outer()) * .5;
        int count = perArc(radius);
        var rails = new ArrayList<Rail>(2 * count);
        for (int half = 0; half < 2; half++) for (int i = 0; i < count; i++) {
            double a = axis + half * Math.PI + GAP + (i + .5) * (Math.PI - 2 * GAP) / count;
            double dx = Math.cos(a), dz = Math.sin(a);
            double beat = age * .12 + 7 * a;
            double h = 14.2 + 1.35 * (1 + Math.sin(beat));
            double lean = Math.min(radius * .04, 1.35) * (wave == 2 ? -1 : 1);
            double sway = .32 * Math.sin(beat + 1);
            Vec3 foot = center.add(dx * radius, 0, dz * radius);
            rails.add(new Rail(foot, foot.add(-dz * sway, h * .32, dx * sway),
                foot.add(-dx * lean * .6 + dz * sway, h * .71, -dz * lean * .6 - dx * sway),
                foot.add(dx * lean, h, dz * lean), Math.min(.53, radius * .32), a));
        }
        return rails;
    }
    static void draw(SubmitNodeCollector out, SealSceneMesh.Sink sink, Vec3 eye, ArenaFrame f, double dt) {
        if (!active(f)) return;
        var clock = f.clock();
        var axis = clock.heading();
        double age = clock.age() + Math.min(4, dt) - clock.wind();
        if (age < 0 || age >= clock.active()) return;
        double axisAng = Math.atan2(axis.z, axis.x);
        if (sink != null && age < 192) {
            int wave = (int) (age / 64) + 1;
            double t = PhaseFourRingMath.visualAge(age % 64, wave);
            var band = SealSpellShape.ringBand(f.radius(), t);
            double midR = (band.inner() + band.outer()) * 0.5;
            Vec3 floor = f.center().add(0, 0.14, 0);
            int hue = wave == 2 ? 0xff6ec0 : 0xc864ff;
            int arcCol = wave == 2 ? 0xffe4a0 : 0x86eeff;
            int segs = 24;
            for (int half = 0; half < 2; half++) {
                for (int i = 0; i < segs; i++) {
                    double a0 = axisAng + half * Math.PI + GAP + (Math.PI - 2 * GAP) * (i / (double) segs);
                    double a1 = axisAng + half * Math.PI + GAP + (Math.PI - 2 * GAP) * ((i + 1) / (double) segs);
                    Vec3 in0 = floor.add(spoke(a0).scale(band.inner())), in1 = floor.add(spoke(a1).scale(band.inner()));
                    Vec3 out0 = floor.add(spoke(a0).scale(band.outer())), out1 = floor.add(spoke(a1).scale(band.outer()));
                    sink.face(in0, in1, out1, out0, 0, rgba(hue, 0.38), true);
                    line(sink, in0, in1, 0.12, 0.12, rgba(0xffe4a8, 0.92));
                    line(sink, out0, out1, 0.14, 0.14, rgba(0xffe4a8, 0.95));
                    // R112: Elevated lateral lightning filaments crackling across the 15m wall of artist tentacles!
                    if (i % 2 == 0) {
                        double yLow = 3.4 + 0.7 * Math.sin(age * 0.25 + i * 1.3 + half);
                        double yHi = 8.8 + 1.1 * Math.cos(age * 0.22 + i * 1.7);
                        line(sink, floor.add(spoke(a0).scale(midR)).add(0, yLow, 0),
                            floor.add(spoke(a1).scale(midR)).add(0, yLow + 0.4, 0), 0.11, 0.08, rgba(arcCol, 0.85));
                        line(sink, floor.add(spoke(a0).scale(midR)).add(0, yHi, 0),
                            floor.add(spoke(a1).scale(midR)).add(0, yHi - 0.5, 0), 0.08, 0.05, rgba(0xfff4d8, 0.78));
                    }
                }
                // R112: Crisp emerald-gold safe-corridor edge beacons at GAP borders so escape lanes read clearly across R=58
                for (int edge = 0; edge < 2; edge++) {
                    double ga = axisAng + half * Math.PI + (edge == 0 ? GAP : Math.PI - GAP);
                    Vec3 bBase = floor.add(spoke(ga).scale(midR));
                    line(sink, bBase, bBase.add(0, 5.5, 0), 0.15, 0.03, rgba(0x7effc8, 0.88));
                }
            }
        }
        var rails = rails(f.center().subtract(eye), f.radius(), axisAng, age);
        if (rails.isEmpty()) return;
        var faces = faces();
        out.submitCustomGeometry(new PoseStack(), RenderTypes.entityCutout(LastSealLimbRender.ATLAS), (pose, buf) -> {
            var cache = new HashMap<Vec3, Vec3>(64);
            for (var rail : rails) {
                cache.clear();
                for (var face : faces) {
                    var vertices = face.vertices();
                    for (var v : vertices) if (!cache.containsKey(v.source())) cache.put(v.source(), rail.warp(v.source()));
                    var a = cache.get(vertices.getFirst().source());
                    var n = cache.get(vertices.get(1).source()).subtract(a).cross(cache.get(vertices.get(2).source()).subtract(a)).normalize();
                    for (var v : vertices) {
                        Vec3 p = cache.get(v.source());
                        buf.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(-1).setUv(v.u(), v.v())
                           .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
                    }
                }
            }
        });
    }
}
