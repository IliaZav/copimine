import me.copimine.endevent.domain.EndEventTransferVolumePolicy;
import me.copimine.endevent.domain.EndEventTransferVolumePolicy.Hall;
import me.copimine.endevent.domain.EndEventTransferVolumePolicy.Volume;

/**
 * V7-80 (audit A02): the client is transferred into one fixed volume.
 *
 * <p>The bridge used to widen the arena when the Last Seal hall opened, so a
 * player who was already bound received a second, larger region for the same
 * generation. The client rejects that on purpose
 * ({@code End Event context reassertion changed the active arena bounds}), and
 * the real client then stopped applying data. This probe pins the rule that
 * replaces the mistake: the volume is computed from the plan the attempt
 * already owns, so the same generation always produces the same region.</p>
 */
public final class EndEventTransferVolumePolicyTest {
    private static int checks;

    private EndEventTransferVolumePolicyTest() {
    }

    public static void main(String[] args) {
        noPlanMeansTheSquareAlone();
        thePlanIsCoveredBeforeTheRevealAndAfter();
        theVolumeNeverShrinksWhenAHallAppears();
        aDuplicateBindIsStable();
        theVolumeCoversTheHallDescent();
        invertedOrDegenerateInputIsRefused();
        System.out.println("EndEventTransferVolumePolicyTest: PASS (" + checks + " checks)");
    }

    private static void noPlanMeansTheSquareAlone() {
        Volume square = EndEventTransferVolumePolicy.of(2014, 10, 2014, 2082, 134, 2082, null);
        check(square.minX() == 2014 && square.maxX() == 2082, "the square is kept horizontally");
        check(square.minY() == 10 && square.maxY() == 134, "the square is kept vertically");
        check(square.minZ() == 2014 && square.maxZ() == 2082, "the square is kept on Z");
    }

    private static void thePlanIsCoveredBeforeTheRevealAndAfter() {
        Hall hall = new Hall(2048, 2048, 40, 12, 18);
        Volume volume = EndEventTransferVolumePolicy.of(2014, 10, 2014, 2082, 134, 2082, hall);
        // The hall reaches past the square on every side here, so the volume
        // has to grow to contain it even though it is still collapsed.
        check(volume.minX() == 2008 && volume.maxX() == 2088, "the hall radius widens X");
        check(volume.minZ() == 2008 && volume.maxZ() == 2088, "the hall radius widens Z");
        check(volume.minY() == 10, "the arena floor still bounds the descent");
    }

    private static void theVolumeNeverShrinksWhenAHallAppears() {
        Volume square = EndEventTransferVolumePolicy.of(2014, 10, 2014, 2082, 134, 2082, null);
        Volume withHall = EndEventTransferVolumePolicy.of(2014, 10, 2014, 2082, 134, 2082,
                new Hall(2048, 2048, 20, 12, 18));
        check(withHall.minX() <= square.minX() && withHall.maxX() >= square.maxX(),
                "a hall only ever enlarges the horizontal volume");
        check(withHall.minZ() <= square.minZ() && withHall.maxZ() >= square.maxZ(),
                "a hall only ever enlarges the depth of the volume");
        check(withHall.minY() <= square.minY(), "a hall only ever lowers the floor");
    }

    private static void aDuplicateBindIsStable() {
        Hall hall = new Hall(2048, 2048, 40, 12, 18);
        Volume bound = EndEventTransferVolumePolicy.of(2014, 10, 2014, 2082, 134, 2082, hall);
        // The reveal changes nothing about the plan, so the same generation
        // recomputes the identical volume. That is what makes the re-bind legal.
        Volume again = EndEventTransferVolumePolicy.of(2014, 10, 2014, 2082, 134, 2082, hall);
        check(bound.equals(again), "the plan produces the same volume before and after the reveal");
        check(EndEventTransferVolumePolicy.stableForGeneration(bound, again),
                "an identical re-bind is accepted");
        check(!EndEventTransferVolumePolicy.stableForGeneration(bound,
                        EndEventTransferVolumePolicy.of(2014, 10, 2014, 2082, 134, 2082, null)),
                "a smaller re-bind of the same generation is not");
        check(EndEventTransferVolumePolicy.stableForGeneration(null, bound),
                "the first bind of a generation is always allowed");
    }

    private static void theVolumeCoversTheHallDescent() {
        // A hall whose floor is below the arena's own floor must still be
        // inside the announced volume, or a falling player is dropped.
        Volume volume = EndEventTransferVolumePolicy.of(2014, 40, 2014, 2082, 134, 2082,
                new Hall(2048, 2048, 12, 20, 34));
        check(volume.minY() == 20, "the hall floor is covered");
        Volume deeper = EndEventTransferVolumePolicy.of(2014, 40, 2014, 2082, 134, 2082,
                new Hall(2048, 2048, 12, 34, 20));
        check(deeper.minY() == 20, "the rescue landing is covered as well");
    }

    private static void invertedOrDegenerateInputIsRefused() {
        boolean refused = false;
        try {
            EndEventTransferVolumePolicy.of(2014, 10, 2014, 2013, 134, 2082, null);
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        check(refused, "an inverted arena is never a volume");
        refused = false;
        try {
            EndEventTransferVolumePolicy.of(2014, 10, 2014, 2082, 134, 2082, new Hall(2048, 2048, 0, 12, 18));
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        check(refused, "a hall without a radius is not a plan");
        Volume volume = EndEventTransferVolumePolicy.of(0, 0, 0, 10, 10, 10, new Hall(10, 10, 3, 1, 1));
        check(volume.maxX() == 13 && volume.maxZ() == 13, "a hall on the corner is fully covered");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
    }
}
