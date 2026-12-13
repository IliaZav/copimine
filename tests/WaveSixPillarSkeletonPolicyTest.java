import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy.Ability;

/**
 * The elite marksman that holds the Wave 6 final pillar.
 *
 * <p>This is the only skeleton-on-a-pillar mechanic in the event, and it must
 * never become a static turret, an invisible archer or an unreachable orphan
 * left standing on a pillar that has collapsed underneath it. The two volleys
 * must also be genuinely different attacks rather than one animation played
 * twice with a different number of arrows.
 */
public final class WaveSixPillarSkeletonPolicyTest {
    private static int checks;

    private WaveSixPillarSkeletonPolicyTest() {
    }

    public static void main(String[] args) {
        check("edge behind cover", WaveSixPillarSkeletonPolicy.overhead(1,-1,-1,46)==Ability.SKY_HAIL);
        check("short rain during hail cooldown", WaveSixPillarSkeletonPolicy.overhead(100,50,-1,15)==Ability.BONE_RAIN);
        check("no spam", WaveSixPillarSkeletonPolicy.overhead(110,50,100,15)==Ability.NONE);
        check("range bound", WaveSixPillarSkeletonPolicy.overhead(110,-1,-1,49)==Ability.NONE);
        theTwoVolleysAreDistinct();
        noTargetNoShot();
        cooldownsGateEachVolleyIndependently();
        everyDirectionIsReal();
        theSkyHailIsRealDensityWithABudget();
        theRuptureBoltIsItsOwnHeavyAttack();
        degenerateAimNeverFiresIntoSelf();
        itMovesInsteadOfStandingStill();
        theDropHappensOnceForSurvivors();
        noOrphanMayBeLeftBehind();
        System.out.println("WaveSixPillarSkeletonPolicyTest: PASS (" + checks + " checks)");
    }

    private static void theTwoVolleysAreDistinct() {
        check("the triple shot fires three arrows",
                WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_ARROWS == 3);
        check("the heavy volley fires at least one arrow",
                WaveSixPillarSkeletonPolicy.BONE_RAIN_ARROWS >= 1);
        // The heavy volley is a real drop out of the air, so its distinctive
        // shape is the landing pattern and height, not a horizontal arc.
        check("the rain volley spawns above the target",
                WaveSixPillarSkeletonPolicy.BONE_RAIN_HEIGHT > 0.0D);
        check("the rain volley is pushed downward from the first tick",
                WaveSixPillarSkeletonPolicy.BONE_RAIN_SPEED > 0.0D);
        check("the volleys are on different cooldowns",
                WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_COOLDOWN_TICKS
                        != WaveSixPillarSkeletonPolicy.BONE_RAIN_COOLDOWN_TICKS);
        check("the marksman is a real killable actor with real health",
                WaveSixPillarSkeletonPolicy.HEALTH > 0.0D);
    }

    private static void noTargetNoShot() {
        check("an untargeted marksman never fires",
                WaveSixPillarSkeletonPolicy.nextAbility(500, 0, 0, false) == Ability.NONE);
        check("a negative tick never fires",
                WaveSixPillarSkeletonPolicy.nextAbility(-1, 0, 0, true) == Ability.NONE);
    }

    private static void cooldownsGateEachVolleyIndependently() {
        check("a fresh marksman in reach opens with the rupture bolt",
                WaveSixPillarSkeletonPolicy.nextAbility(0, -1, -1, -1, -1, true, 12.0D)
                        == Ability.RUPTURE_ARROW);
        check("a fresh marksman out of bolt range opens with the sky hail",
                WaveSixPillarSkeletonPolicy.nextAbility(0, -1, -1, -1, -1, true, 5.0D)
                        == Ability.SKY_HAIL);
        check("nothing fires beyond the agreed arena range",
                WaveSixPillarSkeletonPolicy.nextAbility(0, -1, -1, -1, -1, true, 30.0D)
                        == Ability.NONE);
        check("nothing fires while every mode is recharging",
                WaveSixPillarSkeletonPolicy.nextAbility(1,
                        0, 0, 0, 0, true, 12.0D) == Ability.NONE);
        check("the triple shot takes over once its own cooldown lapses",
                WaveSixPillarSkeletonPolicy.nextAbility(
                        WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_COOLDOWN_TICKS,
                        0, 0, 0, 0, true, 5.0D) == Ability.TRIPLE_SHOT);
        check("a future timestamp is treated as never used",
                WaveSixPillarSkeletonPolicy.nextAbility(10, 9_999, 9_999, 9_999, 9_999, true, 12.0D)
                        == Ability.RUPTURE_ARROW);
    }

    /** §6.7 sky hail: 18–30 arrows in three separated volleys inside 10x10. */
    private static void theSkyHailIsRealDensityWithABudget() {
        check("the hail is three separated volleys",
                WaveSixPillarSkeletonPolicy.SKY_HAIL_VOLLEYS == 3);
        check("the volleys are separated in time",
                WaveSixPillarSkeletonPolicy.SKY_HAIL_VOLLEY_GAP_TICKS > 0);
        check("the two charge stages are separate",
                WaveSixPillarSkeletonPolicy.SKY_HAIL_AIM_TICKS > 0
                        && WaveSixPillarSkeletonPolicy.SKY_HAIL_HOLD_TICKS > 0);
        for (int players = 1; players <= 12; players++) {
            int arrows = WaveSixPillarSkeletonPolicy.skyHailArrows(players);
            check("the hail stays inside the 18-30 budget",
                    arrows >= WaveSixPillarSkeletonPolicy.SKY_HAIL_MIN_ARROWS
                            && arrows <= WaveSixPillarSkeletonPolicy.SKY_HAIL_MAX_ARROWS);
            check("the budget divides into real volleys",
                    arrows % WaveSixPillarSkeletonPolicy.SKY_HAIL_VOLLEYS == 0);
            double[][] offsets = WaveSixPillarSkeletonPolicy.skyHailOffsets(arrows);
            check("every arrow gets a landing slot", offsets.length == arrows);
            for (double[] offset : offsets) {
                check("the landing stays inside the fixed 10x10 area",
                        Math.abs(offset[0]) <= WaveSixPillarSkeletonPolicy.SKY_HAIL_AREA_HALF + 1.0E-9D
                                && Math.abs(offset[1]) <= WaveSixPillarSkeletonPolicy.SKY_HAIL_AREA_HALF + 1.0E-9D);
            }
        }
        check("density can never multiply the damage of one body",
                WaveSixPillarSkeletonPolicy.SKY_HAIL_MAX_HITS_PER_PLAYER == 1);
        check("the falling arrows are launched from above",
                WaveSixPillarSkeletonPolicy.SKY_HAIL_HEIGHT > 3.0D);
        check("a real ceiling clips the launch height",
                WaveSixPillarSkeletonPolicy.SKY_HAIL_CEILING_MARGIN > 0.0D);
        check("the hail lands and resolves on its own timer",
                WaveSixPillarSkeletonPolicy.PROJECTILE_LIFETIME_TICKS > 0);
    }

    /** §6.7 rupture bolt: one heavy charge, one counted AoE hit. */
    private static void theRuptureBoltIsItsOwnHeavyAttack() {
        check("the bolt has a real blast radius",
                WaveSixPillarSkeletonPolicy.RUPTURE_RADIUS >= 4.0D);
        check("the bolt has its own charge, not the triple shot's",
                WaveSixPillarSkeletonPolicy.RUPTURE_CHARGE_TICKS
                        > WaveSixPillarSkeletonPolicy.warningTicks(Ability.TRIPLE_SHOT));
        check("the heavy bolt hits harder than one fan arrow",
                WaveSixPillarSkeletonPolicy.RUPTURE_DAMAGE
                        > WaveSixPillarSkeletonPolicy.ARROW_DAMAGE);
        check("a bolt in flight is bounded by a lifetime",
                WaveSixPillarSkeletonPolicy.RUPTURE_FLIGHT_TICKS > 0);
        check("the sky hail warning is two stages long",
                WaveSixPillarSkeletonPolicy.warningTicks(Ability.SKY_HAIL)
                        == WaveSixPillarSkeletonPolicy.SKY_HAIL_AIM_TICKS
                        + WaveSixPillarSkeletonPolicy.SKY_HAIL_HOLD_TICKS);
    }

    private static void everyDirectionIsReal() {
        double[][] triple = WaveSixPillarSkeletonPolicy.tripleShotDirections(0.0D, 1.0D);
        check("the triple shot has one direction per arrow",
                triple.length == WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_ARROWS);
        for (double[] dir : triple) {
            check("a triple shot direction is a unit vector", isUnit(dir));
        }
        check("the middle arrow aims exactly at the target",
                Math.abs(triple[1][0]) < 1.0E-9D && Math.abs(triple[1][1] - 1.0D) < 1.0E-9D);
        check("the flanking arrows fan to opposite sides",
                triple[0][0] * triple[2][0] < 0.0D);
        check("the fan is symmetric about the aim",
                Math.abs(triple[0][0] + triple[2][0]) < 1.0E-9D);

        double[][] bone = WaveSixPillarSkeletonPolicy.boneRainOffsets();
        check("the heavy volley has one landing offset per arrow",
                bone.length == WaveSixPillarSkeletonPolicy.BONE_RAIN_ARROWS);
        check("the first rain arrow lands on the target",
                Math.abs(bone[0][0]) < 1.0E-9D && Math.abs(bone[0][1]) < 1.0E-9D);
        boolean offCentre = false;
        for (double[] offset : bone) {
            double radius = Math.hypot(offset[0], offset[1]);
            check("every rain arrow lands inside the spread",
                    radius <= WaveSixPillarSkeletonPolicy.BONE_RAIN_SPREAD + 1.0E-9D);
            if (radius > 1.0E-9D) offCentre = true;
        }
        check("the rain volley brackets the target instead of stacking on it", offCentre);
    }

    private static void degenerateAimNeverFiresIntoSelf() {
        check("a zero-length aim produces no arrows",
                WaveSixPillarSkeletonPolicy.spread(0.0D, 0.0D, 3, 7.0D).length == 0);
        check("a non-finite aim produces no arrows",
                WaveSixPillarSkeletonPolicy.spread(Double.NaN, 0.0D, 3, 7.0D).length == 0);
        check("an infinite aim produces no arrows",
                WaveSixPillarSkeletonPolicy.spread(Double.POSITIVE_INFINITY, 0.0D, 3, 7.0D).length == 0);
        check("asking for zero arrows yields zero",
                WaveSixPillarSkeletonPolicy.spread(0.0D, 1.0D, 0, 7.0D).length == 0);
    }

    private static void itMovesInsteadOfStandingStill() {
        check("a new marksman picks a spot",
                WaveSixPillarSkeletonPolicy.shouldReposition(0, -1));
        check("it holds briefly before moving",
                !WaveSixPillarSkeletonPolicy.shouldReposition(
                        WaveSixPillarSkeletonPolicy.REPOSITION_TICKS - 1, 0));
        check("then it moves",
                WaveSixPillarSkeletonPolicy.shouldReposition(
                        WaveSixPillarSkeletonPolicy.REPOSITION_TICKS, 0));
        check("a negative tick never repositions",
                !WaveSixPillarSkeletonPolicy.shouldReposition(-5, 0));
        for (int step = 0; step < 64; step++) {
            double[] offset = WaveSixPillarSkeletonPolicy.patrolOffset(step);
            double radius = Math.hypot(offset[0], offset[1]);
            check("the patrol stays on the platform",
                    radius <= WaveSixPillarSkeletonPolicy.PATROL_RADIUS + 1.0E-9D);
            check("the patrol actually displaces the marksman", radius > 0.0D);
        }
        double[] first = WaveSixPillarSkeletonPolicy.patrolOffset(1);
        double[] second = WaveSixPillarSkeletonPolicy.patrolOffset(2);
        check("consecutive patrol spots differ",
                Math.hypot(first[0] - second[0], first[1] - second[1]) > 0.05D);
    }

    private static void theDropHappensOnceForSurvivors() {
        check("no drop before the pillar collapses",
                !WaveSixPillarSkeletonPolicy.shouldFall(6, true, false));
        check("a survivor drops when the final pillar is destroyed",
                WaveSixPillarSkeletonPolicy.shouldFall(7, true, false));
        check("a dead marksman never drops",
                !WaveSixPillarSkeletonPolicy.shouldFall(7, false, false));
        check("the drop happens exactly once",
                !WaveSixPillarSkeletonPolicy.shouldFall(7, true, true));
        check("nothing drops on an ordinary impact",
                !WaveSixPillarSkeletonPolicy.shouldFall(3, true, false));
        // The fall is real physics: the landing predicate must observe ground
        // contact near the floor rather than accept a teleport.
        check("ground contact on the floor is a landing",
                WaveSixPillarSkeletonPolicy.hasLanded(68.0D, 68, true));
        check("mid-air is never a landing",
                !WaveSixPillarSkeletonPolicy.hasLanded(68.0D, 68, false));
        check("still on the platform is never a landing",
                !WaveSixPillarSkeletonPolicy.hasLanded(76.6D, 68, true));
        check("a non-finite height never lands",
                !WaveSixPillarSkeletonPolicy.hasLanded(Double.NaN, 68, true));
        check("a stalled fall is still bounded",
                WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS > 0);
    }

    private static void noOrphanMayBeLeftBehind() {
        check("a marksman still on a destroyed pillar blocks completion",
                !WaveSixPillarSkeletonPolicy.encounterMayComplete(true, true));
        check("a marksman fighting on the floor does not block completion",
                WaveSixPillarSkeletonPolicy.encounterMayComplete(true, false));
        check("no marksman does not block completion",
                WaveSixPillarSkeletonPolicy.encounterMayComplete(false, false));
    }

    private static boolean isUnit(double[] direction) {
        return Math.abs(Math.hypot(direction[0], direction[1]) - 1.0D) < 1.0E-9D;
    }

    private static void check(String name, boolean condition) {
        if (!condition) throw new AssertionError("FAILED: " + name);
        checks++;
    }
}
