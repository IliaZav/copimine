package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Proves the Warden answers a pile, an encirclement and a small party inside the blast. */
public final class WardenSlamTriggerPolicyTest {
    private static int failures;

    public static void main(String[] args) {
        aPileOfThreeIsSlammed();
        aLonePlayerInsideTheBlastIsEchoed();
        aNearDuoIsEchoedWithoutAPile();
        aSpreadDuoBeyondTheBlastIsNotEchoed();
        aSpreadDuoWithoutAPileInsideTheBlastIsEchoed();
        anEncirclementIsSlammed();
        aPartySwingingFromOneSideIsNotAnEncirclement();
        aCoolingWardenIgnoresAPile();
        anEmptyArenaIsNeverSlammed();
        theLargestPileIsMeasured();
        System.out.println(failures == 0 ? "WardenSlamTriggerPolicyTest: PASS"
                : "WardenSlamTriggerPolicyTest: FAIL " + failures);
        if (failures > 0) System.exit(1);
    }

    private static void aPileOfThreeIsSlammed() {
        var decision = WardenSlamTriggerPolicy.evaluate(List.of(
                at(1.0, 0.0), at(0.5, 1.0), at(-1.0, 0.4)), true);
        check("pile of three slams", decision.slam());
        check("pile reason", decision.reason() == WardenSlamTriggerPolicy.Reason.CLUSTER);
        check("pile size three", decision.pileSize() == 3);
    }

    private static void aLonePlayerInsideTheBlastIsEchoed() {
        // 2026-11-29 owner directive: the radial no longer requires three
        // players. A solo target orbiting at swing range must still be caught.
        var decision = WardenSlamTriggerPolicy.evaluate(List.of(at(4.0, 0.0)), true);
        check("a solo target inside the blast is slammed", decision.slam());
        check("solo reason", decision.reason() == WardenSlamTriggerPolicy.Reason.SOLO);
    }

    private static void aNearDuoIsEchoedWithoutAPile() {
        var decision = WardenSlamTriggerPolicy.evaluate(
                List.of(at(0.5, 0.0), at(1.0, 0.5)), true);
        check("a nearby duo is echoed", decision.slam());
        check("a duo is still not a three-player pile",
                decision.reason() == WardenSlamTriggerPolicy.Reason.SOLO);
    }

    private static void aSpreadDuoBeyondTheBlastIsNotEchoed() {
        // No pile, no ring, nobody inside the R10 sphere: the telegraph would
        // be pure noise, so the authored swing keeps the slot. The 06.12 echo
        // sphere is ten blocks; this pair is genuinely out of it.
        var decision = WardenSlamTriggerPolicy.evaluate(
                List.of(at(12.0, 0.0), at(-12.0, 0.0)), true);
        check("nobody inside the blast means no wasted echo", !decision.slam());
    }

    private static void aSpreadDuoWithoutAPileInsideTheBlastIsEchoed() {
        // The same two players, but inside the sphere. They form neither a pile
        // (eighteen blocks apart) nor a ring, so only the solo reach rule can
        // justify the cast -- and it must, because the blast would catch both.
        var decision = WardenSlamTriggerPolicy.evaluate(
                List.of(at(9.0, 0.0), at(-9.0, 0.0)), true);
        check("a duo inside the R10 sphere is echoed", decision.slam());
        check("inside-the-sphere reason", decision.reason() == WardenSlamTriggerPolicy.Reason.SOLO);
        check("inside-the-sphere pile", decision.pileSize() < WardenSlamTriggerPolicy.CLUSTER_MIN_PLAYERS);
    }

    private static void anEncirclementIsSlammed() {
        // Three players three blocks out, eleven blocks apart: no pile, but they
        // cover most of the compass around the Warden.
        var decision = WardenSlamTriggerPolicy.evaluate(List.of(
                at(3.0, 0.0), at(-1.5, 2.6), at(-1.5, -2.6)), true);
        check("encirclement slams", decision.slam());
        check("encirclement reason", decision.reason() == WardenSlamTriggerPolicy.Reason.ENCIRCLED);
        check("encirclement coverage", decision.coverage() > 0.6D);
    }

    private static void aPartySwingingFromOneSideIsNotAnEncirclement() {
        // Everyone east of the Warden: whatever he faces, that is where they are.
        // NOTE: an earlier version of this test used (4,0),(4,3),(4,-3) and
        // expected no slam -- that expectation was WRONG. Those three sit in
        // three different quadrants (east, south-east, north-east), which really
        // is an encirclement and really should be slammed. Only a party that all
        // stays within one quadrant is being gamed.
        var decision = WardenSlamTriggerPolicy.evaluate(List.of(
                at(4.0, 3.2), at(1.2, 4.6), at(5.6, 1.6)), true);
        check("one-quadrant party is not an encirclement", !decision.slam());
    }

    private static void aCoolingWardenIgnoresAPile() {
        var decision = WardenSlamTriggerPolicy.evaluate(List.of(
                at(1.0, 0.0), at(0.5, 1.0), at(-1.0, 0.4)), false);
        check("cooldown blocks the slam", !decision.slam());
        check("cooldown reason is none", decision.reason() == WardenSlamTriggerPolicy.Reason.NONE);
    }

    private static void anEmptyArenaIsNeverSlammed() {
        check("nobody around", !WardenSlamTriggerPolicy.evaluate(List.of(), true).slam());
    }

    private static void theLargestPileIsMeasured() {
        List<WardenSlamTriggerPolicy.Around> around = new ArrayList<>();
        around.add(at(0.0, 0.0));
        around.add(at(0.5, 0.0));
        around.add(at(9.0, 9.0));
        check("largest pile", WardenSlamTriggerPolicy.largestPile(around) == 2);
    }

    private static WardenSlamTriggerPolicy.Around at(double dx, double dz) {
        return new WardenSlamTriggerPolicy.Around(UUID.randomUUID(), dx, dz);
    }

    private static void check(String label, boolean condition) {
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + label);
        }
    }
}
