import me.copimine.endevent.domain.BossScalingPolicy;

/**
 * The approved boss health ladder (master spec 9.1, V7-62 and V7-70):
 * 2 players — 6000, 5 — 7500, 10 — 10000, 15 — 15000, 20 — 20000 (cap),
 * linearly interpolated between the anchors and clamped outside them. Damage
 * follows health but sub-linearly and never above 1.6x.
 *
 * <p>The previous "twenty-thousand floor, forty-thousand cap" reading is
 * superseded: it gave a small group the same pool as a full raid.</p>
 */
public final class BossScalingPolicyTest {
    private static int checks;

    private BossScalingPolicyTest() {
    }

    public static void main(String[] args) {
        theLadderIsSolelyTheApprovedAnchors();
        healthNeverLeavesTheApprovedRange();
        theLadderIsLinearBetweenAnchors();
        damageGrowsGently();
        clampingAndDescription();
        statsAreValidated();
        System.out.println("BossScalingPolicyTest: PASS (" + checks + " checks)");
    }

    private static void theLadderIsSolelyTheApprovedAnchors() {
        check("the floor is six thousand", BossScalingPolicy.HP_FLOOR == 6_000.0D);
        check("the cap is twenty thousand", BossScalingPolicy.HP_CAP == 20_000.0D);
        check("the cap is above the floor", BossScalingPolicy.HP_CAP > BossScalingPolicy.HP_FLOOR);
        check("the party starts at two", BossScalingPolicy.MIN_PLAYERS == 2);
        check("the party stops at twenty", BossScalingPolicy.MAX_PLAYERS == 20);
        check("two players meet the floor",
                BossScalingPolicy.maxHealthForPlayers(2) == 6_000.0D);
        check("five players meet seven thousand five hundred",
                BossScalingPolicy.maxHealthForPlayers(5) == 7_500.0D);
        check("ten players meet ten thousand",
                BossScalingPolicy.maxHealthForPlayers(10) == 10_000.0D);
        check("fifteen players meet fifteen thousand",
                BossScalingPolicy.maxHealthForPlayers(15) == 15_000.0D);
        check("twenty players meet the cap",
                BossScalingPolicy.maxHealthForPlayers(20) == BossScalingPolicy.HP_CAP);
    }

    private static void healthNeverLeavesTheApprovedRange() {
        for (int players = 1; players <= 30; players++) {
            double health = BossScalingPolicy.maxHealthForPlayers(players);
            check("at or above the floor at " + players, health >= BossScalingPolicy.HP_FLOOR);
            check("at or below the cap at " + players, health <= BossScalingPolicy.HP_CAP);
        }
        check("a solo diagnostic is clamped to the two-player floor",
                BossScalingPolicy.maxHealthForPlayers(1) == 6_000.0D);
        check("a crowd of fifty is still the cap",
                BossScalingPolicy.maxHealthForPlayers(50) == BossScalingPolicy.HP_CAP);
        double previous = 0.0D;
        for (int players = 1; players <= 30; players++) {
            double health = BossScalingPolicy.maxHealthForPlayers(players);
            check("health never falls at " + players, health >= previous);
            previous = health;
        }
    }

    private static void theLadderIsLinearBetweenAnchors() {
        // Between the 5- and 10-player anchors the step is 2 500 / 5 = 500 per head.
        check("interpolation between five and ten",
                BossScalingPolicy.maxHealthForPlayers(6) == 8_000.0D);
        check("interpolation between ten and fifteen",
                BossScalingPolicy.maxHealthForPlayers(12) == 12_000.0D);
        check("interpolation between fifteen and twenty",
                BossScalingPolicy.maxHealthForPlayers(18) == 18_000.0D);
        check("interpolation between two and five",
                BossScalingPolicy.maxHealthForPlayers(4) == 7_000.0D);
        check("a small party is not yet scaled", !BossScalingPolicy.scalesAboveFloor(9));
        check("ten players are the growth start", !BossScalingPolicy.scalesAboveFloor(10));
        check("eleven scales", BossScalingPolicy.scalesAboveFloor(11));
    }

    private static void damageGrowsGently() {
        double small = BossScalingPolicy.damageMultiplierForPlayers(2);
        double floor = BossScalingPolicy.damageMultiplierForPlayers(10);
        double top = BossScalingPolicy.damageMultiplierForPlayers(20);
        check("a small party takes normal damage", small == 1.0D);
        check("ten players take normal damage", floor == 1.0D);
        check("the biggest party is capped", top <= BossScalingPolicy.DAMAGE_CAP_MULTIPLIER);
        check("the biggest party actually grows", top > 1.0D);
        check("growth is gentle", BossScalingPolicy.DAMAGE_CAP_MULTIPLIER <= 2.0D);
        double previous = floor;
        for (int players = 11; players <= 20; players++) {
            double current = BossScalingPolicy.damageMultiplierForPlayers(players);
            check("damage never falls at " + players, current >= previous);
            previous = current;
        }
        double fifteen = BossScalingPolicy.damageMultiplierForPlayers(15);
        double twenty = BossScalingPolicy.damageMultiplierForPlayers(20);
        check("damage grows with the roster", fifteen < twenty);
        check("half the roster is not at the cap", fifteen < BossScalingPolicy.DAMAGE_CAP_MULTIPLIER);
    }

    private static void clampingAndDescription() {
        check("health clamps down", BossScalingPolicy.clampCurrent(9_000.0D, 5_000.0D) == 5_000.0D);
        check("health clamps up to zero", BossScalingPolicy.clampCurrent(-5.0D, 5_000.0D) == 0.0D);
        check("NaN health becomes zero", BossScalingPolicy.clampCurrent(Double.NaN, 5_000.0D) == 0.0D);
        // A corrupted pool must fall back to the authored ceiling, never to a
        // larger value: 100 health survives, an above-cap value is cut to the cap.
        check("a broken max falls back to the cap",
                BossScalingPolicy.clampCurrent(100.0D, -1.0D) == 100.0D);
        check("a broken max cannot authorise more than the cap",
                BossScalingPolicy.clampCurrent(BossScalingPolicy.HP_CAP + 4_000.0D, Double.NaN) == BossScalingPolicy.HP_CAP);
        String described = BossScalingPolicy.describe(15);
        check("description carries the party size", described.contains("players=15"));
        check("description carries the health", described.contains("15000"));
    }

    private static void statsAreValidated() {
        BossScalingPolicy.Stats stats = BossScalingPolicy.Stats.forPlayers(18);
        check("stats carry the party", stats.players() == 18);
        check("stats carry the health", stats.maxHealth() == BossScalingPolicy.maxHealthForPlayers(18));
        check("stats carry the damage",
                stats.damageMultiplier() == BossScalingPolicy.damageMultiplierForPlayers(18));
        boolean rejected = false;
        try {
            new BossScalingPolicy.Stats(10, 0.0D, 1.0D);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        check("a zero pool is rejected", rejected);
    }

    private static void check(String label, boolean condition) {
        checks++;
        if (!condition) {
            throw new AssertionError(label);
        }
    }
}
