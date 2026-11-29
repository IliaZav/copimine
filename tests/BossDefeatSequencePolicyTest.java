import me.copimine.endevent.domain.BossDefeatSequencePolicy;
import me.copimine.endevent.domain.BossDefeatSequencePolicy.Stage;

import java.util.HashSet;
import java.util.Set;

public final class BossDefeatSequencePolicyTest {
    public static void main(String[] args) {
        testStagesAreOrderedAndBounded();
        testEveryModelStageHasItsOwnAuthoredClip();
        testHealthCommitsExactlyOnceAfterTheModelClips();
        testPresentationStaysInsideTheOwnerWindow();
        testStageProgressIsClamped();
        System.out.println("BossDefeatSequencePolicyTest OK");
    }

    private static void testStagesAreOrderedAndBounded() {
        require(BossDefeatSequencePolicy.stageAt(0) == Stage.STAGGER,
                "the death must begin with the stagger stage");
        require(BossDefeatSequencePolicy.stageAt(BossDefeatSequencePolicy.STAGGER_TICKS - 1L)
                        == Stage.STAGGER,
                "the stagger stage must own its final tick");
        require(BossDefeatSequencePolicy.stageAt(BossDefeatSequencePolicy.STAGGER_TICKS)
                        == Stage.KNEEL,
                "the kneel stage must start on the stagger boundary");
        require(BossDefeatSequencePolicy.stageAt(BossDefeatSequencePolicy.HEALTH_COMMIT_TICK - 1L)
                        == Stage.SHATTER,
                "shatter must be the last model stage");
        require(BossDefeatSequencePolicy.stageAt(BossDefeatSequencePolicy.HEALTH_COMMIT_TICK)
                        == Stage.CORE_STREAMS,
                "the post-death energy stage must start at the health commit");
        require(BossDefeatSequencePolicy.stageAt(BossDefeatSequencePolicy.TOTAL_TICKS)
                        == Stage.COMPLETE,
                "the presentation must be finite");
        require(BossDefeatSequencePolicy.stageAt(-50L) == Stage.STAGGER,
                "negative elapsed ticks must clamp to the first stage");
        require(BossDefeatSequencePolicy.stageAt(1_000_000L) == Stage.COMPLETE,
                "a huge elapsed value must clamp to COMPLETE");
    }

    private static void testEveryModelStageHasItsOwnAuthoredClip() {
        Set<String> clips = new HashSet<>();
        for (Stage stage : new Stage[]{Stage.STAGGER, Stage.KNEEL, Stage.SHATTER}) {
            String animation = BossDefeatSequencePolicy.animationFor(stage);
            require(animation != null && !animation.isBlank(),
                    stage + " must own an authored animation clip");
            require(clips.add(animation),
                    stage + " reused " + animation + "; every stage needs a distinct clip");
        }
        require(BossDefeatSequencePolicy.animationFor(Stage.CORE_STREAMS) == null,
                "the Core-stream stage must not send a body clip after death");
        require(BossDefeatSequencePolicy.animationFor(Stage.COMPLETE) == null,
                "the completed stage must not send a clip");
        require(BossDefeatSequencePolicy.startsAnimationAt(0L),
                "the first clip must be sent on the first tick");
        require(BossDefeatSequencePolicy.startsAnimationAt(BossDefeatSequencePolicy.STAGGER_TICKS),
                "the kneel clip must be sent on its boundary");
        require(BossDefeatSequencePolicy.startsAnimationAt(
                        BossDefeatSequencePolicy.STAGGER_TICKS + BossDefeatSequencePolicy.KNEEL_TICKS),
                "the shatter clip must be sent on its boundary");
        require(!BossDefeatSequencePolicy.startsAnimationAt(1L),
                "a clip must not be resent every tick");
    }

    private static void testHealthCommitsExactlyOnceAfterTheModelClips() {
        int commits = 0;
        for (int tick = 0; tick <= BossDefeatSequencePolicy.TOTAL_TICKS + 5; tick++) {
            if (BossDefeatSequencePolicy.commitsHealthAt(tick)) {
                commits++;
            }
        }
        require(commits == 1, "real health must commit exactly once, got " + commits);
        require(BossDefeatSequencePolicy.commitsHealthAt(BossDefeatSequencePolicy.HEALTH_COMMIT_TICK),
                "health must commit on the documented tick");
        require(BossDefeatSequencePolicy.HEALTH_COMMIT_TICK
                        == BossDefeatSequencePolicy.STAGGER_TICKS
                        + BossDefeatSequencePolicy.KNEEL_TICKS
                        + BossDefeatSequencePolicy.SHATTER_TICKS,
                "the health commit must follow every authored model clip");
        require(BossDefeatSequencePolicy.CORE_STREAM_TICKS > 0
                        && BossDefeatSequencePolicy.TOTAL_TICKS
                        == BossDefeatSequencePolicy.HEALTH_COMMIT_TICK
                        + BossDefeatSequencePolicy.CORE_STREAM_TICKS,
                "the bounded Core-stream stage must complete the presentation");
    }

    private static void testPresentationStaysInsideTheOwnerWindow() {
        require(BossDefeatSequencePolicy.withinOwnerWindow(),
                "the 14 s presentation must stay inside the owner's 12–20 s window");
        require(BossDefeatSequencePolicy.TOTAL_TICKS / 20.0D >= 12.0D
                        && BossDefeatSequencePolicy.TOTAL_TICKS / 20.0D <= 20.0D,
                "at 20 TPS the presentation must last 12–20 seconds");
        require(BossDefeatSequencePolicy.HEALTH_COMMIT_TICK / 20.0D >= 5.0D,
                "the model must remain visible long enough to stage the death");
    }

    private static void testStageProgressIsClamped() {
        require(Math.abs(BossDefeatSequencePolicy.stageProgress(0L)) < 1.0E-9D,
                "progress must start at zero");
        require(BossDefeatSequencePolicy.stageProgress(BossDefeatSequencePolicy.TOTAL_TICKS) == 1.0D,
                "progress must end at one");
        require(BossDefeatSequencePolicy.stageProgress(-5L) == 0.0D,
                "negative progress must clamp to zero");
        require(BossDefeatSequencePolicy.stageProgress(5_000L) == 1.0D,
                "progress past the end must clamp to one");
        for (int tick = 0; tick <= BossDefeatSequencePolicy.TOTAL_TICKS; tick++) {
            double progress = BossDefeatSequencePolicy.stageProgress(tick);
            require(progress >= 0.0D && progress <= 1.0D,
                    "progress must stay normalised at tick " + tick);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
