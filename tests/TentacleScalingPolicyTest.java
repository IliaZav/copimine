import me.copimine.endevent.domain.TentacleScalingPolicy;
import me.copimine.endevent.domain.BossPhase;

public final class TentacleScalingPolicyTest {
    public static void main(String[] args) {
        check(TentacleScalingPolicy.DEFAULT_LOGICAL_LENGTH >= 6.0D,
                "tentacle visual must be at least six blocks tall");
        check(TentacleScalingPolicy.DEFAULT_HITBOX_HEIGHT
                        == TentacleScalingPolicy.DEFAULT_LOGICAL_LENGTH,
                "tentacle hitbox height must follow the visible rig length");
        check(TentacleScalingPolicy.DEFAULT_HITBOX_WIDTH >= 1.8D,
                "tentacle hitbox must be wide enough to hit the visible body");
        check(TentacleScalingPolicy.DEFAULT_CLIENT_RENDER_SCALE == 1.0D,
                "six-segment client rig must not apply a second scale multiplier");
        check(TentacleScalingPolicy.MIN_SPAWN_SEPARATION >= 2.5D,
                "tentacle roots must not overlap so every cast remains readable");
        // V7 §12.1: the permanent defender doubles the authored rig to 9-10
        // blocks and its carrier box must end with the visible body.
        check(TentacleScalingPolicy.PERMANENT_MODEL_MULTIPLIER == 2.0D,
                "the permanent guardian model must be doubled exactly once");
        check(TentacleScalingPolicy.PERMANENT_RENDERED_HEIGHT >= 9.0D
                        && TentacleScalingPolicy.PERMANENT_RENDERED_HEIGHT <= 10.0D,
                "the doubled guardian rig must land in the 9-10 block band: "
                        + TentacleScalingPolicy.PERMANENT_RENDERED_HEIGHT);
        check(TentacleScalingPolicy.PERMANENT_HITBOX_HEIGHT
                        >= TentacleScalingPolicy.PERMANENT_RENDERED_HEIGHT - 0.3D,
                "the guardian carrier must reach the top of the doubled rig");
        check(TentacleScalingPolicy.PERMANENT_HITBOX_HEIGHT
                        <= TentacleScalingPolicy.PERMANENT_RENDERED_HEIGHT + 0.3D,
                "the guardian carrier must not become an invisible box above the rig");
        check(TentacleScalingPolicy.PERMANENT_CARRIER_SCALE > 0.75D
                        && TentacleScalingPolicy.PERMANENT_CARRIER_SCALE < 0.90D,
                "the 3.6x12 Giant carrier must be scaled for the doubled height");
        check(TentacleScalingPolicy.TEMPORARY_CAST_INTERVAL_TICKS <= 60L,
                "cast tentacles must refill during the active late-phase fight");
        testPermanentGuardiansOnlyExistInTheLastSeal();
        check(TentacleScalingPolicy.permanentFor(2, BossPhase.LAST_SEAL) == 6,
                "a duo must still meet the authored six-guardian ring in the last seal");
        check(TentacleScalingPolicy.permanentFor(3, BossPhase.LAST_SEAL) == 6,
                "three players must have the six-guardian ring");
        check(TentacleScalingPolicy.permanentFor(5, BossPhase.LAST_SEAL) == 6,
                "five players must have the six-guardian ring");
        check(TentacleScalingPolicy.permanentFor(8, BossPhase.LAST_SEAL) == 7,
                "the 6-10 player band must field seven permanent tentacles");
        check(TentacleScalingPolicy.permanentFor(10, BossPhase.LAST_SEAL) == 7,
                "ten players are the top of the seven-shield band");
        check(TentacleScalingPolicy.permanentFor(11, BossPhase.LAST_SEAL) == 8,
                "eleven players must have eight permanent tentacles");
        check(TentacleScalingPolicy.permanentFor(15, BossPhase.LAST_SEAL) == 8,
                "the 11-20 player band keeps eight permanent tentacles");
        check(TentacleScalingPolicy.permanentFor(6, BossPhase.LAST_SEAL) == 7,
                "six players already leave the duo band");
        check(TentacleScalingPolicy.permanentFor(16, BossPhase.LAST_SEAL) == 8,
                "sixteen players must have eight permanent tentacles");
        check(TentacleScalingPolicy.permanentFor(20, BossPhase.LAST_SEAL) == 8,
                "permanent tentacles must cap at eight");
        check(TentacleScalingPolicy.permanentFor(20, BossPhase.LAST_SEAL)
                        <= TentacleScalingPolicy.MAX_PERMANENT,
                "permanent cap must be hard");
        check(TentacleScalingPolicy.temporaryFor(2, BossPhase.RIFT) == 0,
                "temporary grabs must not start before the late phases");
        check(TentacleScalingPolicy.temporaryFor(2, BossPhase.LAST_SEAL) == 2,
                "late-phase duo must have two temporary grab slots");
        check(TentacleScalingPolicy.temporaryFor(5, BossPhase.LAST_SEAL) == 3,
                "five players must have three temporary grab slots");
        check(TentacleScalingPolicy.temporaryFor(20, BossPhase.LAST_SEAL) == 6,
                "temporary grab slots must cap at six");
        check(TentacleScalingPolicy.permanentFor(0, BossPhase.LAST_SEAL) == 0,
                "empty roster must not spawn tentacles");
        check(TentacleScalingPolicy.initialTemporaryAttemptTick(240L) == 240L,
                "cast tentacles must be eligible on the first late-phase boss tick");
        check(TentacleScalingPolicy.permanentSlotInRange(0, 2)
                        && TentacleScalingPolicy.permanentSlotInRange(1, 2),
                "active slots must survive a duo trim");
        check(!TentacleScalingPolicy.permanentSlotInRange(2, 2)
                        && !TentacleScalingPolicy.permanentSlotInRange(-1, 2),
                "out-of-range and negative slots must be trimmed");
        check(TentacleScalingPolicy.permanentSlotInRange(7, 99)
                        && !TentacleScalingPolicy.permanentSlotInRange(8, 99),
                "trim target must clamp to the permanent cap");
        System.out.println("TentacleScalingPolicyTest OK");
    }

    private static void testPermanentGuardiansOnlyExistInTheLastSeal() {
        for (BossPhase stage : BossPhase.values()) {
            if (stage == BossPhase.LAST_SEAL) {
                continue;
            }
            check(TentacleScalingPolicy.permanentFor(20, stage) == 0,
                    "permanent guardian tentacles must be absent before LAST_SEAL: " + stage);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
