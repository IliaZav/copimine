import me.copimine.endevent.domain.ArenaEvacuationLadderPolicy;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * V7-42: the restore evacuation must offer distinct, ordered, bounded landing
 * offsets for every roster size, starting at the authored landing.
 */
public final class ArenaEvacuationLadderPolicyTest {
    private static int failures = 0;

    public static void main(String[] args) {
        firstOffsetIsTheAuthoredLanding();
        offsetsAreDistinctAndOrdered();
        everyRosterSizeFits();
        boundsAndDegenerateInputs();
        insideIsInclusive();
        System.out.println(failures == 0 ? "ArenaEvacuationLadderPolicyTest OK"
                : "ArenaEvacuationLadderPolicyTest FAILURES " + failures);
        if (failures != 0) System.exit(1);
    }

    private static void firstOffsetIsTheAuthoredLanding() {
        for (int halfExtent : new int[]{1, 2, 5, 32}) {
            List<int[]> offsets = ArenaEvacuationLadderPolicy.offsetsWithin(halfExtent, 20);
            check("first offset is (0,0) at " + halfExtent,
                    offsets.get(0)[0] == 0 && offsets.get(0)[1] == 0);
        }
    }

    private static void offsetsAreDistinctAndOrdered() {
        List<int[]> offsets = ArenaEvacuationLadderPolicy.offsetsWithin(8, 64);
        Set<String> seen = new HashSet<>();
        int previousRadius = -1;
        int previousManhattan = -1;
        for (int[] offset : offsets) {
            check("offset is inside the half extent", ArenaEvacuationLadderPolicy.inside(
                    offset[0], offset[1], 8));
            check("offset is distinct", seen.add(offset[0] + ":" + offset[1]));
            int radius = Math.max(Math.abs(offset[0]), Math.abs(offset[1]));
            int manhattan = Math.abs(offset[0]) + Math.abs(offset[1]);
            check("radius never decreases", radius >= previousRadius);
            if (radius == previousRadius) {
                check("manhattan never decreases inside a ring", manhattan >= previousManhattan);
            }
            previousRadius = radius;
            previousManhattan = manhattan;
        }
    }

    private static void everyRosterSizeFits() {
        for (int players : new int[]{2, 5, 10, 11, 20}) {
            List<int[]> offsets = ArenaEvacuationLadderPolicy.offsetsWithin(32, players);
            Set<String> seen = new HashSet<>();
            for (int[] offset : offsets) seen.add(offset[0] + ":" + offset[1]);
            check("roster " + players + " gets one distinct spot each", seen.size() == players);
        }
    }

    private static void boundsAndDegenerateInputs() {
        check("zero extent still yields the authored landing",
                ArenaEvacuationLadderPolicy.offsetsWithin(0, 10).size() == 1);
        check("negative maximum yields no landing",
                ArenaEvacuationLadderPolicy.offsetsWithin(4, -3).isEmpty());
        check("requested count is capped",
                ArenaEvacuationLadderPolicy.offsetsWithin(64, 10_000).size()
                        == ArenaEvacuationLadderPolicy.MAX_OFFSETS);
        check("extent is capped",
                ArenaEvacuationLadderPolicy.offsetsWithin(10_000, 10_000).size()
                        == ArenaEvacuationLadderPolicy.MAX_OFFSETS);
    }

    private static void insideIsInclusive() {
        check("edge is inside", ArenaEvacuationLadderPolicy.inside(3, -3, 3));
        check("outside is rejected", !ArenaEvacuationLadderPolicy.inside(4, 0, 3));
    }

    private static void check(String name, boolean condition) {
        if (!condition) {
            System.out.println("FAIL " + name);
            failures++;
        }
    }
}
