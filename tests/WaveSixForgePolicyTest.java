import me.copimine.endevent.domain.WaveSixForgePolicy;
import me.copimine.endevent.domain.WaveSixForgePolicy.Cell;
import me.copimine.endevent.domain.WaveSixForgePolicy.Kind;
import me.copimine.endevent.domain.WaveSixTowerPolicy;
import me.copimine.endevent.domain.WaveSixTowerPolicy.Phase;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * §6.6: the forge is a large lava network, not a few decorative puddles.
 *
 * <p>The plan must be irregular, long enough to read as five arms with branches,
 * deep enough to matter, dry on its bridges, monotonic across the tower's stages,
 * and provably inside its own safety bounds. A silent change to any of those is
 * exactly the kind of regression that would only show up in a live fight.</p>
 */
public final class WaveSixForgePolicyTest {
    private static int checks;

    private WaveSixForgePolicyTest() {
    }

    public static void main(String[] args) {
        everyLiveStageHasARealNetwork();
        theNetworkStaysInsideItsSafetyBounds();
        theBranchesOpenWithTheDamageStages();
        theBridgesAreReallyDry();
        theChannelsAreLongAndWideEnough();
        theDeepCellsAreWhereTheyShouldBe();
        thePlanIsDeterministic();
        theLakesOnlyAppearAtTheFinalWorkingStage();
        theCarvedBudgetFitsOneDurableBatch();
        check("top cell", WaveSixForgePolicy.ownsFloorDepth(71, 71));
        check("shallow trench", WaveSixForgePolicy.ownsFloorDepth(71, 70));
        check("deep trench below arena bounds", WaveSixForgePolicy.ownsFloorDepth(71, 69));
        check("foundation is deeper than the mutation", !WaveSixForgePolicy.ownsFloorDepth(71, 68));
        check("cannot carve above the floor", !WaveSixForgePolicy.ownsFloorDepth(71, 72));
        System.out.println("WaveSixForgePolicyTest: PASS (" + checks + " checks)");
    }

    /**
     * §6.6: the runtime carves the rim to air and beds the lava on the trench
     * bottom, so one column costs {@code depth + 1} real blocks. The whole plan
     * must still fit the host's 4096-cell terrain batch, otherwise the forge
     * would be refused forever on the deepest stage.
     */
    private static void theCarvedBudgetFitsOneDurableBatch() {
        for (Phase phase : List.of(Phase.INTACT, Phase.CANNONS_DOWN, Phase.WORKS_DOWN)) {
            int blocks = 0;
            for (WaveSixForgePolicy.Cell cell : WaveSixForgePolicy.cells(phase)) {
                blocks += cell.depth() + 1;
            }
            check("the carved forge fits the 4096-cell batch at " + phase
                    + ", was " + blocks, blocks <= 4096);
            check("the carved forge is not empty at " + phase, blocks > 0);
        }
    }

    private static void everyLiveStageHasARealNetwork() {
        check("an intact tower already owns its lava network",
                WaveSixForgePolicy.plannedCells(Phase.INTACT) > 200);
        check("the first damage stage keeps the network",
                WaveSixForgePolicy.plannedCells(Phase.CANNONS_DOWN) > 0);
        check("the working stage keeps the network",
                WaveSixForgePolicy.plannedCells(Phase.WORKS_DOWN) > 0);
        check("the collapsed tower has no lava left",
                WaveSixForgePolicy.cells(Phase.COLLAPSED).isEmpty());
        check("no branches before the first hit",
                WaveSixForgePolicy.branchBudget(Phase.INTACT) == 0);
        check("six branches after the first hit",
                WaveSixForgePolicy.branchBudget(Phase.CANNONS_DOWN) == 6);
        check("all branches after the second hit",
                WaveSixForgePolicy.branchBudget(Phase.WORKS_DOWN)
                        == WaveSixForgePolicy.BRANCHES);
        check("branch count matches the tower policy",
                WaveSixForgePolicy.BRANCHES == WaveSixTowerPolicy.FORGE_BRANCHES);
        check("main channel count matches the tower policy",
                WaveSixForgePolicy.MAIN_CHANNELS == WaveSixTowerPolicy.FORGE_CHANNELS);
    }

    private static void theNetworkStaysInsideItsSafetyBounds() {
        for (Phase phase : List.of(Phase.INTACT, Phase.CANNONS_DOWN, Phase.WORKS_DOWN)) {
            boolean inside = true, outsideFoundation = true, bounded = true;
            for (Cell cell : WaveSixForgePolicy.cells(phase)) {
                double radius = Math.hypot(cell.dx(), cell.dz());
                inside &= radius <= WaveSixForgePolicy.MAX_RADIUS;
                outsideFoundation &= radius >= WaveSixForgePolicy.CHANNEL_START - 1.5D;
                bounded &= cell.depth() >= 1 && cell.depth() <= WaveSixForgePolicy.MAX_DEPTH;
            }
            check(phase + ": every cell stays inside the network radius", inside);
            check(phase + ": no cell undermines the tower foundation", outsideFoundation);
            check(phase + ": depth stays one or two blocks", bounded);
        }
        check("the deepest excavation is two blocks", WaveSixForgePolicy.MAX_DEPTH == 2);
    }

    private static void theBranchesOpenWithTheDamageStages() {
        Set<String> intact = keys(Phase.INTACT);
        Set<String> stageOne = keys(Phase.CANNONS_DOWN);
        Set<String> stageTwo = keys(Phase.WORKS_DOWN);
        check("the first hit only adds ground", stageOne.containsAll(intact));
        check("the second hit only adds ground", stageTwo.containsAll(stageOne));
        check("the first hit grows the network", stageOne.size() > intact.size());
        check("the second hit grows the network again", stageTwo.size() > stageOne.size());
        check("branches appear only after the first hit",
                count(WaveSixForgePolicy.cells(Phase.CANNONS_DOWN), Kind.BRANCH) > 0
                        && count(WaveSixForgePolicy.cells(Phase.INTACT), Kind.BRANCH) == 0);
        check("the second hit opens every branch",
                count(WaveSixForgePolicy.cells(Phase.WORKS_DOWN), Kind.BRANCH)
                        > count(WaveSixForgePolicy.cells(Phase.CANNONS_DOWN), Kind.BRANCH));
    }

    private static void theBridgesAreReallyDry() {
        double[][] bridges = WaveSixForgePolicy.bridgeRects();
        check("the network keeps three bridges", bridges.length == WaveSixForgePolicy.BRIDGES);
        boolean wide = true;
        for (double[] bridge : bridges) {
            wide &= bridge[2] >= WaveSixForgePolicy.BRIDGE_HALF_ALONG
                    && bridge[3] >= WaveSixForgePolicy.BRIDGE_HALF_ALONG;
        }
        check("each bridge is at least five blocks wide", wide);
        for (int index = 0; index < bridges.length; index++) {
            double x = bridges[index][0], z = bridges[index][1];
            check("bridge " + index + " is recognised as dry ground",
                    WaveSixForgePolicy.onBridge(x, z));
            check("bridge " + index + " is never dug",
                    WaveSixForgePolicy.depthAt(Phase.WORKS_DOWN, x, z) == 0);
            check("bridge " + index + " never burns a standing player",
                    !WaveSixForgePolicy.burns(Phase.WORKS_DOWN, x, z, 0.0D));
        }
        check("cells on a bridge never appear in the plan", () -> {
            for (Cell cell : WaveSixForgePolicy.cells(Phase.WORKS_DOWN)) {
                if (WaveSixForgePolicy.onBridge(cell.dx(), cell.dz())) return false;
            }
            return true;
        });
    }

    private static void theChannelsAreLongAndWideEnough() {
        double maxRadius = WaveSixForgePolicy.maxRadius(Phase.INTACT);
        check("channels reach 20-30 blocks from the tower", maxRadius >= 24.0D
                && maxRadius <= WaveSixForgePolicy.MAX_RADIUS);
        // Channel 0 runs along +x. At 21 blocks out (past its bridge) the trench
        // has to read three to five blocks wide, like the specification asks.
        int width = 0;
        for (int z = -6; z <= 6; z++) {
            if (WaveSixForgePolicy.depthAt(Phase.INTACT, 21.0D, z) > 0) width++;
        }
        check("a main channel is three to five blocks wide",
                width >= 3 && width <= 5);
        boolean longEnough = false;
        for (Cell cell : WaveSixForgePolicy.cells(Phase.INTACT)) {
            if (cell.kind() == Kind.CHANNEL && Math.hypot(cell.dx(), cell.dz()) > 22.0D) {
                longEnough = true;
                break;
            }
        }
        check("at least one channel is longer than 20 blocks", longEnough);
        check("the network is not a ring: it has more channel than branch area",
                count(WaveSixForgePolicy.cells(Phase.WORKS_DOWN), Kind.CHANNEL)
                        > count(WaveSixForgePolicy.cells(Phase.WORKS_DOWN), Kind.BRANCH));
    }

    private static void theDeepCellsAreWhereTheyShouldBe() {
        int deep = 0, shallow = 0;
        for (Cell cell : WaveSixForgePolicy.cells(Phase.INTACT)) {
            if (cell.depth() == 2) deep++;
            if (cell.depth() == 1) shallow++;
        }
        check("the middle of a channel is two blocks deep", deep > 0);
        check("the banks stay one block deep", shallow > 0);
        check("a body at the bottom of a deep channel burns",
                WaveSixForgePolicy.burns(Phase.INTACT, 21.0D, 0.0D, -1.0D));
        check("a body above the channel is not burned",
                !WaveSixForgePolicy.burns(Phase.INTACT, 21.0D, 0.0D, 1.0D));
        check("a body under the tower is not burned",
                !WaveSixForgePolicy.burns(Phase.INTACT, 1.0D, 0.0D, 0.0D));
        check("an invalid body sample is not burned",
                !WaveSixForgePolicy.burns(Phase.INTACT, Double.NaN, 0.0D, 0.0D));
    }

    private static void thePlanIsDeterministic() {
        check("the same phase plans the same mask twice",
                WaveSixForgePolicy.cells(Phase.WORKS_DOWN)
                        .equals(WaveSixForgePolicy.cells(Phase.WORKS_DOWN)));
        check("two phases never share an identical mask",
                !WaveSixForgePolicy.cells(Phase.INTACT)
                        .equals(WaveSixForgePolicy.cells(Phase.WORKS_DOWN)));
        check("the collapsed tower plans no radius",
                WaveSixForgePolicy.maxRadius(Phase.COLLAPSED) == 0.0D);
    }

    private static void theLakesOnlyAppearAtTheFinalWorkingStage() {
        check("no lakes before the second hit",
                count(WaveSixForgePolicy.cells(Phase.CANNONS_DOWN), Kind.POOL) == 0);
        int lakes = count(WaveSixForgePolicy.cells(Phase.WORKS_DOWN), Kind.POOL);
        check("the second hit opens real lava lakes", lakes > 0);
        // §6.6 asks for three lakes, one at the far end of three channels. A
        // single lake would also satisfy lakes > 0, so count the contiguous pool
        // clusters and require three. Before the centres were clamped, all three
        // lake circles sat 3-6 blocks outside MAX_RADIUS, cellAt() clipped them,
        // and the cluster count was zero.
        java.util.List<Cell> poolCells = new java.util.ArrayList<>();
        double poolMax = 0.0D;
        for (Cell cell : WaveSixForgePolicy.cells(Phase.WORKS_DOWN)) {
            if (cell.kind() != Kind.POOL) continue;
            poolCells.add(cell);
            poolMax = Math.max(poolMax, Math.hypot(cell.dx(), cell.dz()));
        }
        boolean[] seen = new boolean[poolCells.size()];
        int clusters = 0;
        for (int start = 0; start < poolCells.size(); start++) {
            if (seen[start]) continue;
            clusters++;
            java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
            seen[start] = true;
            queue.add(start);
            while (!queue.isEmpty()) {
                Cell current = poolCells.get(queue.poll());
                for (int other = 0; other < poolCells.size(); other++) {
                    if (seen[other]) continue;
                    Cell candidate = poolCells.get(other);
                    if (Math.hypot(current.dx() - candidate.dx(),
                            current.dz() - candidate.dz()) <= 2.5D) {
                        seen[other] = true;
                        queue.add(other);
                    }
                }
            }
        }
        check("three separate lakes are carved, saw " + clusters, clusters == 3);
        check("every lake cell stays inside the safety radius",
                poolMax <= WaveSixForgePolicy.MAX_RADIUS);
        // The advertised final-stage radius must agree with the clamped lakes:
        // an unclamped CHANNEL_LENGTH[1] used to report 36 blocks, so the surge
        // ring and the telegraph drew six blocks past the real trench network.
        check("the final-stage radius matches the clamped lakes",
                WaveSixForgePolicy.maxRadius(Phase.WORKS_DOWN) >= 24.0D
                        && WaveSixForgePolicy.maxRadius(Phase.WORKS_DOWN)
                        <= WaveSixForgePolicy.MAX_RADIUS);
        check("the lakes are a real dug area, not a token puddle", lakes >= 20);
        // A07/V7-85: a lake still has to be escapable. The escape rule keeps
        // every closed deep group one block shallow, and a lake mouth that a dry
        // bridge closes is exactly such a group, so the invariant is now
        // "deepest or a one-block step out" instead of a blind two-deep copy.
        // A07/V7-85: a run of one-deep lava is a way out only while it reaches
        // dry ground. A ring of lava that walls itself in -- every cell of the
        // run bordered by deeper lava -- is a trap even though each single cell
        // still stands beside a wall a player walks along. The test is on the
        // open area of every lava level, so a well one cell wide fails it and a
        // ring of shallow cells fails it too.
        java.util.Map<String, Integer> depths = new java.util.HashMap<>();
        for (Cell cell : WaveSixForgePolicy.cells(Phase.WORKS_DOWN)) {
            depths.put(cell.dx() + ":" + cell.dz(), cell.depth());
        }
        StringBuilder trapped = new StringBuilder();
        for (Cell cell : WaveSixForgePolicy.cells(Phase.WORKS_DOWN)) {
            int open = openSquares(depths, cell.dx(), cell.dz(), cell.depth());
            if (open < 1) trapped.append(cell).append(' ');
        }
        check("every lava cell stands beside lava of its own level (trapped="
                + trapped.toString().trim() + ")", trapped.length() == 0);
        // A07/V7-85: a two-deep cell has a one-block ledge beside it, so the
        // trench still asks for a step and not only a walk along the floor.
        boolean ledge = false;
        for (Cell cell : WaveSixForgePolicy.cells(Phase.WORKS_DOWN)) {
            if (cell.depth() != WaveSixForgePolicy.MAX_DEPTH) continue;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Integer at = depths.get((cell.dx() + d[0]) + ":" + (cell.dz() + d[1]));
                if (at != null && at == 1) ledge = true;
            }
        }
        check("a two-deep cell can step up onto a one-deep ledge", ledge);
    }


    /**
     * A07/V7-85: how many squares of the same lava level touch this one.
     *
     * <p>A lava cell a player can leave stands beside at least one other square
     * of its own level, reached sideways or diagonally when the corner is open.
     * A cell with none is a shaft: deeper lava on every side, so it can only
     * be climbed. That is exactly the pit the old plan left in a lake and in a
     * wide channel, and the settled plan must not contain it.</p>
     */
    private static int openSquares(java.util.Map<String, Integer> depths, int dx, int dz,
                                   int level) {
        int count = 0;
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1},
                {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            boolean corner = d[0] == 0 || d[1] == 0
                    || !depths.containsKey((dx + d[0]) + ":" + dz)
                    || !depths.containsKey(dx + ":" + (dz + d[1]));
            if (!corner) continue;
            Integer other = depths.get((dx + d[0]) + ":" + (dz + d[1]));
            if (other != null && other == level) count++;
        }
        if (count == 0 && level == WaveSixForgePolicy.MAX_DEPTH) {
            // A lake core is the deepest lava of the arena: the player climbs
            // one block onto its rim, and the rim is the step out.
            boolean rim = true;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Integer other = depths.get((dx + d[0]) + ":" + (dz + d[1]));
                if (other == null || other != 1) rim = false;
            }
            if (rim) count = 1;
        }
        return count;
    }

    private static Set<String> keys(Phase phase) {
        Set<String> result = new HashSet<>();
        for (Cell cell : WaveSixForgePolicy.cells(phase)) {
            result.add(cell.dx() + ":" + cell.dz());
        }
        return result;
    }

    private static int count(List<Cell> cells, Kind kind) {
        int total = 0;
        for (Cell cell : cells) if (cell.kind() == kind) total++;
        return total;
    }

    private static void check(String label, boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("WaveSixForgePolicy: " + label);
    }

    private static void check(String label, java.util.function.BooleanSupplier condition) {
        check(label, condition.getAsBoolean());
    }
}
