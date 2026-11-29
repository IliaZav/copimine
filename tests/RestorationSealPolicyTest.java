import me.copimine.endevent.domain.RestorationSealPolicy;
import me.copimine.endevent.domain.RestorationSealPolicy.Bounds;

public final class RestorationSealPolicyTest {
    public static void main(String[] args) {
        testBoundsAreInclusiveAndFinite();
        testOnlyCrossingTheRestoredEdgeIsBlocked();
        testTeleportCannotLeaveTheSealedSquare();
        testPlayersOutsideTheAffectedVolumeAreNotCaptured();
        testVerticalAndBodyTolerance();
        System.out.println("RestorationSealPolicyTest OK");
    }

    private static void testBoundsAreInclusiveAndFinite() {
        Bounds bounds = new Bounds(10, 60, 10, 20, 70, 20);
        require(bounds.containsBody(10.0D, 60.0D, 10.0D),
                "the minimum corner is part of the restored square");
        require(bounds.containsBody(20.99D, 61.0D, 20.99D),
                "the maximum block is inclusive");
        require(!bounds.containsBody(21.0D, 61.0D, 15.0D),
                "one block past the wall is outside");
        boolean rejected = false;
        try {
            new Bounds(20, 60, 10, 10, 70, 20);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        require(rejected, "inverted bounds must be rejected");
    }

    private static void testOnlyCrossingTheRestoredEdgeIsBlocked() {
        Bounds bounds = new Bounds(10, 60, 10, 20, 70, 20);
        require(!RestorationSealPolicy.blocksTransition(bounds, 14.0D, 14.0D, 15.0D, 15.0D),
                "movement inside the square must stay free");
        require(RestorationSealPolicy.blocksTransition(bounds, 20.6D, 14.0D, 21.2D, 14.0D),
                "walking through the restored east wall must be blocked");
        require(RestorationSealPolicy.blocksTransition(bounds, 14.0D, 10.2D, 14.0D, 9.6D),
                "walking through the restored north wall must be blocked");
        require(!RestorationSealPolicy.blocksTransition(bounds, 30.0D, 30.0D, 31.0D, 31.0D),
                "a player already outside must not be trapped by the seal");
        require(!RestorationSealPolicy.blocksTransition(null, 0.0D, 0.0D, 99.0D, 99.0D),
                "an absent seal must block nothing");
    }

    private static void testTeleportCannotLeaveTheSealedSquare() {
        Bounds bounds = new Bounds(10, 60, 10, 20, 70, 20);
        require(RestorationSealPolicy.blocksTeleport(bounds, 100.0D, 100.0D),
                "an ender pearl or plugin teleport out must be refused");
        require(!RestorationSealPolicy.blocksTeleport(bounds, 12.0D, 12.0D),
                "a teleport to a valid interior landing must stay allowed");
        require(RestorationSealPolicy.blocksTeleport(bounds, 15.0D, 21.5D),
                "a teleport past the restored wall must be refused");
    }

    private static void testPlayersOutsideTheAffectedVolumeAreNotCaptured() {
        Bounds bounds = new Bounds(10, 60, 10, 20, 70, 20);
        require(RestorationSealPolicy.shouldSeal(bounds, 15.0D, 61.0D, 15.0D),
                "a player inside the restored square must be sealed");
        require(!RestorationSealPolicy.shouldSeal(bounds, 35.0D, 61.0D, 15.0D),
                "a spectator in the outer ring must not be sealed");
        require(!RestorationSealPolicy.shouldSeal(bounds, 15.0D, 120.0D, 15.0D),
                "an unrelated floor above the arena must not be sealed");
        require(!RestorationSealPolicy.shouldSeal(bounds, 15.0D, 10.0D, 15.0D),
                "an unrelated floor below the arena must not be sealed");
        require(!RestorationSealPolicy.shouldSeal(null, 15.0D, 61.0D, 15.0D),
                "no bounds means no seal");
    }

    private static void testVerticalAndBodyTolerance() {
        Bounds bounds = new Bounds(0, 64, 0, 40, 90, 40);
        require(RestorationSealPolicy.shouldSeal(bounds, 0.5D, 63.0D, 0.5D),
                "a body standing on the restored floor must be included");
        require(RestorationSealPolicy.shouldSeal(bounds, 39.5D, 91.5D, 39.5D),
                "a jumping body at the ceiling band must be included");
        require(!RestorationSealPolicy.shouldSeal(bounds, 0.5D, 92.5D, 0.5D),
                "a body clearly above the band is not sealed");
        require(RestorationSealPolicy.SEAL_TICKS > 0
                        && RestorationSealPolicy.SEAL_TICKS <= 200,
                "the seal must be a short bounded window");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
