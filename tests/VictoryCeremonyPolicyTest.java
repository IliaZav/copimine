import me.copimine.endevent.domain.VictoryCeremonyPolicy;
import me.copimine.endevent.domain.VictoryCeremonyPolicy.Artifact;
import me.copimine.endevent.domain.VictoryCeremonyPolicy.Entry;
import me.copimine.endevent.domain.VictoryCeremonyPolicy.Stage;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class VictoryCeremonyPolicyTest {
    public static void main(String[] args) {
        testOnlyActuallyIssuedArtifactsAreShown();
        testRareArtifactIsTheOnlyRareEntry();
        testShardDisplaysAreBounded();
        testTimelineIsOrderedAndBounded();
        testOrbitIsDeterministicAndStable();
        System.out.println("VictoryCeremonyPolicyTest OK");
    }

    private static void testOnlyActuallyIssuedArtifactsAreShown() {
        require(VictoryCeremonyPolicy.entries(0, false, false).isEmpty(),
                "an empty outcome must show no artifacts");
        List<Entry> shardOnly = VictoryCeremonyPolicy.entries(3, false, false);
        require(shardOnly.size() == 3, "three winners must display three shards");
        require(shardOnly.stream().allMatch(entry -> entry.artifact() == Artifact.SHARD),
                "a lost night-cloak roll must not be displayed");
        List<Entry> withCloak = VictoryCeremonyPolicy.entries(2, true, false);
        require(withCloak.stream().anyMatch(entry -> entry.artifact() == Artifact.NIGHT_CLOAK),
                "a won night-cloak roll must be displayed");
        // The rare cloak is only shown to its actual winners, so it needs at
        // least one shard slot to attach to; zero winners can never see it.
        require(VictoryCeremonyPolicy.entries(0, 1, false).isEmpty(),
                "a rare roll with no winner of record must not be displayed");
        require(VictoryCeremonyPolicy.entries(1, 1, false).stream()
                        .anyMatch(entry -> entry.artifact() == Artifact.NIGHT_CLOAK),
                "the rare roll is displayed with its winner");
        require(VictoryCeremonyPolicy.entries(0, false, false).stream()
                        .noneMatch(entry -> entry.artifact() == Artifact.RETURN_STONE),
                "an unaccepted return stone must not be displayed");
        require(VictoryCeremonyPolicy.entries(0, false, true).stream()
                        .anyMatch(entry -> entry.artifact() == Artifact.RETURN_STONE),
                "an accepted return stone must be displayed");
        for (int count = 0; count <= 20; count++) {
            List<Entry> entries = VictoryCeremonyPolicy.entries(count, false, true);
            long shards = entries.stream().filter(entry -> entry.artifact() == Artifact.SHARD).count();
            require(shards == count, "every lawful winner must be represented once");
            long stones = entries.stream()
                    .filter(entry -> entry.artifact() == Artifact.RETURN_STONE).count();
            require(stones == 1, "the return stone must be displayed at most once");
        }
    }

    private static void testRareArtifactIsTheOnlyRareEntry() {
        List<Entry> entries = VictoryCeremonyPolicy.entries(4, true, true);
        Set<Artifact> rare = new HashSet<>();
        for (Entry entry : entries) {
            if (entry.rare()) {
                rare.add(entry.artifact());
            }
        }
        require(rare.size() == 1 && rare.contains(Artifact.NIGHT_CLOAK),
                "only the actually-won night cloak may carry the rare accent");
        require(VictoryCeremonyPolicy.entries(4, false, true).stream()
                        .noneMatch(Entry::rare),
                "no entry may be rare when the cloak roll was lost");
        boolean rejected = false;
        try {
            new Entry(Artifact.SHARD, true);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        require(rejected, "a common artifact must not be marked rare");
    }

    private static void testShardDisplaysAreBounded() {
        require(VictoryCeremonyPolicy.entries(-5, false, false).isEmpty(),
                "negative winner counts must clamp to zero");
        require(VictoryCeremonyPolicy.entries(1_000, false, false).size()
                        == VictoryCeremonyPolicy.MAX_SHARD_DISPLAYS,
                "a malformed roster must not create unbounded displays");
        require(VictoryCeremonyPolicy.MAX_SHARD_DISPLAYS >= 20,
                "the ceremony must represent a full canonical roster");
    }

    private static void testTimelineIsOrderedAndBounded() {
        require(VictoryCeremonyPolicy.stageAt(0) == Stage.CORE_AWAKEN,
                "the ceremony must begin at the Core");
        require(VictoryCeremonyPolicy.stageAt(VictoryCeremonyPolicy.CORE_AWAKEN_TICKS)
                        == Stage.RINGS,
                "rings must follow the Core awakening");
        require(VictoryCeremonyPolicy.stageAt(VictoryCeremonyPolicy.artifactsAppearAt())
                        == Stage.ARTIFACTS,
                "artifacts must appear after the rings");
        require(VictoryCeremonyPolicy.stageAt(VictoryCeremonyPolicy.rareFocusAt())
                        == Stage.RARE_FOCUS,
                "the rare accent must follow the artifact reveal");
        require(VictoryCeremonyPolicy.stageAt(VictoryCeremonyPolicy.disperseAt())
                        == Stage.DISPERSE,
                "recipient streams must follow the rare accent");
        require(VictoryCeremonyPolicy.stageAt(VictoryCeremonyPolicy.TOTAL_TICKS)
                        == Stage.COMPLETE,
                "the ceremony must be finite");
        require(VictoryCeremonyPolicy.stageAt(-10L) == Stage.CORE_AWAKEN,
                "negative ticks must clamp to the first stage");
        require(VictoryCeremonyPolicy.stageAt(100_000L) == Stage.COMPLETE,
                "a late tick must not restart the ceremony");
        require(VictoryCeremonyPolicy.withinOwnerWindow(),
                "the ceremony must remain a bounded 10-20 s presentation");
        require(VictoryCeremonyPolicy.TOTAL_TICKS / 20.0D >= 10.0D
                        && VictoryCeremonyPolicy.TOTAL_TICKS / 20.0D <= 20.0D,
                "the visual sequence must fit the owner's bounded window");
        require(VictoryCeremonyPolicy.disperseAt() > VictoryCeremonyPolicy.rareFocusAt()
                        && VictoryCeremonyPolicy.rareFocusAt()
                        > VictoryCeremonyPolicy.artifactsAppearAt(),
                "stage boundaries must be strictly increasing");
    }

    private static void testOrbitIsDeterministicAndStable() {
        double first = VictoryCeremonyPolicy.orbitAngle(2, 5, 130L);
        double again = VictoryCeremonyPolicy.orbitAngle(2, 5, 130L);
        require(first == again, "the orbit position must be deterministic");
        require(Math.abs(VictoryCeremonyPolicy.orbitAngle(0, 0, 0L)) < 1.0E-9D,
                "a malformed zero count must not divide by zero");
        for (int index = 0; index < 20; index++) {
            double bob = VictoryCeremonyPolicy.bobOffset(index, 77L);
            require(bob >= -0.14D && bob <= 0.14D,
                    "the bob must stay a small readable offset");
        }
        require(VictoryCeremonyPolicy.entries(3, true, true).get(3).rare(),
                "the rare entry must keep its position in the ordered reveal");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
