import java.util.List;
import java.util.Set;
import java.util.UUID;
import me.copimine.endevent.domain.ChamberIsolationPolicy;
import me.copimine.endevent.domain.Wave7EchoDuelCellPolicy;

/**
 * ECHO-002/ECHO-005: the personal Echo is ONE shared combat region.
 *
 * <p>Owners keep a stable lane identity (spawn point, actor lookup key) but no
 * longer own an exclusive walled cell. Pair isolation is the server owner-pair
 * rule, so this test only checks geometry: stable lanes, an exactly covered
 * ring, region-wide movement for admitted owners, and fail-closed boundaries.
 */
public final class Wave7EchoDuelCellPolicyTest {
    public static void main(String[] args) {
        lanesAreStableAndCoverOneRegion();
        everyAdmittedOwnerMayUseTheWholeRegion();
        regionBoundariesFailClosed();
        everyPointOfTheAuthoredRingIsOwned();
        invalidAssignmentsAreRejected();
        System.out.println("Wave7EchoDuelCellPolicyTest OK");
    }

    private static void lanesAreStableAndCoverOneRegion() {
        List<UUID> owners = List.of(id(5), id(2), id(4), id(1), id(3));
        var cells = Wave7EchoDuelCellPolicy.sharedRegionPlan(1, owners.size(), owners);
        var reversed = Wave7EchoDuelCellPolicy.sharedRegionPlan(1, owners.size(),
                List.of(id(3), id(1), id(4), id(2), id(5)));
        check(cells.equals(reversed), "lane assignment is stable across roster iteration order");
        check(cells.size() == owners.size(), "each Echo owner receives one lane");
        for (int index = 0; index < cells.size(); index++) {
            var cell = cells.get(index);
            check(cell.owner().equals(id(index + 1)), "lanes follow canonical owner order");
            check(cell.ordinal() == index && cell.ownerCount() == owners.size(),
                    "lane identity includes its stable position and roster size");
            double x = Math.cos(cell.centerAngleRadians()) * 10.0D;
            double z = Math.sin(cell.centerAngleRadians()) * 10.0D;
            long containing = cells.stream().filter(candidate -> candidate.contains(x, z)).count();
            check(cell.contains(x, z) && containing == 1,
                    "each owner's start point belongs to exactly their own lane");
        }
        for (int index = 0; index + 1 < cells.size(); index++) {
            double lowerEdge = cells.get(index).centerAngleRadians() + cells.get(index).halfWidthRadians();
            double upperEdge = cells.get(index + 1).centerAngleRadians() - cells.get(index + 1).halfWidthRadians();
            check(Math.abs(lowerEdge - upperEdge) < 1.0E-9D,
                    "neighbouring lanes share exactly one edge; no dead corridor between duels");
        }
        // A point just inside a shared edge belongs to the region. The exact
        // edge is a measure-zero line, so a body standing on it is the only
        // case that may be refused.
        var first = cells.get(0);
        double edge = first.centerAngleRadians() + first.halfWidthRadians() - 1.0E-4D;
        double edgeX = Math.cos(edge) * 10.0D;
        double edgeZ = Math.sin(edge) * 10.0D;
        check(Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(cells, id(1), edgeX, edgeZ),
                "the lane edge belongs to the shared region");
    }

    private static void everyAdmittedOwnerMayUseTheWholeRegion() {
        var owners = List.of(id(1), id(2), id(3));
        var cells = Wave7EchoDuelCellPolicy.sharedRegionPlan(1, owners.size(), owners);
        for (var lane : cells) {
            for (var other : cells) {
                double x = Math.cos(other.centerAngleRadians()) * 10.0D;
                double z = Math.sin(other.centerAngleRadians()) * 10.0D;
                check(Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(cells, lane.owner(), x, z),
                        "an admitted owner may cross into a neighbour's lane");
            }
        }
        check(!Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(cells, id(9), 10.0D, 0.0D),
                "a player outside the admitted roster has no region access");
        check(!Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(cells, null, 10.0D, 0.0D),
                "missing owner identity has no region access");
    }

    private static void regionBoundariesFailClosed() {
        var cells = Wave7EchoDuelCellPolicy.sharedRegionPlan(0, 2, List.of(id(1), id(2)));
        check(!Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(cells, id(1), 0.0D, 0.0D),
                "the Core column is outside the shared combat region");
        check(!Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(cells, id(1), 26.0D, 0.0D),
                "outside the authored ring is outside the shared region");
        check(!Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(cells, id(1),
                        Double.NaN, 0.0D),
                "non-finite positions are rejected");
        check(!Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(List.of(), id(1), 10.0D, 0.0D),
                "an empty plan admits nobody");
        var secondLane = cells.get(1);
        check(Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(cells, id(2),
                        Math.cos(secondLane.centerAngleRadians()) * 10.0D,
                        Math.sin(secondLane.centerAngleRadians()) * 10.0D),
                "the second owner still uses the whole region");
        Set<UUID> seen = Set.copyOf(ownersOf(cells));
        check(seen.equals(Set.of(id(1), id(2))), "the plan carries exactly the admitted owners");
    }

    /**
     * V7-79 (audit A13): a lane edge used to belong to no lane, so the union of
     * the lanes was a set of pencils with hairlines of unowned ring between
     * them, and the exact inner ring was refused because hypot() rounded it
     * outwards. Every interior point of the authored ring must now be reachable
     * by every admitted owner of the shared region, every lane edge must be
     * owned by a lane, and a body one block past a shared edge must still be
     * inside the region.
     */
    private static void everyPointOfTheAuthoredRingIsOwned() {
        for (int ownerCount : new int[]{1, 2, 3, 4, 5, 10, 11, 20}) {
            List<UUID> owners = new java.util.ArrayList<>();
            for (int index = 0; index < ownerCount; index++) owners.add(id(index + 1));
            var ring = Wave7EchoDuelCellPolicy.sharedRegionPlan(1, ownerCount, owners);
            double inner = ChamberIsolationPolicy.INNER_RADIUS;
            double outer = ChamberIsolationPolicy.OUTER_RADIUS;
            UUID roamer = ring.get(0).owner();
            for (int r = 0; r <= 12; r++) {
                double radius = inner + 1.0E-6D + (outer - inner - 2.0E-6D) * r / 12.0D;
                for (int a = 0; a < 720; a++) {
                    double angle = -Math.PI + 2.0D * Math.PI * a / 720.0D;
                    double x = Math.cos(angle) * radius;
                    double z = Math.sin(angle) * radius;
                    check(Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(ring, roamer, x, z),
                            "every owner may use the whole ring, owners=" + ownerCount);
                    if (onALaneEdge(ring, angle)) continue;
                    long owned = ring.stream()
                            .filter(lane -> Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(
                                    ring, lane.owner(), x, z))
                            .count();
                    check(owned == ownerCount, "interior point r=" + radius + " angle=" + angle
                            + " of a shared " + ownerCount + "-owner ring is reachable by every owner");
                }
            }
            // Both authored ring radii are owned at the inner side of the ring.
            for (double radius : new double[]{inner, outer}) {
                for (int a = 0; a < 16; a++) {
                    double angle = -Math.PI + 2.0D * Math.PI * a / 16.0D + Math.PI / 32.0D;
                    var lane = laneFor(ring, angle);
                    check(Wave7EchoDuelCellPolicy.allowsSharedRegionAccess(
                                    ring, lane.owner(), Math.cos(angle) * radius, Math.sin(angle) * radius),
                            "the authored ring edge r=" + radius + " is inside the ring, owners=" + ownerCount);
                }
            }
            assertJustInsideAHole(laneFor(ring, -Math.PI / 2.0D), inner - 0.5D, outer + 0.5D);
        }

        // Chamber struts: every lane edge of a room is owned, and one block past
        // the edge is still inside the room.
        for (int chambers = 2; chambers <= ChamberIsolationPolicy.MAX_CHAMBERS; chambers++) {
            for (int ownerCount : new int[]{1, 3, 5, 10, 20}) {
                List<UUID> owners = new java.util.ArrayList<>();
                for (int index = 0; index < ownerCount; index++) owners.add(id(index + 1));
                for (int chamber = 0; chamber < chambers; chamber++) {
                    var plan = Wave7EchoDuelCellPolicy.plan(chamber, chambers, owners);
                    for (int index = 0; index + 1 < plan.size(); index++) {
                        // Only the seams between neighbouring lanes are shared; the
                        // two outer edges are the room's own walls.
                        double edge = plan.get(index).centerAngleRadians() + plan.get(index).halfWidthRadians();
                        for (double radius : new double[]{4.0D, 10.0D, 17.0D}) {
                            check(laneContainsAny(plan, edge, radius),
                                    "the shared lane edge of a chamber strut is owned: chambers="
                                    + chambers + " owners=" + ownerCount + " chamber=" + chamber);
                            if (index + 1 < plan.size() - 1) {
                                // A block of arc is wider than a 20-owner lane, so
                                // probe one step past the seam only where that step
                                // still lands inside this same lane.
                                double step = 2.0D / Math.max(1.0D, radius);
                                if (step < plan.get(index).halfWidthRadians()) {
                                    check(laneContainsAny(plan, edge + step, radius),
                                            "the lane beyond a shared edge is owned: chambers=" + chambers
                                            + " owners=" + ownerCount + " chamber=" + chamber + " lane=" + index);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Whether any lane of the plan owns the point at the given authored angle. */
    private static boolean laneContainsAny(List<Wave7EchoDuelCellPolicy.Cell> cells, double angle, double radius) {
        double x = Math.cos(angle) * radius;
        double z = Math.sin(angle) * radius;
        return cells.stream().anyMatch(lane -> lane.contains(x, z));
    }

    /** The plan's lane that owns the given authored angle. */
    private static Wave7EchoDuelCellPolicy.Cell laneFor(List<Wave7EchoDuelCellPolicy.Cell> cells, double angle) {
        for (var lane : cells) {
            double delta = wrap(angle - lane.centerAngleRadians());
            if (Math.abs(delta) <= lane.halfWidthRadians()) return lane;
        }
        throw new AssertionError("authored angle " + angle + " belongs to no lane");
    }

    /** The angle one block past the given edge, on the given side. */
    private static double pastEdge(double edge, double step) {
        return edge + step;
    }

    /** The point is within the test's own float slack of a lane edge. */
    private static boolean onALaneEdge(List<Wave7EchoDuelCellPolicy.Cell> cells, double angle) {
        for (var lane : cells) {
            double delta = Math.abs(wrap(angle - lane.centerAngleRadians()));
            if (Math.abs(delta - lane.halfWidthRadians()) < 1.0E-6D) return true;
        }
        return false;
    }

    /** The Core column and everything outside the ring stay refused. */
    private static void assertJustInsideAHole(Wave7EchoDuelCellPolicy.Cell lane, double inner, double outer) {
        for (double radius : new double[]{inner, outer}) {
            for (double angle : new double[]{0.0D, -Math.PI / 2.0D, 1.3D}) {
                if (angle == -Math.PI / 2.0D) continue;
                check(!lane.contains(Math.cos(angle) * radius, Math.sin(angle) * radius),
                        "r=" + radius + " is outside the authored ring");
            }
        }
    }

    private static double wrap(double angle) {
        return Math.atan2(Math.sin(angle), Math.cos(angle));
    }

    private static List<UUID> ownersOf(List<Wave7EchoDuelCellPolicy.Cell> cells) {
        return cells.stream().map(Wave7EchoDuelCellPolicy.Cell::owner).toList();
    }

    private static void invalidAssignmentsAreRejected() {
        expectRejected(() -> Wave7EchoDuelCellPolicy.sharedRegionPlan(4, 1, List.of(id(1))),
                "room outside chamber count rejected");
        expectRejected(() -> Wave7EchoDuelCellPolicy.sharedRegionPlan(0, 0, List.of()),
                "empty roster rejected");
        expectRejected(() -> Wave7EchoDuelCellPolicy.sharedRegionPlan(0, 2, List.of(id(1))),
                "roster smaller than the declared size rejected");
        expectRejected(() -> Wave7EchoDuelCellPolicy.sharedRegionPlan(0, 2, List.of(id(1), id(1))),
                "duplicate duel owner rejected");
        expectRejected(() -> Wave7EchoDuelCellPolicy.sharedRegionPlan(0, 2,
                        java.util.Arrays.asList(id(1), null)),
                "null owner rejected");
        expectRejected(() -> Wave7EchoDuelCellPolicy.sharedRegionPlan(0, 21,
                        java.util.stream.IntStream.range(1, 22)
                                .mapToObj(Wave7EchoDuelCellPolicyTest::id).toList()),
                "oversized owner set rejected");
    }

    private static UUID id(long value) { return new UUID(0L, value); }

    private static void expectRejected(Runnable action, String reason) {
        try { action.run(); throw new AssertionError(reason); }
        catch (IllegalArgumentException expected) { }
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
