import me.copimine.endevent.domain.WardenV5CombatPolicy;
import me.copimine.endevent.domain.WardenV5CombatPolicy.Action;
import me.copimine.endevent.domain.WardenV5CombatPolicy.Step;

import java.util.ArrayList;
import java.util.List;

/**
 * Warden contract (V7 06.12 working profile): a 12 x 10 frontal sweep with a
 * 30-tick warning, a wall-piercing R10 sphere with a 50-us-tick warning,
 * quiet-before-lock footstep counterplay and fair scheduling between them.
 *
 * <p>The earlier 10 x 8 / R8 numbers were the measured shipped baseline, not
 * the target; this test guards the widened profile and the escape audit that
 * proves the longer warnings still allow ordinary movement.</p>
 */
public final class WardenV5CombatPolicyTest {
    public static void main(String[] args) {
        legacyIdsMapOntoFinalActions();
        sweepIsExactlyTwelveByTen();
        sweepEffectsAreBounded();
        echoIsASelfCentredWallPiercingSphere();
        warningsOutlastOrdinaryEscapes();
        sculkResonanceIsACounterableTrace();
        schedulingNeverFeedsAStunIntoTheBurst();
        System.out.println("WardenV5CombatPolicyTest OK");
    }

    private static void legacyIdsMapOntoFinalActions() {
        check(WardenV5CombatPolicy.action("WARDEN_WIDE_STRIKE") == Action.FRONTAL_SWEEP,
                "the wide strike becomes the committed 12x10 sweep");
        check(WardenV5CombatPolicy.action("WARDEN_SLAM") == Action.ECHO_SPACE_EXPLOSION,
                "the old radial slam is reconciled with the final self burst");
        check(WardenV5CombatPolicy.action("WAVE7_WARDEN_SCULK_RESONANCE") == Action.SCULK_RESONANCE,
                "the prefixed Sculk id maps onto the trace");
        check(WardenV5CombatPolicy.action("WARDEN_NARROW_STRIKE") == Action.NATIVE,
                "native strikes stay native");
        check(WardenV5CombatPolicy.action("WARDEN_SONIC_LUNGE") == Action.NATIVE,
                "the existing lunge is not duplicated as a custom major");
    }

    /*
     * The V7 06.12 working profile widened the sweep from the shipped 10 x 8 to
     * 12 x 10 and moved the warning to exactly 30 ticks. Damage and control
     * values deliberately stay untouched.
     */
    private static void sweepIsExactlyTwelveByTen() {
        check(WardenV5CombatPolicy.SWEEP_WIDTH_BLOCKS == 12.0D,
                "the sweep is exactly twelve blocks across");
        check(WardenV5CombatPolicy.SWEEP_FORWARD_BLOCKS == 10.0D,
                "the sweep reaches exactly ten blocks forward");
        check(WardenV5CombatPolicy.sweepHits(0.5D, 0.0D, 0.0D),
                "a player at the Warden's feet in front is hit");
        check(WardenV5CombatPolicy.sweepHits(10.0D, 6.0D, 1.4D),
                "the true forward and lateral edges still hit");
        check(!WardenV5CombatPolicy.sweepHits(10.05D, 0.0D, 0.0D),
                "one step beyond ten blocks forward is a miss");
        check(!WardenV5CombatPolicy.sweepHits(2.0D, 6.05D, 0.0D),
                "one step outside the twelve-block width is a miss");
        check(!WardenV5CombatPolicy.sweepHits(-0.5D, 0.0D, 0.0D),
                "a player behind the Warden is a miss");
        check(!WardenV5CombatPolicy.sweepHits(2.0D, 0.0D, 2.6D),
                "a player on an unreachable ledge is a miss");
        check(WardenV5CombatPolicy.SWEEP_PREP_TICKS == 30,
                "the V7 06.12 sweep warning is exactly 30 ticks (1.5 s)");
        check(WardenV5CombatPolicy.sweepVolume().startsWith("12x10"),
                "the diagnostic volume states the new footprint");
    }

    /**
     * Warn geometry has to be beatable with ordinary movement, not only by a
     * sprinting player who reacted on the first tick. Each spot is measured
     * from near, middle and far edge; latency is folded in as a fixed
     * allowance so a 100 ms player is not punished by geometry.
     */
    private static void warningsOutlastOrdinaryEscapes() {
        double[][] spots = {
                {0.5D, 0.0D}, {5.0D, 0.0D}, {9.6D, 0.0D},
                {5.0D, 5.6D}, {0.5D, 5.6D}, {9.6D, 5.6D}};
        for (double[] spot : spots) {
            check(WardenV5CombatPolicy.sweepWarningAllowsEscape(spot[0], spot[1]),
                    "a walker escapes the sweep from " + spot[0] + "," + spot[1]);
            check(WardenV5CombatPolicy.sweepSprintEscapeTicks(spot[0], spot[1])
                            < WardenV5CombatPolicy.SWEEP_PREP_TICKS,
                    "a sprinting player always beats the sweep warning");
        }
        check(WardenV5CombatPolicy.sweepEscapeDistance(4.0D, 2.0D)
                        < WardenV5CombatPolicy.sweepEscapeDistance(5.0D, 0.0D),
                "a narrower exit path measures less than the rectangle's deep centre");
        check(WardenV5CombatPolicy.sweepEscapeDistance(0.0D, 0.0D)
                        < WardenV5CombatPolicy.sweepEscapeDistance(5.0D, 0.0D),
                "the near edge is closer to freedom than the middle");
        check(WardenV5CombatPolicy.sweepEscapeTicks(20.0D, 0.0D) == 0,
                "a player already outside needs no distance");
        check(WardenV5CombatPolicy.echoWarningAllowsEscape(5.0D, 0.0D, 0.0D),
                "half-radius walkers clear the echo sphere");
        check(WardenV5CombatPolicy.echoWarningAllowsEscape(9.5D, 0.0D, 0.0D),
                "edge walkers clear the echo sphere");
        check(!WardenV5CombatPolicy.echoWarningAllowsEscape(0.0D, 0.0D, 0.0D),
                "standing in the caster's own cell cannot be walked out of; "
                        + "that is why the burst is never chained onto a stun");
        check(WardenV5CombatPolicy.stunSlowedWalkPerTick() < WardenV5CombatPolicy.WALK_PER_TICK,
                "a stunned player moves slower, which the recovery buffer models");
    }

    private static void sweepEffectsAreBounded() {
        check(WardenV5CombatPolicy.SWEEP_STUN_TICKS == 20,
                "an accepted hit yields exactly twenty ticks of stun");
        check(WardenV5CombatPolicy.SWEEP_SLOW_TICKS == 60,
                "an accepted hit yields exactly sixty ticks of Slowness");
        check(WardenV5CombatPolicy.SWEEP_STUN_SLOW_AMPLIFIER
                        > WardenV5CombatPolicy.SWEEP_SLOW_AMPLIFIER,
                "the stun lock is stronger than the later slow");
        check(WardenV5CombatPolicy.SWEEP_HIT_WINDOW_TICKS <= 4,
                "the one-hit window is short enough to deduplicate a tick");
        check(WardenV5CombatPolicy.SWEEP_COOLDOWN_TICKS > WardenV5CombatPolicy.SWEEP_PREP_TICKS,
                "the sweep owns a real cooldown");
        check(WardenV5CombatPolicy.sweepVolume().startsWith("12x10"),
                "the diagnostic volume states the exact footprint");
    }

    private static void echoIsASelfCentredWallPiercingSphere() {
        check(WardenV5CombatPolicy.ECHO_RADIUS_BLOCKS == 10.0D,
                "the V7 06.12 detonation radius is R10");
        check(WardenV5CombatPolicy.echoHits(0.0D, 0.0D, 0.0D),
                "the caster's own cell is inside");
        check(WardenV5CombatPolicy.echoHits(9.9D, 0.0D, 0.0D),
                "a target within ten blocks is inside");
        check(!WardenV5CombatPolicy.echoHits(10.1D, 0.0D, 0.0D),
                "a target beyond ten blocks is outside");
        // 5.6*sqrt(3) ~ 9.70 blocks, so this is a genuine three-dimensional test.
        check(WardenV5CombatPolicy.echoHits(5.6D, 5.6D, 5.6D),
                "the volume is a real sphere, not a flat cylinder");
        check(!WardenV5CombatPolicy.echoHits(0.0D, 0.0D, 10.5D),
                "the sphere is bounded vertically too");
        // Wall piercing is a property of the resolution, not of the geometry:
        // there is deliberately no cover check anywhere in this policy.
        check(WardenV5CombatPolicy.ECHO_WARNING_TICKS >= 50
                        && WardenV5CombatPolicy.ECHO_WARNING_TICKS <= 56,
                "the V7 06.12 warning is the spec's 50 ticks (2.5 s) or slightly longer");
        check(WardenV5CombatPolicy.ECHO_COOLDOWN_TICKS >= 440
                        && WardenV5CombatPolicy.ECHO_COOLDOWN_TICKS <= 700,
                "the initial cooldown is 22..35 s");
        check(WardenV5CombatPolicy.ECHO_KNOCKBACK > 0.0D,
                "a landed detonation still carries real knockback");
    }

    private static void sculkResonanceIsACounterableTrace() {
        List<Step> moving = new ArrayList<>();
        for (int index = 0; index < 10; index++) {
            moving.add(new Step(index * 0.6D, 64.0D, 0.0D, 10 - index, false, true));
        }
        check(WardenV5CombatPolicy.maySelect(moving),
                "a moving player is a legal trace target");
        List<Step> sneaking = new ArrayList<>(moving);
        sneaking.add(new Step(6.0D, 64.0D, 0.0D, 4, true, true));
        check(!WardenV5CombatPolicy.maySelect(sneaking),
                "sneaking before the lock suppresses selection entirely");
        check(!WardenV5CombatPolicy.maySelect(List.of()),
                "no history means no trace");
        List<Step> stale = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            stale.add(new Step(index, 64.0D, 0.0D,
                    WardenV5CombatPolicy.TRACE_HISTORY_TICKS + 5, false, true));
        }
        check(!WardenV5CombatPolicy.maySelect(stale),
                "an expired history buffer cannot target a player");
        List<double[]> trace = WardenV5CombatPolicy.tracePolyline(moving, 5);
        check(trace.size() >= 2 && trace.size() <= 6,
                "the trace is a short 3..5 block polyline, not a full path history");
        check(WardenV5CombatPolicy.TRACE_WARNING_TICKS >= 22
                        && WardenV5CombatPolicy.TRACE_WARNING_TICKS <= 28,
                "the locked warning is 1.1..1.4 s");
        check(WardenV5CombatPolicy.traceHits(3.0D, 0.0D, 0.0D, 0.0D, 5.0D, 0.0D, 0.9D),
                "a player still on the announced corridor is hit");
        check(!WardenV5CombatPolicy.traceHits(3.0D, 1.6D, 0.0D, 0.0D, 5.0D, 0.0D, 0.9D),
                "a perpendicular sidestep after the lock genuinely dodges");
        check(WardenV5CombatPolicy.TRACE_MAX_TRACKS == 2,
                "a larger party gets at most two separated tracks");
    }

    private static void schedulingNeverFeedsAStunIntoTheBurst() {
        check(!WardenV5CombatPolicy.mayFollowSweepWithEcho(0),
                "a burst may not start on the sweep's impact tick");
        check(!WardenV5CombatPolicy.mayFollowSweepWithEcho(
                        WardenV5CombatPolicy.SWEEP_TO_ECHO_GAP_TICKS - 1),
                "the stun plus a fair reaction second is mandatory");
        check(WardenV5CombatPolicy.mayFollowSweepWithEcho(
                        WardenV5CombatPolicy.SWEEP_TO_ECHO_GAP_TICKS),
                "after the fair gap the burst is legal");
        check(!WardenV5CombatPolicy.mayStartCustomCast(true, false),
                "one custom major at a time");
        check(WardenV5CombatPolicy.mayStartCustomCast(false, false),
                "native combat is allowed between custom casts");
        check(WardenV5CombatPolicy.warningTicks(Action.FRONTAL_SWEEP)
                        == WardenV5CombatPolicy.SWEEP_PREP_TICKS,
                "the sweep tell is its preparation");
        check(WardenV5CombatPolicy.clip(Action.FRONTAL_SWEEP).equals("WARDEN_SWEEP"),
                "the authored clip label is stable for the pose packet");
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
