package me.copimine.fabric.event;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.WaveSevenCastFrame.Trace;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** FRONT's signed horizontal strips. An opening during the warning never grows the cast. */
public final class WaveSevenFrontFootprint {
    private static final double EPS = 1e-6;
    private WaveSevenFrontFootprint() {}

    public static List<Trace> intersection(List<Trace> warning, List<Trace> current) {
        var kept = new ArrayList<Trace>();
        for (Trace announced : warning) {
            double length = Math.hypot(announced.tx() - announced.x(), announced.tz() - announced.z());
            if (!Double.isFinite(length) || length < EPS || Math.abs(announced.ty() - announced.y()) > EPS) continue;
            double ux = (announced.tx() - announced.x()) / length;
            double uz = (announced.tz() - announced.z()) / length;
            Trace best = null;
            double max = 0;
            for (Trace candidate : current) {
                if (Math.abs(announced.x() - candidate.x()) > EPS || Math.abs(announced.y() - candidate.y()) > EPS
                        || Math.abs(announced.z() - candidate.z()) > EPS || Math.abs(candidate.ty() - candidate.y()) > EPS) continue;
                double dx = candidate.tx() - candidate.x(), dz = candidate.tz() - candidate.z();
                if (Math.abs(ux * dz - uz * dx) > EPS) continue;
                double overlap = Math.min(length, dx * ux + dz * uz);
                if (!Double.isFinite(overlap) || overlap <= Math.max(EPS, max)) continue;
                float width = Math.min(announced.halfWidth(), candidate.halfWidth());
                float height = Math.min(announced.height(), candidate.height());
                if (width <= 0 || height <= 0) continue;
                max = overlap;
                best = new Trace(announced.x(), announced.y(), announced.z(),
                        announced.x() + ux * overlap, announced.y(), announced.z() + uz * overlap, width, height);
            }
            if (best != null) kept.add(best);
        }
        return List.copyOf(kept);
    }

    public static boolean sameDeck(ServerLevel level, ArenaConfig arena, Vec3 origin, Vec3 target) {
        return WaveSevenTrialTerrain.deck(level, arena, origin, target);
    }

    public static boolean contains(List<Trace> strips, double x, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(z)) return false;
        for (Trace t : strips) {
            double dx = t.tx() - t.x(), dz = t.tz() - t.z(), len = Math.hypot(dx, dz);
            if (!Double.isFinite(len) || len <= EPS) continue;
            double ox = x - t.x(), oz = z - t.z();
            double along = (dx * ox + dz * oz) / len;
            double cross = (dx * oz - dz * ox) / len;
            if (along >= -EPS && along <= len + EPS && Math.abs(cross) <= t.halfWidth() + EPS) return true;
        }
        return false;
    }
}
