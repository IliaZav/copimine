import me.copimine.endevent.domain.RiftRamPolicy;
import me.copimine.endevent.domain.RiftRamPolicy.PlateDirection;
import me.copimine.endevent.domain.RiftRamPolicy.PlateFlight;
import me.copimine.endevent.domain.RiftRamPolicy.PlateJolt;
import me.copimine.endevent.domain.RiftRamPolicy.PlateVelocity;

/**
 * Wave 6 shed armour: a plate that leaves the Ram is a real body, not a texture
 * swap.
 *
 * <p>The runtime no longer deletes the display of a broken plate and spawns an
 * unrelated block in the middle of the Ram. The plate keeps its own display,
 * inherits the charge's momentum, arcs under gravity, lands on the arena floor
 * and skids to rest. The seven launch directions follow the seven authored
 * joints, and the plates still bolted on take the chain shock. All of this is
 * pure arithmetic, so a regression fails here without a server.</p>
 */
public final class RiftRamArmorShedPolicyTest {
    private static int checks;

    private RiftRamArmorShedPolicyTest() {
    }

    public static void main(String[] args) {
        sectionsFollowTheSevenJoints();
        launchVelocityIsBoundedAndCarriesTheCharge();
        flightArcsAndNeverSinksThroughTheFloor();
        skiddingComesToRest();
        spinTumblesButStaysBounded();
        aTumblingPlateRestsOnItsCornerNotItsCentre();
        theSurvivingChainAnswersTheBreak();
        System.out.println("RiftRamArmorShedPolicyTest: PASS (" + checks + " checks)");
    }

    private static void sectionsFollowTheSevenJoints() {
        check("one section per forged plate", RiftRamPolicy.ARMOUR_PLATES == 7);
        double sumX = 0D;
        boolean[] seen = new boolean[8];
        for (int section = 1; section <= 7; section++) {
            PlateDirection outward = RiftRamPolicy.plateOutward(section);
            check("section " + section + " is finite",
                    Double.isFinite(outward.x()) && Double.isFinite(outward.z()));
            check("section " + section + " pushes outward",
                    section == 3
                            ? outward.z() > 0D && outward.x() == 0D
                            : Math.hypot(outward.x(), outward.z()) > .5D);
            sumX += outward.x();
            int bucket = (int) Math.signum(outward.x()) + 1;
            check("section " + section + " has a side", bucket >= 0 && bucket <= 2);
            seen[bucket] = true;
        }
        // Two pauldrons, two bracers and two greaves mirror each other; the
        // dorsal keel sits on the centre line.
        check("the plate pairs are symmetric", Math.abs(sumX) < 1.0E-6D);
        check("the keel is not on a side", Math.abs(RiftRamPolicy.plateOutward(3).x()) < 1.0E-9D);
        check("the keel leaves upward/backward", RiftRamPolicy.plateOutward(3).z() > 0D);
        check("right-side plates exist", seen[0]);
        check("left-side plates exist", seen[2]);
        // The fallback must stay usable for an unknown section.
        PlateDirection fallback = RiftRamPolicy.plateOutward(99);
        check("the fallback is finite",
                Double.isFinite(fallback.x()) && Double.isFinite(fallback.z()));
    }

    private static void launchVelocityIsBoundedAndCarriesTheCharge() {
        PlateVelocity idle = RiftRamPolicy.shedPlateVelocity(-1D, 0D, 0D, 1D, 0D);
        check("a plate always pops upward", idle.y() > 0D);
        check("the pop equals the authored lift",
                Math.abs(idle.y() - RiftRamPolicy.PLATE_LIFT) < 1.0E-9D);
        check("a stationary Ram sprays the plate outward",
                Math.abs(idle.x()) > .19D && Math.abs(idle.z()) < .01D);

        PlateVelocity slow = RiftRamPolicy.shedPlateVelocity(-1D, 0D, 1D, 0D, .1D);
        PlateVelocity fast = RiftRamPolicy.shedPlateVelocity(-1D, 0D, 1D, 0D, 2D);
        check("a faster charge throws the plate harder forward", fast.x() > slow.x());
        check("forward carry stays small",
                fast.x() - slow.x() <= RiftRamPolicy.PLATE_FORWARD_CARRY * 2D + 1.0E-9D);
        PlateVelocity max = RiftRamPolicy.shedPlateVelocity(-1D, 0D, 1D, 0D, 3D);
        PlateVelocity absurd = RiftRamPolicy.shedPlateVelocity(-1D, 0D, 1D, 0D, 500D);
        check("the carry is clamped", Math.abs(absurd.x() - max.x()) < 1.0E-9D);

        PlateVelocity broken = RiftRamPolicy.shedPlateVelocity(Double.NaN, 0D,
                Double.NaN, Double.NaN, Double.NaN);
        check("bad launch input stays finite",
                Double.isFinite(broken.x()) && Double.isFinite(broken.y())
                        && Double.isFinite(broken.z()));
        check("bad launch input still throws the plate away from the body",
                Math.abs(broken.x()) > 0D);
    }

    private static void flightArcsAndNeverSinksThroughTheFloor() {
        double floor = 64D;
        double start = 66D;
        double up = RiftRamPolicy.PLATE_LIFT;
        check("a plate starts where it was torn off",
                Math.abs(RiftRamPolicy.plateHeight(up, 0)) < 1.0E-9D);

        int landing = RiftRamPolicy.plateLandingAge(up, start, floor);
        check("a plate lands inside the debris lifetime",
                landing > 0 && landing < RiftRamPolicy.PLATE_DEBRIS_LIFETIME_TICKS);
        check("it is still airborne the tick before landing",
                start + RiftRamPolicy.plateHeight(up, landing - 1) > floor + RiftRamPolicy.PLATE_GROUND_REST);
        check("it rests on the arena floor",
                start + RiftRamPolicy.plateHeight(up, landing)
                        <= floor + RiftRamPolicy.PLATE_GROUND_REST + 1.0E-9D);

        for (int age = 0; age <= RiftRamPolicy.PLATE_DEBRIS_LIFETIME_TICKS; age++) {
            PlateFlight flight = RiftRamPolicy.plateFlight(.21D, up, 0D, age, start, floor);
            check("age " + age + " never sinks",
                    start + flight.y() >= floor + RiftRamPolicy.PLATE_GROUND_REST - 1.0E-9D);
            check("age " + age + " landed flag matches the height",
                    flight.landed() == (start + flight.y()
                            <= floor + RiftRamPolicy.PLATE_GROUND_REST + 1.0E-9D));
            check("age " + age + " moves away from the joint", flight.x() >= -1.0E-9D);
        }
        PlateFlight empty = RiftRamPolicy.plateFlight(Double.NaN, up, 0D, 4, start, floor);
        check("bad physics input degrades to a resting plate", empty.landed()
                && empty.x() == 0D && empty.y() == 0D && empty.z() == 0D);
    }

    private static void skiddingComesToRest() {
        double floor = 64D;
        double start = 66D;
        double up = RiftRamPolicy.PLATE_LIFT;
        int landing = RiftRamPolicy.plateLandingAge(up, start, floor);
        double atLanding = RiftRamPolicy.plateTravelTicks(landing, up, start, floor);
        double late = RiftRamPolicy.plateTravelTicks(landing + 40, up, start, floor);
        double settled = landing + 1D / (1D - RiftRamPolicy.PLATE_SKID_RETENTION);
        check("airborne travel is one tick per tick",
                Math.abs(RiftRamPolicy.plateTravelTicks(5, up, start, floor) - 5D) < 1.0E-9D);
        check("the skid adds travel after landing", late > atLanding);
        check("the skid stops instead of sliding forever",
                late < settled && settled - late < .01D);
        check("a plate never travels backwards",
                RiftRamPolicy.plateTravelTicks(landing + 1, up, start, floor) >= atLanding);
    }

    private static void spinTumblesButStaysBounded() {
        for (int age = 0; age <= RiftRamPolicy.PLATE_DEBRIS_LIFETIME_TICKS; age++) {
            double spin = RiftRamPolicy.plateSpin(age, 1);
            check("age " + age + " spin is finite", Double.isFinite(spin));
            check("age " + age + " tumble stays readable",
                    Math.abs(spin) <= age * .17D + .1D);
        }
        check("odd and even sections tumble in opposite directions",
                RiftRamPolicy.plateSpin(20, 2) < 0D && RiftRamPolicy.plateSpin(20, 3) > 0D);
    }

    private static void theSurvivingChainAnswersTheBreak() {
        PlateJolt quiet = RiftRamPolicy.plateJolt(2, 13, 4);
        check("the shock is over after the window",
                quiet.x() == 0D && quiet.y() == 0D && quiet.z() == 0D && quiet.roll() == 0D);

        double fresh = magnitude(RiftRamPolicy.plateJolt(2, 0, 4));
        double late = magnitude(RiftRamPolicy.plateJolt(2, 11, 4));
        check("the chain shock decays", late < fresh);

        for (int section = 1; section <= 7; section++) {
            for (int age = 0; age <= 12; age++) {
                PlateJolt jolt = RiftRamPolicy.plateJolt(section, age, 3);
                check("section " + section + " tick " + age + " jolt is finite",
                        Double.isFinite(jolt.x()) && Double.isFinite(jolt.y())
                                && Double.isFinite(jolt.z()) && Double.isFinite(jolt.roll()));
                check("section " + section + " tick " + age + " stays a jolt",
                        Math.abs(jolt.z()) <= .12D && Math.abs(jolt.roll()) <= .12D);
            }
        }
        check("neighbouring plates answer with different phases",
                Math.abs(RiftRamPolicy.plateJolt(1, 3, 4).z()
                        - RiftRamPolicy.plateJolt(2, 3, 4).z()) > 1.0E-3D);
        check("a looser chain rattles harder",
                Math.abs(RiftRamPolicy.plateJolt(1, 0, 0).z())
                        > Math.abs(RiftRamPolicy.plateJolt(1, 0, 7).z()));
    }

    private static void aTumblingPlateRestsOnItsCornerNotItsCentre() {
        // Upright: the lowest corner is exactly half the plate's height below
        // the centre, so the clearance is the half-height.
        check("an upright plate clears by half its height",
                Math.abs(RiftRamPolicy.plateRestClearance(.5D, .25D, .75D, 0D, 1D, 0D) - .25D) < 1.0E-9D);
        // Turned on its side: the half-width now points down and must be used.
        check("a 90-degree tumble clears by half its width",
                Math.abs(RiftRamPolicy.plateRestClearance(.5D, .25D, .75D, 1D, 0D, 0D) - .5D) < 1.0E-9D);
        // Every axis contributes; signs must not cancel.
        check("clearance sums every axis",
                Math.abs(RiftRamPolicy.plateRestClearance(.5D, .25D, .75D, .4D, -.6D, .2D)
                        - (.2D + .15D + .15D)) < 1.0E-9D);
        check("a flat plate never carries a negative clearance",
                RiftRamPolicy.plateRestClearance(.5D, .25D, .75D, 0D, 0D, 0D) == 0D);
        check("bad input degrades to no lift",
                RiftRamPolicy.plateRestClearance(Double.NaN, .25D, .75D, 1D, 0D, 0D) == 0D);
        // A real pauldron on its side must rest above the floor, not below it.
        double clearance = RiftRamPolicy.plateRestClearance(.275D, .875D, 1.175D, 1D, 0D, 0D);
        check("a pauldron on its side lands on the real corner",
                clearance >= .275D - 1.0E-9D && clearance <= 1.5D);
    }

    private static double magnitude(PlateJolt jolt) {
        return Math.abs(jolt.x()) + Math.abs(jolt.y()) + Math.abs(jolt.z()) + Math.abs(jolt.roll());
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }
}
