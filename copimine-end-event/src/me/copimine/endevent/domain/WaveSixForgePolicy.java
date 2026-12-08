package me.copimine.endevent.domain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Authoritative plan for the Wave 6 forge lava network (§6.6).
 *
 * <p>The bottom level of the Rift Ram tower is not a few short decorative pools.
 * It is a real, irregular network of long lava channels with narrower branches,
 * deeper lava lakes and usable dry bridges. This class is the single source of
 * truth for that network: the runtime, the hazard journal, the burn test and the
 * acceptance probes all read the same mask instead of each keeping its own copy
 * of the numbers.</p>
 *
 * <p>The plan is deterministic: channel angles, lengths, widths, bends, branch
 * offsets, lakes and bridges are compiled in, so a restart rebuilds exactly the
 * same relief and a crash cannot grow an extra trench. Nothing here touches the
 * world. {@code CopiMineEndEvent} journals the real blocks and restores them.</p>
 *
 * <p>Safety rules encoded here:</p>
 * <ul>
 *   <li>every cell stays inside {@link #MAX_RADIUS} of the tower centre, so the
 *       network can never open a neighbouring floor, the safe zone, the corridor
 *       or the arena wall;</li>
 *   <li>nothing is planned inside {@link #CHANNEL_START} of the tower centre, so
 *       the 7×7 foundation is never undermined and the forge outlets stay
 *       reachable;</li>
 *   <li>the three bridges are cut out of the mask, so at least three dry
 *       crossings keep their real support and a player always has a way out;</li>
 *   <li>depth is bounded to one or two blocks, with the deeper section only in
 *       the middle of a channel or a lake, so a player can always step out.</li>
 * </ul>
 *
 * <p>Every number is a policy default: the runtime still clips every cell
 * against the real arena, refuses a site it cannot prove, and reports the
 * deviation instead of pretending the full numbers were honoured.</p>
 */
public final class WaveSixForgePolicy {
    /** What kind of relief a cell belongs to. */
    public enum Kind {
        /** One of the five long main channels. */
        CHANNEL,
        /** One of the eight narrower branches. */
        BRANCH,
        /** A small lava lake at the end of a main channel. */
        POOL
    }

    /** One planned trench cell in local block offsets from the tower centre. */
    public record Cell(int dx, int dz, int depth, Kind kind) {
        public Cell {
            if (depth < 1 || depth > MAX_DEPTH) {
                throw new IllegalArgumentException("forge depth must be one or two blocks");
            }
            if (kind == null) {
                throw new IllegalArgumentException("forge cell kind is required");
            }
        }
    }

    /** Channels never start closer to the tower than this (§6.4 foundation). */
    public static final double CHANNEL_START = 6.2D;
    /** Hard safety bound: no planned cell may sit further out than this. */
    public static final double MAX_RADIUS = 30.0D;
    /** Deepest planned excavation (§6.6: 1–2 blocks). */
    public static final int MAX_DEPTH = 2;
    /**
     * A07/V7-85: a dug cell the settled pass drained to dry ground. It is a
     * real step out beside the lava it borders and is never carved with lava.
     */
    public static final int DRAINED = 0;

    /**
     * A07/V7-85: fraction of a channel half-width that is dug two deep. The
     * centre body is narrow enough that a diagonal channel cannot produce a
     * two-cell-wide lava band; the remaining band on each side is the one-deep
     * bank, which is the one-block escape step from the lava.
     */
    public static final double DEEP_BODY_FRACTION = 0.36D;
    private static final int MAX_EXIT_ROUTE = 8;
    private static final int LARGE_BRANCH = 16;
    private static final int EXIT_SEPARATION = 4;

    public record GridColumn(int x, int z) {
        private List<GridColumn> neighbors() {
            return List.of(new GridColumn(x - 1, z), new GridColumn(x + 1, z),
                    new GridColumn(x, z - 1), new GridColumn(x, z + 1));
        }

        private int distanceTo(GridColumn other) {
            return Math.abs(x - other.x) + Math.abs(z - other.z);
        }
    }

    /** Steps are ordered from verified bank to trench bottom for batched construction. */
    public record EgressPlan(List<GridColumn> steps, Set<GridColumn> lava, Set<GridColumn> banks) { }

    private record ExitPath(GridColumn next, GridColumn bank, int distance) { }

    /**
     * Plans solid stairs against the final admitted world columns. The caller has
     * confirmed each candidate's foundation and body clearance, and dryBank
     * proves the untouched floor and clearance outside the excavation.
     * In a wet column the true support is below the lava, so its body is one
     * block lower than in a dry column of the same excavated depth.
     */
    public static EgressPlan egressAfterClipping(Map<GridColumn, Integer> depths,
                                               Predicate<GridColumn> dryBank) {
        Map<GridColumn, ExitPath> paths = new HashMap<>();
        ArrayDeque<GridColumn> frontier = new ArrayDeque<>();
        for (var entry : depths.entrySet()) {
            if (entry.getValue() != 1) continue;
            for (GridColumn bank : entry.getKey().neighbors()) {
                if (depths.containsKey(bank) || !dryBank.test(bank)) continue;
                paths.put(entry.getKey(), new ExitPath(null, bank, 1));
                frontier.addLast(entry.getKey());
                break;
            }
        }
        while (!frontier.isEmpty()) {
            GridColumn column = frontier.removeFirst();
            ExitPath from = paths.get(column);
            if (from.distance() >= MAX_EXIT_ROUTE) continue;
            for (GridColumn neighbor : column.neighbors()) {
                if (!depths.containsKey(neighbor) || paths.containsKey(neighbor)) continue;
                paths.put(neighbor, new ExitPath(column, from.bank(), from.distance() + 1));
                frontier.addLast(neighbor);
            }
        }

        Set<GridColumn> remaining = new LinkedHashSet<>(depths.keySet());
        Set<GridColumn> steps = new HashSet<>();
        Set<GridColumn> lava = new LinkedHashSet<>();
        Set<GridColumn> banks = new LinkedHashSet<>();
        while (!remaining.isEmpty()) {
            GridColumn first = remaining.iterator().next();
            remaining.remove(first);
            frontier.add(first);
            List<GridColumn> branch = new ArrayList<>();
            while (!frontier.isEmpty()) {
                GridColumn column = frontier.removeFirst();
                branch.add(column);
                column.neighbors().stream().filter(remaining::remove).forEach(frontier::addLast);
            }
            addBranchEgress(branch, depths, paths, steps, lava, banks);
        }
        return new EgressPlan(steps.stream().sorted(Comparator
                        .comparingInt((GridColumn column) -> paths.get(column).distance())
                        .thenComparingInt(GridColumn::x).thenComparingInt(GridColumn::z)).toList(),
                Collections.unmodifiableSet(lava), Collections.unmodifiableSet(banks));
    }

    private static void addBranchEgress(List<GridColumn> branch, Map<GridColumn, Integer> depths,
                                        Map<GridColumn, ExitPath> paths, Set<GridColumn> steps,
                                        Set<GridColumn> lava, Set<GridColumn> banks) {
        Set<GridColumn> branchSteps = new HashSet<>();
        Set<GridColumn> branchLava = new LinkedHashSet<>();
        Set<GridColumn> branchBanks = new HashSet<>();
        for (GridColumn column : branch) {
            if (branchSteps.contains(column)) continue;
            GridColumn exit = column.neighbors().stream()
                    .filter(neighbor -> depths.getOrDefault(neighbor, -1) >= depths.get(column))
                    .filter(paths::containsKey)
                    .filter(neighbor -> paths.get(neighbor).distance() < MAX_EXIT_ROUTE)
                    .filter(neighbor -> !pathIncludes(neighbor, column, paths))
                    .min(Comparator.comparing((GridColumn neighbor) -> !branchSteps.contains(neighbor))
                            .thenComparingInt(neighbor -> paths.get(neighbor).distance())).orElse(null);
            if (exit == null) continue;
            branchLava.add(column);
            branchBanks.add(paths.get(exit).bank());
            for (GridColumn step = exit; step != null; step = paths.get(step).next()) {
                branchSteps.add(step);
            }
        }
        branchLava.removeAll(branchSteps);
        if (branch.size() >= LARGE_BRANCH && branchBanks.stream().noneMatch(bank ->
                branchBanks.stream().anyMatch(other -> bank.distanceTo(other) >= EXIT_SEPARATION))) return;
        if (branchLava.isEmpty()) return;
        steps.addAll(branchSteps);
        lava.addAll(branchLava);
        banks.addAll(branchBanks);
    }

    private static boolean pathIncludes(GridColumn step, GridColumn target,
                                        Map<GridColumn, ExitPath> paths) {
        for (GridColumn current = step; current != null; current = paths.get(current).next()) {
            if (current.equals(target)) return true;
        }
        return false;
    }

    /** Inclusive authored depth of a journaled forge column. */
    public static boolean ownsFloorDepth(int floor, int blockY) {
        long depth = (long) floor - blockY;
        return depth >= 0L && depth <= MAX_DEPTH;
    }
    /** Main channels of the network (§6.6: 4–5). */
    public static final int MAIN_CHANNELS = WaveSixTowerPolicy.FORGE_CHANNELS;
    /** Branches off those channels (§6.6: 8–12). */
    public static final int BRANCHES = WaveSixTowerPolicy.FORGE_BRANCHES;
    /** Number of real dry bridges kept across the network. */
    public static final int BRIDGES = 3;
    /** Half length of a bridge along its channel; the deck is 5–6 blocks wide. */
    public static final double BRIDGE_HALF_ALONG = 2.8D;
    /** How long the floor cracks before it gives way: about two seconds. */
    public static final int CARVE_WARNING_TICKS = 40;
    /** Branches already open at the first damaged stage. */
    public static final int STAGE_BRANCHES = 6;

    private static final double[] CHANNEL_ANGLE = {0.00D, 1.203D, 2.451D, 3.712D, 4.980D};
    private static final double[] CHANNEL_LENGTH = {23.5D, 27.0D, 21.5D, 29.0D, 25.0D};
    private static final double[] CHANNEL_HALF_WIDTH = {2.30D, 1.90D, 2.50D, 2.10D, 1.80D};
    /** Lateral S-bend of each channel, sampled over its length. */
    private static final double[][] CHANNEL_BEND = {
            {0.0D}, {1.1D, -0.8D}, {-0.9D, 0.7D}, {0.8D, 1.2D}, {-1.2D, -0.6D}
    };
    /** Lakes sit at the far end of these channels and are the deepest cells. */
    private static final int[] POOL_CHANNELS = {1, 2, 4};
    private static final double POOL_RADIUS = 2.8D;
    /** A07/V7-85: one-deep step around every lake's deep disc. */
    private static final double POOL_RIM = 1.0D;
    /** A07/V7-85: centre of a lake that stays deep where the channel is cut. */
    private static final double POOL_RECESS = 1.45D;
    /** Bridge anchors: channel index, distance along the channel. */
    private static final int[] BRIDGE_CHANNEL = {0, 3, 4};
    private static final double[] BRIDGE_DISTANCE = {13.5D, 17.0D, 11.5D};

    private WaveSixForgePolicy() {
    }

    /** Cells of the network for one tower phase, in a stable order. */
    public static List<Cell> cells(WaveSixTowerPolicy.Phase phase) {
        if (!WaveSixTowerPolicy.forgeActive(phase)) return List.of();
        int branches = branchBudget(phase);
        boolean pools = phase == WaveSixTowerPolicy.Phase.WORKS_DOWN;
        List<Cell> result = new ArrayList<>(1200);
        int limit = (int) Math.ceil(MAX_RADIUS);
        for (int dx = -limit; dx <= limit; dx++) {
            for (int dz = -limit; dz <= limit; dz++) {
                // A07/V7-85: the runtime carves this settled relief and beds
                // the lava in it, so a drained cell is absent here exactly as
                // the server restores the floor block on it.
                Cell cell = settledCellAt(dx, dz, branches, pools);
                if (cell != null) result.add(cell);
            }
        }
        return List.copyOf(result);
    }

    /** How many branches are already open in this phase. */
    public static int branchBudget(WaveSixTowerPolicy.Phase phase) {
        if (phase == null) return 0;
        return switch (phase) {
            case INTACT -> 0;
            case CANNONS_DOWN -> STAGE_BRANCHES;
            case WORKS_DOWN -> BRANCHES;
            case COLLAPSED -> 0;
        };
    }

    /** Depth of the trench at a local offset, or 0 for dry ground. */
    public static int depthAt(WaveSixTowerPolicy.Phase phase, double dx, double dz) {
        if (!WaveSixTowerPolicy.forgeActive(phase)
                || !Double.isFinite(dx) || !Double.isFinite(dz)) {
            return 0;
        }
        Integer depth = settledDepths(branchBudget(phase),
                phase == WaveSixTowerPolicy.Phase.WORKS_DOWN).get(key(dx, dz));
        // A drained cell is dry ground: the runtime restores the floor block.
        return depth == null ? 0 : depth;
    }

    /**
     * Whether a standing body is burning on the managed lava network.
     *
     * <p>{@code feetAboveFloor} is measured from the original arena floor top:
     * a player standing on a bridge is at zero, while a player who fell into a
     * two-block channel is at minus one. The tolerance keeps the pulse honest on
     * the edge of a bank without burning someone who jumped over the channel.</p>
     */
    public static boolean burns(WaveSixTowerPolicy.Phase phase, double dx, double dz,
                                double feetAboveFloor) {
        if (!Double.isFinite(feetAboveFloor)) return false;
        int depth = depthAt(phase, dx, dz);
        return depth > 0 && feetAboveFloor >= -depth - 0.45D && feetAboveFloor <= 0.55D;
    }

    /** Whether the local offset is a dry bridge cell that must never be dug. */
    public static boolean onBridge(double dx, double dz) {
        if (!Double.isFinite(dx) || !Double.isFinite(dz)) return false;
        for (int index = 0; index < BRIDGES; index++) {
            int channel = BRIDGE_CHANNEL[index];
            double angle = CHANNEL_ANGLE[channel];
            double cos = Math.cos(angle), sin = Math.sin(angle);
            double along = dx * cos + dz * sin;
            double across = -dx * sin + dz * cos;
            if (Math.abs(along - BRIDGE_DISTANCE[index]) <= BRIDGE_HALF_ALONG
                    && Math.abs(across) <= CHANNEL_HALF_WIDTH[channel] + 0.9D) {
                return true;
            }
        }
        return false;
    }

    /**
     * The three dry crossings as {centreX, centreZ, halfX, halfZ} bounding
     * rectangles, used by probes and diagnostics only. The authoritative test is
     * {@link #onBridge(double, double)}.
     */
    public static double[][] bridgeRects() {
        double[][] result = new double[BRIDGES][];
        for (int index = 0; index < BRIDGES; index++) {
            int channel = BRIDGE_CHANNEL[index];
            double angle = CHANNEL_ANGLE[channel];
            double centre = BRIDGE_DISTANCE[index];
            double half = Math.max(BRIDGE_HALF_ALONG,
                    CHANNEL_HALF_WIDTH[channel] + 0.9D);
            result[index] = new double[]{
                    Math.cos(angle) * centre, Math.sin(angle) * centre, half, half
            };
        }
        return result;
    }

    /** Furthest planned cell of the phase, used for probes and diagnostics. */
    public static double maxRadius(WaveSixTowerPolicy.Phase phase) {
        if (!WaveSixTowerPolicy.forgeActive(phase)) return 0.0D;
        double max = 0.0D;
        for (int channel = 0; channel < MAIN_CHANNELS; channel++) {
            max = Math.max(max, CHANNEL_START + channelLength(channel));
        }
        if (phase == WaveSixTowerPolicy.Phase.WORKS_DOWN) {
            max = Math.max(max, CHANNEL_START + channelLength(1) + POOL_RADIUS);
        }
        return Math.min(MAX_RADIUS, max);
    }

    /** Number of cells the plan intends for a phase (for deviation reports). */
    public static int plannedCells(WaveSixTowerPolicy.Phase phase) {
        return cells(phase).size();
    }

    // --- geometry -----------------------------------------------------------

    /** Walk the plan geometry once, with the provisional depth of each cell. */
    private static List<Cell> planCells(WaveSixTowerPolicy.Phase phase) {
        if (!WaveSixTowerPolicy.forgeActive(phase)) return List.of();
        int branches = branchBudget(phase);
        boolean pools = phase == WaveSixTowerPolicy.Phase.WORKS_DOWN;
        List<Cell> result = new ArrayList<>(1200);
        int limit = (int) Math.ceil(MAX_RADIUS);
        for (int dx = -limit; dx <= limit; dx++) {
            for (int dz = -limit; dz <= limit; dz++) {
                Cell cell = cellAt(dx, dz, branches, pools);
                if (cell != null) result.add(cell);
            }
        }
        return result;
    }

    private static Cell cellAt(double dx, double dz, int branches, boolean pools) {
        double radius = Math.hypot(dx, dz);
        if (radius < CHANNEL_START || radius > MAX_RADIUS) return null;
        if (onBridge(dx, dz)) return null;
        int deepest = 0;
        int banked = 0;
        for (int channel = 0; channel < MAIN_CHANNELS; channel++) {
            Double lateral = channelLateral(channel, dx, dz);
            if (lateral == null) continue;
            double halfWidth = CHANNEL_HALF_WIDTH[channel];
            // The middle of a channel is dug two deep; both banks stay one deep
            // so a player can always step out instead of falling into a shaft.
            // A07/V7-85: where two long channels cross, a cell can sit in both,
            // so its depth is the deepest admission of any channel that claims
            // it. A bank of one channel never shortens a crossing trench.
            if (lateral < DEEP_BODY_FRACTION * halfWidth) deepest = MAX_DEPTH;
            else banked = 1;
        }
        if (deepest > 0) {
            return new Cell((int) Math.round(dx), (int) Math.round(dz),
                    MAX_DEPTH, Kind.CHANNEL);
        }
        if (banked > 0) {
            return new Cell((int) Math.round(dx), (int) Math.round(dz), 1, Kind.CHANNEL);
        }
        if (pools) {
            for (int pool : POOL_CHANNELS) {
                double[] end = channelEnd(pool);
                if (Math.hypot(dx - end[0], dz - end[1]) <= POOL_RADIUS) {
                    // A07/V7-85: a lake is a deep disc inside a one-deep rim.
                    return new Cell((int) Math.round(dx), (int) Math.round(dz),
                            poolIsDeep(dx, dz) ? MAX_DEPTH : 1, Kind.POOL);
                }
            }
        }
        for (int branch = 0; branch < branches; branch++) {
            double[] offsets = branchGeometry(branch);
            double angle = offsets[0];
            double along = dx * Math.cos(angle) + dz * Math.sin(angle);
            if (along < offsets[1] || along > offsets[2]) continue;
            double across = Math.abs(-dx * Math.sin(angle) + dz * Math.cos(angle));
            if (across <= offsets[3]) {
                return new Cell((int) Math.round(dx), (int) Math.round(dz), 1, Kind.BRANCH);
            }
        }
        return null;
    }

    /** A settled cell of the plan, or {@code null} for ground left dry. */
    private static Cell settledCellAt(double dx, double dz, int branches, boolean pools) {
        Integer depth = settledDepths(branches, pools).get(key(dx, dz));
        if (depth == null || depth == DRAINED) return null;
        Cell design = cellAt(dx, dz, branches, pools);
        Kind kind = design == null ? Kind.CHANNEL : design.kind();
        return new Cell((int) Math.round(dx), (int) Math.round(dz), depth, kind);
    }

    private static final int[][] NEIGHBOURS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    /**
     * A07/V7-85: the eight sides a player can walk on. A player also walks
     * diagonally when at least one of the two cells of the corner is open,
     * which is exactly the case beside a lake, so a lava cell may keep a free
     * diagonal instead of an orthogonal side.
     */
    private static final int[][] NEIGHBOUR_RING = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    private static String key(double dx, double dz) {
        return Math.round(dx) + ":" + Math.round(dz);
    }

    private static final String SETTLED_KEY = "forge.settled.";

    /**
     * A07/V7-85: give every lava cell a way out a walking player can take.
     *
     * <p>A two-deep cell is lava at floor-2. The banks give most cells a
     * one-deep side, but a cell whose four sides are still lava is a pit, so
     * it is lowered to the one-deep bank. Lowering can expose the next cell,
     * and the pass repeats, so the design stays the same while the depth is
     * settled against the whole plan.</p>
     *
     * <p>What a settled cell must keep is the way out, not a depth. A player
     * walks from lava onto lava of the same level over an open side, and a
     * lake core is the deepest lava of the arena with its one-deep rim as the
     * step out. Any other cell with no lava of its level to walk on, and every
     * cell between four walls, is a pit that only a climb gets out of, and a
     * two-block climb is not a way out. Those are drained to dry ground, never
     * carved, so every cell left in the plan has a walk a survival client can
     * really make.</p>
     */
    private static java.util.Map<String, Integer> settle(java.util.Map<String, Integer> planned,
                                                         java.util.Set<String> lowers) {
        java.util.Map<String, Integer> depth = new java.util.HashMap<>(planned);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (java.util.Map.Entry<String, Integer> entry : planned.entrySet()) {
                String at = entry.getKey();
                // The lake relief is part of the plan and is settled with it.
                Integer value = depth.get(at);
                if (value == null || value != MAX_DEPTH) continue;
                int[] parts = splitKey(at);
                boolean closed = true;
                for (int[] d : NEIGHBOURS) {
                    Integer other = depth.get(key(parts[0] + d[0], parts[1] + d[1]));
                    if (other == null || other < MAX_DEPTH) {
                        closed = false;
                        break;
                    }
                }
                if (closed) {
                    depth.put(at, 1);
                    changed = true;
                }
            }
        }
        // A cell left without lava of its own level is a pit that only a climb
        // gets out of. It is drained, which is dry ground beside the lava still
        // around it and a real step out for the cells that stay.
        boolean pit = true;
        while (pit) {
            pit = false;
            for (java.util.Map.Entry<String, Integer> entry : planned.entrySet()) {
                String at = entry.getKey();
                Integer value = depth.get(at);
                if (value == null || value < 1) continue;
                if (walkable(depth, at, value)) continue;
                depth.put(at, DRAINED);
                pit = true;
            }
        }
        return depth;
    }

    /**
     * Whether a standing player on this lava cell has a cell to walk onto.
     *
     * <p>A player walks sideways, or diagonally when at least one of the two
     * cells of the corner is open. The neighbour must be lava of the same
     * level: a deeper cell cannot be walked onto without climbing. The one
     * exception is a lake core, which is the deepest lava of the arena and is
     * left by stepping up onto its one-deep rim.</p>
     */
    private static boolean walkable(java.util.Map<String, Integer> depth, String at, int value) {
        int[] parts = splitKey(at);
        if (value == MAX_DEPTH && isLakeRimRound(depth, at)) return true;
        for (int[] d : NEIGHBOUR_RING) {
            if (d[0] != 0 && d[1] != 0
                    && depth.containsKey(key(parts[0] + d[0], parts[1]))
                    && depth.containsKey(key(parts[0], parts[1] + d[1]))) {
                continue;
            }
            Integer other = depth.get(key(parts[0] + d[0], parts[1] + d[1]));
            if (other != null && other == value) return true;
        }
        return false;
    }

    /** Whether every side of a cell is the one-deep rim of its lake. */
    private static boolean isLakeRimRound(java.util.Map<String, Integer> depth, String at) {
        int[] parts = splitKey(at);
        for (int[] d : NEIGHBOURS) {
            Integer other = depth.get(key(parts[0] + d[0], parts[1] + d[1]));
            if (other == null || other != 1) return false;
        }
        return true;
    }

    /**
     * Settle the current plan once and reuse it: the plan is deterministic
     * for a phase, so the integers and their depths never change.
     *
     * <p>A07/V7-85: the stages only ever add trench, so the second hit keeps
     * every cell of the first. A cell the first hit drained is dry ground for
     * good: a later stage never refills a well it opened.</p>
     */
    private static java.util.Map<String, Integer> settledDepths(int branches, boolean pools) {
        String key = SETTLED_KEY + branches + (pools ? ".deep" : ".open");
        java.util.Map<String, Integer> settled = SETTLED.get(key);
        if (settled != null) return settled;
        java.util.Map<String, Integer> planned = new java.util.HashMap<>();
        java.util.Set<String> lowers = new java.util.HashSet<>();
        for (Cell cell : planCells(forgePhaseOf(branches, pools))) {
            String at = key(cell.dx(), cell.dz());
            planned.put(at, cell.depth());
            if (cell.kind() != Kind.POOL) lowers.add(at);
        }
        java.util.Map<String, Integer> earlier = earlierStages(branches, pools);
        for (java.util.Map.Entry<String, Integer> entry : earlier.entrySet()) {
            if (entry.getValue() == DRAINED && planned.containsKey(entry.getKey())) {
                planned.put(entry.getKey(), DRAINED);
            }
        }
        settled = settle(planned, lowers);
        for (java.util.Map.Entry<String, Integer> entry : earlier.entrySet()) {
            String at = entry.getKey();
            if (planned.containsKey(at)) {
                if (entry.getValue() == DRAINED) settled.put(at, DRAINED);
                else if (!settled.containsKey(at)) settled.put(at, Math.max(1, planned.get(at)));
            } else {
                settled.put(at, DRAINED);
            }
        }
        SETTLED.put(key, settled);
        return settled;
    }

    /** The settled maps of the damage stages that come before this one. */
    private static java.util.Map<String, Integer> earlierStages(int branches, boolean pools) {
        java.util.Map<String, Integer> merged = new java.util.HashMap<>();
        for (WaveSixTowerPolicy.Phase phase : WaveSixTowerPolicy.Phase.values()) {
            if (!WaveSixTowerPolicy.forgeActive(phase)) continue;
            int budget = branchBudget(phase);
            boolean stagePools = phase == WaveSixTowerPolicy.Phase.WORKS_DOWN;
            if (budget > branches || (stagePools && !pools)) continue;
            if (budget == branches && stagePools == pools) continue;
            for (java.util.Map.Entry<String, Integer> entry : settledDepths(budget, stagePools).entrySet()) {
                if (entry.getValue() == DRAINED) {
                    merged.put(entry.getKey(), DRAINED);
                } else {
                    merged.putIfAbsent(entry.getKey(), entry.getValue());
                }
            }
        }
        return merged;
    }

    private static final java.util.Map<String, java.util.Map<String, Integer>> SETTLED =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** The phase that produces {@code branches} branches and the given lakes. */
    private static WaveSixTowerPolicy.Phase forgePhaseOf(int branches, boolean pools) {
        for (WaveSixTowerPolicy.Phase phase : WaveSixTowerPolicy.Phase.values()) {
            if (!WaveSixTowerPolicy.forgeActive(phase)) continue;
            if (branchBudget(phase) == branches && (phase == WaveSixTowerPolicy.Phase.WORKS_DOWN) == pools) {
                return phase;
            }
        }
        return WaveSixTowerPolicy.Phase.WORKS_DOWN;
    }

private static int[] splitKey(String key) {
        int colon = key.indexOf(':');
        return new int[]{Integer.parseInt(key.substring(0, colon)),
                Integer.parseInt(key.substring(colon + 1))};
    }


    /** Whether a deep neighbour would itself be dug two deep. */
    private static boolean isDeep(double dx, double dz, int branches, boolean pools) {
        if (isDeepBody(dx, dz, pools)) return true;
        // A07/V7-85: a lake is a deep disc with a one-deep rim on every side,
        // and {@code settle} checks that the core never ends between trench
        // walls, so the rim really is the step out.
        return pools && poolIsDeep(dx, dz);
    }

    /** Whether an offset is the two-deep body of a channel. */
    private static boolean isDeepBody(double dx, double dz, boolean pools) {
        double radius = Math.hypot(dx, dz);
        if (radius < CHANNEL_START || radius > MAX_RADIUS || onBridge(dx, dz)) return false;
        for (int channel = 0; channel < MAIN_CHANNELS; channel++) {
            Double lateral = channelLateral(channel, dx, dz);
            if (lateral != null && lateral < DEEP_BODY_FRACTION * CHANNEL_HALF_WIDTH[channel]) {
                return true;
            }
        }
        return false;
    }

    /** Whether an offset is dug at all, at any depth (network cell vs dry ground). */
    private static boolean networkCell(double dx, double dz, int branches, boolean pools) {
        return isDeep(dx, dz, branches, pools) || isBankOrBranch(dx, dz, branches, pools);
    }

    /**
     * A07/V7-85: the lava disc of a lake, strictly inside its one-deep rim.
     *
     * <p>The safety clip truncates the bulb on one side, and the channel narrows
     * to its centreline there, so a fixed circle would not keep a rim on every
     * side: the last cells end up between two-deep neighbours. The disc
     * therefore follows the real dug shape of the lake and keeps every cell
     * strictly inside the arena bound; {@code settle} then drains the cells of
     * the core that would end between trench walls.</p>
     */
    private static boolean poolIsDeep(double dx, double dz) {
        if (Math.hypot(dx, dz) > MAX_RADIUS - POOL_RIM) return false;
        for (int pool : POOL_CHANNELS) {
            double[] end = channelEnd(pool);
            double toCentre = Math.hypot(dx - end[0], dz - end[1]);
            if (toCentre > POOL_RADIUS - POOL_RIM) continue;
            if (channelLateral(pool, dx, dz) == null || toCentre <= POOL_RECESS) return true;
        }
        return false;
    }

    /** Whether an offset is a one-deep bank, pool rim or branch. */
    private static boolean isBankOrBranch(double dx, double dz, int branches, boolean pools) {
        double radius = Math.hypot(dx, dz);
        if (radius < CHANNEL_START || radius > MAX_RADIUS || onBridge(dx, dz)) return false;
        for (int channel = 0; channel < MAIN_CHANNELS; channel++) {
            if (channelLateral(channel, dx, dz) != null) return true;
        }
        if (pools) {
            // A07/V7-85: the whole bulb is dug; only the inner disc is deep.
            for (int pool : POOL_CHANNELS) {
                double[] end = channelEnd(pool);
                if (Math.hypot(dx - end[0], dz - end[1]) <= POOL_RADIUS) return true;
            }
        }
        for (int branch = 0; branch < branches; branch++) {
            double[] offsets = branchGeometry(branch);
            double angle = offsets[0];
            double along = dx * Math.cos(angle) + dz * Math.sin(angle);
            if (along < offsets[1] || along > offsets[2]) continue;
            double across = Math.abs(-dx * Math.sin(angle) + dz * Math.cos(angle));
            if (across <= offsets[3]) return true;
        }
        return false;
    }

    /**
     * Lateral distance from the point to a channel's centreline, or {@code null}
     * when the point is outside that channel's span or behind its start.
     */
    private static Double channelLateral(int channel, double dx, double dz) {
        double angle = CHANNEL_ANGLE[channel];
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double along = dx * cos + dz * sin;
        if (along < CHANNEL_START) return null;
        double length = channelLength(channel);
        if (along > CHANNEL_START + length + 0.4D) return null;
        double t = Math.min(1.0D, (along - CHANNEL_START) / length);
        double bend = channelBend(channel, t);
        double across = -dx * sin + dz * cos;
        double width = CHANNEL_HALF_WIDTH[channel] * (1.0D - 0.14D * t);
        double lateral = Math.abs(across - bend);
        return lateral <= width + 0.45D ? lateral : null;
    }

    /** Piecewise-linear bend through the channel's profile. */
    private static double channelBend(int channel, double t) {
        double[] bends = CHANNEL_BEND[channel];
        if (bends.length == 1) return 0.0D;
        if (t < 1.0D / 3.0D) return bends[0] * (t * 3.0D);
        if (t < 2.0D / 3.0D) {
            return bends[0] + (bends[1] - bends[0]) * ((t - 1.0D / 3.0D) * 3.0D);
        }
        return bends[1] * (1.0D - (t - 2.0D / 3.0D) * 3.0D);
    }

    private static double[] channelEnd(int channel) {
        double angle = CHANNEL_ANGLE[channel];
        double length = CHANNEL_START + channelLength(channel);
        return new double[]{Math.cos(angle) * length, Math.sin(angle) * length};
    }

    /**
     * Drawn length of a channel.
     *
     * <p>A pool channel is shortened so its centre — the lake centre — sits at
     * {@code MAX_RADIUS - POOL_RADIUS}. The lake then grows as a real bulb past
     * the channel end, and the whole bulb stays inside the safety bound. Without
     * this the three lake centres were 3–6 blocks outside {@link #MAX_RADIUS},
     * so cellAt() clipped every lake cell and the final stage silently lost all
     * three lakes.</p>
     */
    private static double channelLength(int channel) {
        double length = CHANNEL_LENGTH[channel];
        for (int pool : POOL_CHANNELS) {
            if (pool == channel) {
                return Math.min(length, MAX_RADIUS - POOL_RADIUS - CHANNEL_START);
            }
        }
        return length;
    }

    /**
     * {angle, startAlong, endAlong, halfWidth} for one branch.
     *
     * <p>Branches sit in the gaps between neighbouring channels and never start
     * inside the tower foundation, so the network reads as five long arms with
     * shorter cross-cuts instead of one ring.</p>
     */
    private static double[] branchGeometry(int branch) {
        int pair = Math.floorMod(branch, MAIN_CHANNELS);
        int side = branch / MAIN_CHANNELS;
        double first = CHANNEL_ANGLE[pair];
        double next = CHANNEL_ANGLE[(pair + 1) % MAIN_CHANNELS];
        if (next <= first) next += Math.PI * 2D;
        double gap = next - first;
        double angle = first + gap * (side == 0 ? 0.36D : 0.64D);
        double start = 8.2D + (branch % 3) * 0.9D;
        double length = 7.0D + (branch % 4) * 1.25D;
        double halfWidth = 1.10D + (branch % 3) * 0.18D;
        return new double[]{angle, start, start + length, halfWidth};
    }
}
