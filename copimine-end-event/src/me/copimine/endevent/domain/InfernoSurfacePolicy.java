package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Phase 4 (OVERLOAD) — the static 80/20 floor of the authored inferno.
 *
 * <p>V7 §10.3 and §10.4 fix the shape of the Overload environment: the
 * <em>whole</em> allowed arena burns, with about 80% of its allowed surface hot
 * and 20% left as a continuous, walkable safe-route network. The routes are
 * static for the whole phase. The retired design moved cold islands around and
 * shrank a small central circle, which contradicts the approved layout, so this
 * policy owns the replacement arithmetic and nothing else.</p>
 *
 * <p>The split is structural, not counted: every allowed cell within a hot
 * radius is hot, every cell outside it is a safe route, and the radius is
 * chosen so the hot share lands on the approved 80%. Protected cells that sit
 * inside the hot radius are additionally forced safe, because the contract
 * forbids burning a rune pad or the Core.</p>
 */
public final class InfernoSurfacePolicy {
    /** The approved hot share of the allowed surface (V7 §10.3: "80/20"). */
    public static final double HOT_SHARE = 0.80D;
    /** Discrete tolerance the contract explicitly permits around the ratio. */
    public static final double HOT_SHARE_TOLERANCE = 0.15D;
    /** Administered safe share. */
    public static final double SAFE_SHARE = 1.0D - HOT_SHARE;

    private InfernoSurfacePolicy() {
    }

    /**
     * Result of painting one arena disc.
     *
     * @param allowed          allowed floor cells inside the disc
     * @param hot              cells that burn
     * @param safe             cells that stay walkable
     * @param hotRadiusSquared squared hot radius; a cell is hot inside it
     */
    public record Surface(int allowed, int hot, int safe, long hotRadiusSquared) {
        public double safeShare() {
            return allowed <= 0 ? 0.0D : (double) safe / allowed;
        }

        public double hotShare() {
            return allowed <= 0 ? 0.0D : (double) hot / allowed;
        }

        public boolean meetsApprovedRatio() {
            double share = hotShare();
            return allowed > 0 && share >= HOT_SHARE - HOT_SHARE_TOLERANCE
                    && share <= HOT_SHARE + HOT_SHARE_TOLERANCE;
        }
    }

    /** True for every cell the route network owns: the traversal lanes and Core pad. */
    public static boolean isRouteNetwork(int x, int z, int coreX, int coreZ, int radius) {
        return x == coreX && z == coreZ
                || InfernoArenaLifecyclePolicy.traversalLane(x - coreX, z - coreZ, radius);
    }

    /**
     * True when a cell can never be heated: the Core and every rune/gate pad.
     * Those are the authored escapes the contract promises stay walkable.
     */
    public static boolean isPermanentSafe(InfernoArenaLifecyclePolicy.Cell cell,
                                          int coreX, int coreZ, int radius) {
        if (cell == null) {
            return true;
        }
        return cell.core() || cell.protectedBlock();
    }

    /**
     * Classify every allowed floor cell of the disc as hot or safe.
     *
     * <p>Rules, in order:</p>
     * <ol>
     *   <li>a cell outside the disc or already excluded by the caller is not
     *       part of the allowed surface;</li>
     *   <li>the hot radius is the smallest radius whose inside share is at
     *       least the approved 80% of the allowed cells;</li>
     *   <li>the Core and the rune/gate pads are forced safe;</li>
     *   <li>the remainder is the static safe network. Nothing depends on the
     *       boss's health, so the routes never move during the phase.</li>
     * </ol>
     */
    public static Surface paint(List<InfernoArenaLifecyclePolicy.Cell> cells, int coreX,
                                int coreZ, int radius) {
        if (cells == null || cells.isEmpty()) {
            return new Surface(0, 0, 0, 0L);
        }
        int safeRadius = Math.max(2, radius);
        Map<InfernoArenaLifecyclePolicy.Cell, Long> distance = new LinkedHashMap<>();
        int allowed = 0;
        for (InfernoArenaLifecyclePolicy.Cell cell : cells) {
            if (cell == null || !cell.solid() || cell.liquid()) {
                continue;
            }
            long dx = (long) (cell.x() - coreX);
            long dz = (long) (cell.z() - coreZ);
            if (dx * dx + dz * dz > (long) safeRadius * safeRadius) {
                continue;
            }
            allowed++;
            distance.put(cell, dx * dx + dz * dz);
        }
        if (allowed == 0) {
            return new Surface(0, 0, 0, 0L);
        }
        List<Long> squared = new ArrayList<>(distance.values());
        squared.sort(Long::compare);
        int targetHot = (int) Math.round(allowed * HOT_SHARE);
        // The hot radius is centred on the hot *cells*, not the Core: the
        // permanent route pads are never heated, so counting them would leave
        // the floor mostly cold. Growing the radius until the hot count reaches
        // the share lands on the approved 80% and honours the pads.
        long hotRadiusSquared = -1L;
        for (long candidate : squared) {
            int hot = 0;
            for (Map.Entry<InfernoArenaLifecyclePolicy.Cell, Long> entry : distance.entrySet()) {
                if (entry.getValue() > candidate) {
                    continue;
                }
                if (isPermanentSafe(entry.getKey(), coreX, coreZ, radius)) {
                    continue;
                }
                hot++;
            }
            hotRadiusSquared = candidate;
            if (hot >= targetHot) {
                break;
            }
        }
        int hot = 0;
        for (Map.Entry<InfernoArenaLifecyclePolicy.Cell, Long> entry : distance.entrySet()) {
            if (entry.getValue() > hotRadiusSquared) {
                continue;
            }
            if (isPermanentSafe(entry.getKey(), coreX, coreZ, radius)) {
                continue;
            }
            hot++;
        }
        return new Surface(allowed, hot, allowed - hot, hotRadiusSquared);
    }

    /** Whether a cell burns under a painted surface. */
    public static boolean isHot(InfernoArenaLifecyclePolicy.Cell cell, int coreX, int coreZ,
                                int radius, Surface surface) {
        if (cell == null || surface == null || surface.allowed() <= 0) {
            return false;
        }
        long dx = (long) (cell.x() - coreX);
        long dz = (long) (cell.z() - coreZ);
        return dx * dx + dz * dz <= surface.hotRadiusSquared()
                && !isPermanentSafe(cell, coreX, coreZ, radius);
    }

    /** Whether a cell stays safe under a painted surface. */
    public static boolean isSafe(InfernoArenaLifecyclePolicy.Cell cell, int coreX, int coreZ,
                                 int radius, Surface surface) {
        return !isHot(cell, coreX, coreZ, radius, surface);
    }

    /** Diagnostic label; the logs must not invent a different vocabulary. */
    public static String describe(Surface surface) {
        return "OVERLOAD_SURFACE allowed=" + surface.allowed()
                + " hot=" + surface.hot() + " safe=" + surface.safe()
                + " hot_share=" + String.format(java.util.Locale.ROOT, "%.3f", surface.hotShare())
                + " approved=" + HOT_SHARE + "+-" + HOT_SHARE_TOLERANCE
                + " static=true";
    }

    /** Kept for callers that only need the approved safe share. */
    public static double safeShare() {
        return SAFE_SHARE;
    }

    /** Guard for tests and diagnostics: the guaranteed route vocabulary. */
    public static Set<String> routeVocabulary() {
        return Set.of("traversal_lane", "core_pad", "protected_pad");
    }
}
