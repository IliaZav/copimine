package me.copimine.fabric.event;

import java.util.Set;
import java.util.UUID;

/** Deterministic two-player deck: a close feint does not reset a far player's tell. */
public final class LastSealPressureTest {
    private static final UUID CLOSE = new UUID(0, 1);
    private static final UUID FAR = new UUID(0, 2);

    private static void equal(long expected, long actual, String message) {
        if (actual != expected) throw new AssertionError(message + ": expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        var focus = new SealBattleTempo.Focus();
        long longPressure = 0;
        for (long tick = 0; tick <= 56; tick += 4) {
            var feint = tick % 8 == 0 ? SealBattleTempo.Lane.CLOSE : SealBattleTempo.Lane.MID;
            focus.observe(CLOSE, feint, tick);
            longPressure = focus.observe(FAR, SealBattleTempo.Lane.FAR, tick);
        }
        equal(56, longPressure, "one runner's lane changes cannot erase another runner's pressure");
        equal(0, focus.observe(FAR, SealBattleTempo.Lane.MID, 60), "same runner changing lanes resets its own dwell");
        equal(4, focus.observe(FAR, SealBattleTempo.Lane.MID, 64), "remaining in lane increments dwell");
        equal(0, focus.observe(FAR, SealBattleTempo.Lane.MID, 140), "very stale sample is not a heavy windup");
        focus.observe(CLOSE, SealBattleTempo.Lane.MID, 140);
        focus.retain(Set.of(FAR));
        equal(0, focus.observe(CLOSE, SealBattleTempo.Lane.MID, 144), "a player losing sight must reestablish pressure on return");
        focus.reset();
        equal(0, focus.observe(FAR, SealBattleTempo.Lane.MID, 148), "closing any cast clears charge history");
        System.out.println("LAST_SEAL_PLAYER_PRESSURE_PASS");
    }
}
