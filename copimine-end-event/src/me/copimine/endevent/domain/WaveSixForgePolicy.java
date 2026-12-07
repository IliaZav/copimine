package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.List;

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
     * A07/V7-85: fraction of a channel half-width that is dug two deep. The
     * centre body is narrow enough that a diagonal channel cannot produce a
     * two-cell-wide lava band; the remaining band on each side is the one-deep
     * bank, which is the one-block escape step from the lava.
     */
    public static final double DEEP_BODY_FRACTION = 0.36D;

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
                Cell cell = cellAt(dx, dz, branches, pools);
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
        Cell cell = cellAt(dx, dz, branchBudget(phase),
                phase == WaveSixTowerPolicy.Phase.WORKS_DOWN);
        return cell == null ? 0 : cell.depth();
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
                    deepDepth(dx, dz, branches, pools), Kind.CHANNEL);
        }
        if (banked > 0) {
            return new Cell((int) Math.round(dx), (int) Math.round(dz), 1, Kind.CHANNEL);
        }
        if (pools) {
            for (int pool : POOL_CHANNELS) {
                double[] end = channelEnd(pool);
                if (Math.hypot(dx - end[0], dz - end[1]) <= POOL_RADIUS) {
                    return new Cell((int) Math.round(dx), (int) Math.round(dz),
                            deepDepth(dx, dz, branches, pools), Kind.POOL);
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

    /**
     * A07/V7-85: depth of a lava cell that keeps a physically working exit.
     *
     * <p>A two-deep cell is lava at floor-2. The escape is a one-block step
     * onto a one-deep bank; a two-block climb is not something a walking
     * player can make. If the cell and every neighbour are dug two deep (a
     * closed group -- the crossing of a diagonal channel with a dry bridge
     * leaves exactly that), every side is a lava wall. Such a cell is kept one
     * deep instead: the trench is still dug, but nobody is burned in a pit
     * with no step. Because the cell is shallower than its spilled
     * neighbours, a player in the adjacent deep group can also step into it.
     * </p>
     */
    private static int deepDepth(double dx, double dz, int branches, boolean pools) {
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            // A dry neighbour is already a one-block step out.
            if (!networkCell(dx + d[0], dz + d[1], branches, pools)) return MAX_DEPTH;
            // A neighbour that is dug but shallower is also a one-block step.
            if (!isDeep(dx + d[0], dz + d[1], branches, pools)) return MAX_DEPTH;
        }
        return 1;
    }

    /** Whether a deep neighbour would itself be dug two deep. */
    private static boolean isDeep(double dx, double dz, int branches, boolean pools) {
        double radius = Math.hypot(dx, dz);
        if (radius < CHANNEL_START || radius > MAX_RADIUS || onBridge(dx, dz)) return false;
        for (int channel = 0; channel < MAIN_CHANNELS; channel++) {
            Double lateral = channelLateral(channel, dx, dz);
            if (lateral != null && lateral < DEEP_BODY_FRACTION * CHANNEL_HALF_WIDTH[channel]) return true;
        }
        if (pools) {
            for (int pool : POOL_CHANNELS) {
                double[] end = channelEnd(pool);
                if (Math.hypot(dx - end[0], dz - end[1]) <= POOL_RADIUS) return true;
            }
        }
        return false;
    }

    /** Whether an offset is dug at all, at any depth (network cell vs dry ground). */
    private static boolean networkCell(double dx, double dz, int branches, boolean pools) {
        return isDeep(dx, dz, branches, pools) || isBankOrBranch(dx, dz, branches, pools);
    }

    /** Whether an offset is a one-deep bank, pool rim or branch. */
    private static boolean isBankOrBranch(double dx, double dz, int branches, boolean pools) {
        double radius = Math.hypot(dx, dz);
        if (radius < CHANNEL_START || radius > MAX_RADIUS || onBridge(dx, dz)) return false;
        for (int channel = 0; channel < MAIN_CHANNELS; channel++) {
            if (channelLateral(channel, dx, dz) != null) return true;
        }
        if (pools) {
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
