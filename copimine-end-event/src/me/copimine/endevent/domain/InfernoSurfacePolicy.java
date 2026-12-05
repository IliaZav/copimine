package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/** Plans one connected safe route through the eligible Overload floor. */
public final class InfernoSurfacePolicy {
    public static final double HOT_SHARE = 0.80D;
    public static final double SAFE_SHARE = 1.0D - HOT_SHARE;

    private InfernoSurfacePolicy() {}

    public record Surface(int allowed, int hot, int safe, Set<InfernoArenaLifecyclePolicy.Cell> hotCells) {
        public Surface { hotCells = Set.copyOf(hotCells); }

        public double safeShare() { return allowed == 0 ? 0D : (double) safe / allowed; }
        public double hotShare() { return allowed == 0 ? 0D : (double) hot / allowed; }

        public boolean meetsApprovedRatio() {
            return allowed > 0 && hot == Math.round(allowed * HOT_SHARE);
        }
    }

    private record Point(int x, int z) {
        List<Point> neighbours() {
            return List.of(new Point(x - 1, z), new Point(x + 1, z),
                    new Point(x, z - 1), new Point(x, z + 1));
        }
    }

    public static boolean isRouteNetwork(int x, int z, int coreX, int coreZ, int radius) {
        return x == coreX && z == coreZ
                || InfernoArenaLifecyclePolicy.traversalLane(x - coreX, z - coreZ, radius);
    }

    public static boolean isPermanentSafe(InfernoArenaLifecyclePolicy.Cell cell,
                                          int coreX, int coreZ, int radius) {
        return cell == null || cell.core() || cell.protectedBlock() || cell.playerPlaced();
    }

    public static Surface paint(List<InfernoArenaLifecyclePolicy.Cell> cells, int coreX,
                                int coreZ, int radius) {
        Map<Point, InfernoArenaLifecyclePolicy.Cell> walkable = new HashMap<>();
        Set<InfernoArenaLifecyclePolicy.Cell> hot = new HashSet<>();
        for (InfernoArenaLifecyclePolicy.Cell cell : cells) {
            if (cell == null || !cell.solid() || cell.liquid() || cell.core()) continue;
            Point point = new Point(cell.x(), cell.z());
            walkable.put(point, cell);
            if (!isPermanentSafe(cell, coreX, coreZ, radius)) hot.add(cell);
        }
        int allowed = hot.size();
        int safeBudget = allowed - (int) Math.round(allowed * HOT_SHARE);
        // Favour a cross with a bypass around the Core. Each new route cell
        // must touch an existing one, including when obstacles split an arm.
        Comparator<Point> routeOrder = Comparator
                .comparingInt((Point point) -> Math.max(Math.abs(point.x() - coreX), Math.abs(point.z() - coreZ)) <= 1
                        ? 0 : isRouteNetwork(point.x(), point.z(), coreX, coreZ, radius) ? 1 : 2)
                .thenComparingInt(point -> Math.min(Math.abs(point.x() - coreX), Math.abs(point.z() - coreZ)))
                .thenComparingInt(point -> Math.abs(point.x() - coreX) + Math.abs(point.z() - coreZ))
                .thenComparingInt(Point::x).thenComparingInt(Point::z);
        Point start = walkable.keySet().stream().min(Comparator
                .comparingInt((Point point) -> Math.abs(point.x() - coreX) + Math.abs(point.z() - coreZ))
                .thenComparing(Point::x).thenComparing(Point::z)).orElse(null);
        PriorityQueue<Point> frontier = new PriorityQueue<>(routeOrder);
        Set<Point> seen = new HashSet<>();
        if (start != null) {
            frontier.add(start);
            seen.add(start);
        }
        while (safeBudget > 0 && !frontier.isEmpty()) {
            Point next = frontier.remove();
            if (hot.remove(walkable.get(next))) safeBudget--;
            for (Point near : next.neighbours()) {
                if (walkable.containsKey(near) && seen.add(near)) frontier.add(near);
            }
        }
        return new Surface(allowed, hot.size(), allowed - hot.size(), hot);
    }

    public static boolean isHot(InfernoArenaLifecyclePolicy.Cell cell, int coreX, int coreZ,
                                int radius, Surface surface) {
        return cell != null && surface != null && surface.hotCells().contains(cell);
    }

    public static boolean isSafe(InfernoArenaLifecyclePolicy.Cell cell, int coreX, int coreZ,
                                 int radius, Surface surface) {
        return !isHot(cell, coreX, coreZ, radius, surface);
    }

    public static String describe(Surface surface) {
        return "OVERLOAD_SURFACE allowed=" + surface.allowed()
                + " hot=" + surface.hot() + " safe=" + surface.safe()
                + " hot_share=" + String.format(java.util.Locale.ROOT, "%.3f", surface.hotShare())
                + " approved=" + HOT_SHARE
                + " static=true";
    }

    public static double safeShare() { return SAFE_SHARE; }

    public static Set<String> routeVocabulary() {
        return Set.of("traversal_lane", "core_pad", "protected_pad");
    }
}
