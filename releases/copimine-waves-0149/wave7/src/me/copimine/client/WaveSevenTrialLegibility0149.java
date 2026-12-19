package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import me.copimine.client.WaveSevenTrialMesh.Face;
import me.copimine.client.WaveSevenTrialMesh.P;
import me.copimine.fabric.WaveSevenCastFrame;
import me.copimine.fabric.WaveSevenCastFrame.Cast;
import me.copimine.fabric.WaveSevenCastFrame.Trace;

/** Additional readable edges; never joins independent signed regions. */
public final class WaveSevenTrialLegibility0149 {
    private static final double EPS = 1e-6;
    private WaveSevenTrialLegibility0149() {}

    public static List<?> decorate(List<?> original, WaveSevenCastFrame frame, double offset, boolean low, Object at) {
        if (frame.mode() != WaveSevenCastFrame.ACTIVE || !Double.isFinite(offset) || offset < 0 || offset > 38
                || !(at instanceof P camera) || !camera.finite()) return original;
        int budget = Math.min(low ? 44 : 84, (low ? 950 : 1600) - original.size());
        if (budget <= 0) return original;
        var added = new ArrayList<Face>(budget);
        for (Cast cast : frame.casts()) {
            double age = cast.age() + offset;
            if (cast.kind() == WaveSevenCastFrame.WARDEN_FRONT && age <= cast.duration() + .35
                    && (cast.phase() == WaveSevenCastFrame.WINDUP || cast.phase() == WaveSevenCastFrame.LIVE))
                front(added, budget, cast, age, camera);
        }
        for (Cast cast : frame.casts()) {
            if (added.size() == budget) break;
            double age = cast.age() + offset;
            if (cast.phase() != WaveSevenCastFrame.WINDUP || age > cast.duration() + .35) continue;
            if (cast.kind() == WaveSevenCastFrame.MAGE_RING || cast.kind() == WaveSevenCastFrame.MAGE_CROWN)
                mage(added, budget, cast, age, camera);
        }
        if (added.isEmpty()) return original;
        var result = new ArrayList<Object>(original);
        result.addAll(added);
        return List.copyOf(result);
    }

    private static void front(List<Face> out, int budget, Cast cast, double age, P camera) {
        boolean live = cast.phase() == WaveSevenCastFrame.LIVE;
        // Matte deepslate-blue while charging, a little lighter on contact. No pulse to white.
        int color = live ? 0xC58FADB0
                : ((int)(112 + 55 * Math.clamp(age / Math.max(1, cast.duration()), 0, 1)) << 24) | 0x75999D;
        for (Trace t : cast.traces()) {
            if (out.size() == budget) return;
            Lane a = Lane.of(t);
            if (a == null || !near(a.at(0, 0), a.at(a.len, 0), camera)) continue;
            for (int side : new int[]{-1, 1}) {
                double jointlyCovered = 0;
                for (Trace adjacent : cast.traces()) {
                    if (adjacent == t) continue;
                    Lane b = Lane.of(adjacent);
                    if (b == null || Math.abs(b.ux - a.ux) > EPS || Math.abs(b.uz - a.uz) > EPS) continue;
                    double dx = b.x - a.x, dz = b.z - a.z;
                    double lateral = side * (-a.uz * dx + a.ux * dz);
                    if (Math.abs(dx * a.ux + dz * a.uz) > .035 || Math.abs(b.y - a.y) > .035
                            || lateral < a.width + b.width - .018 || lateral > a.width + b.width + .04) continue;
                    jointlyCovered = Math.max(jointlyCovered, b.len);
                }
                if (a.len - jointlyCovered > .05) {
                    double outer = side * Math.max(.02, a.width - .012);
                    double inner = side * Math.max(.008, Math.abs(outer) - .055);
                    strip(out, budget, a, jointlyCovered, a.len, Math.min(inner, outer), Math.max(inner, outer), color);
                }
            }
            // One short square-ended band per actual lane end; independent gaps remain open.
            double width = a.width * .70;
            strip(out, budget, a, Math.max(0, a.len - .073), a.len, -width, width, color);
        }
    }

    private static void strip(List<Face> out, int budget, Lane l, double start, double end,
                              double left, double right, int color) {
        add(out, budget, l.at(start, left), l.at(start, right), l.at(end, right), l.at(end, left), color, 1);
    }

    private static void mage(List<Face> out, int budget, Cast cast, double age, P camera) {
        boolean crown = cast.kind() == WaveSevenCastFrame.MAGE_CROWN;
        double charge = Math.clamp(age / Math.max(1, cast.duration()), 0, 1);
        int color = ((int)(108 + charge * 58) << 24) | (crown ? 0xA99A7B : 0x9993AA);
        for (Trace t : cast.traces()) {
            if (out.size() == budget) break;
            var center = new P(t.x(), t.y() + Math.min(.027, t.height() * .1), t.z());
            if (!center.finite() || Math.hypot(t.tx() - t.x(), t.tz() - t.z()) > .03
                    || !near(center, center, camera)) continue;
            double radius = Math.min(t.halfWidth() * .76, crown ? .33 : .26);
            if (radius < .05) continue;
            double x = center.x(), y = center.y(), z = center.z();
            P west = new P(x-radius,y,z), north = new P(x,y,z-radius);
            P east = new P(x+radius,y,z), south = new P(x,y,z+radius);
            if (crown) {
                P inner = new P(x, y + Math.min(.13, t.height() * .22) * (.65 + charge * .35), z);
                add(out, budget, west, south, inner, north, color, 12);
                add(out, budget, south, east, north, inner, color, 12);
            } else {
                // In-plane, separate ring chalk; no imitation Evoker Fangs during release.
                add(out, budget, west, south, east, north, color, 7);
            }
        }
    }

    private static boolean near(P start, P end, P player) {
        P along = end.sub(start);
        double fraction = along.len2() < EPS ? 0 :
                Math.clamp(player.sub(start).dot(along) / along.len2(), 0, 1);
        return start.lerp(end, fraction).sub(player).len2() < 4356;
    }

    private static void add(List<Face> out, int budget, P a, P b, P c, P d, int rgba, int tile) {
        if (out.size() >= budget) return;
        var face = new Face(a, b, c, d, rgba, 2, tile);
        if (face.finite() && face.normal().len2() > .8) out.add(face);
    }

    private record Lane(double x, double y, double z, double ux, double uz, double len, double width) {
        static Lane of(Trace t) {
            double dx = t.tx()-t.x(), dz = t.tz()-t.z(), length = Math.hypot(dx,dz);
            if (!Double.isFinite(length) || length < .03 || Math.abs(t.ty()-t.y()) > .025 || t.halfWidth() < .045) return null;
            return new Lane(t.x(), t.y() + Math.min(.025, t.height() * .16), t.z(), dx/length, dz/length, length, t.halfWidth());
        }
        P at(double distance, double across) { return new P(x + ux * distance - uz * across, y, z + uz * distance + ux * across); }
    }
}
