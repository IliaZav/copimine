package me.copimine.client;

import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.*;
import me.copimine.client.SealSceneMesh.Sink;
import static me.copimine.client.AstralVault.*;

/** The articulated mantle never owns collision. Real ground carriers remain separate.
 *  R112: upgrades the 3 rotating R=58 perimeter rift sectors with towering 18m erupting crystal-obsidian
 *  jaws & sweeping convergence surges while keeping exact 1:1 VaultSector.contains hit footprint. */
final class Sovereign {
    static double power(SealClock q, double dt) {
        double t = q.age() + dt;
        return ease(t / Math.max(1, q.wind())) * (1 - ease((t - q.wind() - q.active()) / Math.max(1, q.recover())));
    }
    static void mantle(Sink s, Vec3 base, double yaw, double h, double time, double emerge, int family,
                       SealClock q, double dt, double alpha) {
        // A server stage has four actual sockets. SealBodySweepClient and its owner-backed
        // rails render each once with the artist mesh. Never emit duplicate overlay wings here.
    }
    static double bell(double t, double peak, double width) {
        double f = (t - peak) / width;
        return Math.exp(-f * f);
    }
    static void sectors(Sink sink, ArenaFrame f, double dt, double fade) {
        double t = VaultSector.age(f.engaged()) + dt;
        if (t < VaultSector.WIND || t > VaultSector.END) return;
        double k = ease((t - VaultSector.WIND) / 10) * (1 - ease((t - VaultSector.HIT) / 34));
        double alpha = k * fade;
        if (alpha < .01) return;
        double r = f.radius(), rise = bell(t, VaultSector.HIT, 7), charge = ease((t - VaultSector.WIND) / 76);
        double near = VaultSector.INNER * r, far = VaultSector.OUTER * r;
        Vec3 floor = f.center().add(0, .126, 0);
        int hue = 0xb870e8;
        int rimGold = 0xffe4a8;
        for (int i = 0; i < 3; i++) {
            double a = VaultSector.bearing(f.generation(), f.engaged(), i);
            Vec3 prev = null, prevRim = null;
            for (int j = 0; j <= 8; j++) {
                var d = spoke(a + VaultSector.ARC * (j / 4. - 1));
                var inner = floor.add(d.scale(near));
                var outer = floor.add(d.scale(far));
                if (j > 0) {
                    line(sink, prev, inner, .095, .095, rgba(hue, alpha));
                    line(sink, prev.add(0, .035, 0), inner.add(0, .035, 0), .048, .048, rgba(0xfff0ff, alpha * .90));
                    line(sink, prevRim, outer, .15, .15, rgba(hue, alpha));
                    line(sink, prevRim.add(0, .04, 0), outer.add(0, .04, 0), .062, .062, rgba(rimGold, alpha * .92));
                    sink.face(prev, inner, outer, prevRim, 0, rgba(hue, alpha * (.11 + .10 * charge + .28 * rise)), true);
                    // Sweeping convergence front rushing inward from rim to near arc
                    Vec3 sweepA = prevRim.lerp(prev, charge), sweepB = outer.lerp(inner, charge);
                    line(sink, sweepA, sweepB, .20, .20, rgba(rimGold, alpha * (.68 + .32 * rise)));
                    line(sink, sweepA.add(0, .15, 0), sweepB.add(0, .15, 0), .07, .07, rgba(0xffffff, alpha * (.55 + .45 * rise)));
                }
                if (j == 0 || j == 8) {
                    line(sink, inner, outer, .15, .15, rgba(hue, alpha));
                    line(sink, inner.add(0, .04, 0), outer.add(0, .04, 0), .055, .055, rgba(rimGold, alpha * .85));
                } else if (j == 4) {
                    line(sink, inner, outer, .09, .09, rgba(0xefd0ff, alpha * (.52 + .48 * charge)));
                }
                // Descending obsidian fracture jaw hovering over outer sector before slamming on HIT
                var hinge = outer.add(0, 15.5 + 2.8 * Math.cos(j * .78), 0);
                var point = outer.lerp(inner, .34).add(0, 8.2 - 8.1 * rise, 0);
                facet(sink, hinge, point, .68, .018, 0x38114d, alpha);
                line(sink, hinge.add(0, 1.3, 0), point, .26, .045, rgba(hue, alpha));
                if (rise > .035) {
                    // Towering 18m erupting crystal-obsidian fracture spires & blinding inward discharge curtain
                    line(sink, inner, outer.add(0, 9.8 * rise, 0), .13, .42, rgba(0xfff0d6, alpha * rise));
                    if (j % 2 == 0) {
                        Vec3 midPt = outer.lerp(inner, 0.42);
                        facet(sink, outer, outer.add(0, 17.5 * rise, 0), .72, .05, 0x7a28b8, alpha * rise);
                        line(sink, outer, outer.add(0, 18.2 * rise, 0), .18, .025, rgba(rimGold, alpha * rise));
                        facet(sink, midPt, midPt.add(0, 11.5 * rise, 0), .48, .035, 0x2c0e44, alpha * rise);
                    }
                }
                prev = inner;
                prevRim = outer;
            }
        }
    }
}
