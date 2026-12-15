package me.copimine.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The boss bar must show that the party's damage landed.
 *
 * <p>A bar that only ever renders the current health gives no feedback for a
 * burst: the number simply is smaller next frame. The chip is the gap between
 * the trailing value and the current one, and it has to close on its own so a
 * stalled bar is not left looking like permanent damage.</p>
 */
public final class EndRiftBossBarChipTest {
    @Test
    void aDropCreatesATrailingChip() {
        EndRiftBossBarHud.resetTrackingForTest();
        EndRiftBossBarHud.trackProgressForTest(1.0F);
        EndRiftBossBarHud.trackProgressForTest(0.7F);
        assertEquals(1.0F, EndRiftBossBarHud.trailingProgressForTest(), 1.0e-6F,
                "the chip must hold the pre-hit value so the lost slice is visible");
    }

    @Test
    void healingDoesNotCreateAChip() {
        EndRiftBossBarHud.resetTrackingForTest();
        EndRiftBossBarHud.trackProgressForTest(0.4F);
        EndRiftBossBarHud.trackProgressForTest(0.8F);
        assertEquals(0.4F, EndRiftBossBarHud.trailingProgressForTest(), 1.0e-6F,
                "a rising bar must not draw a red chip");
    }

    @Test
    void repeatedHitsKeepTheHighestTrailingValue() {
        EndRiftBossBarHud.resetTrackingForTest();
        EndRiftBossBarHud.trackProgressForTest(1.0F);
        EndRiftBossBarHud.trackProgressForTest(0.9F);
        EndRiftBossBarHud.trackProgressForTest(0.6F);
        assertEquals(1.0F, EndRiftBossBarHud.trailingProgressForTest(), 1.0e-6F,
                "the chip must span the whole burst, not just the last hit");
    }

    @Test
    void progressIsClampedForRendering() {
        assertEquals(0.0F, EndRiftBossBarHud.clampProgressForTest(-5.0D), 1.0e-6F);
        assertEquals(1.0F, EndRiftBossBarHud.clampProgressForTest(5.0D), 1.0e-6F);
        assertEquals(0.0F, EndRiftBossBarHud.clampProgressForTest(Double.NaN), 1.0e-6F);
        assertTrue(EndRiftBossBarHud.clampProgressForTest(0.5D) > 0.49F);
    }

    @Test
    void aNewEncounterCannotInheritThePreviousDamageChip() {
        EndRiftBossBarHud.resetTrackingForTest();
        EndRiftBossBarHud.trackProgress("eventA:boss", 1.0F);
        EndRiftBossBarHud.trackProgress("eventA:boss", 0.2F);
        assertEquals(1.0F, EndRiftBossBarHud.trailingProgressForTest(), 1.0e-6F);
        EndRiftBossBarHud.trackProgress("eventB:boss", 0.6F);
        assertEquals(0.6F, EndRiftBossBarHud.trailingProgressForTest(), 1.0e-6F);
    }

    @Test
    void phaseMarkersStayOrdered() {
        float[] markers = EndRiftBossBarHud.phaseMarkersForTest();
        assertEquals(3, markers.length, "four live combat phases");
        assertEquals(.3f,markers[0]); assertEquals(.5f,markers[1]); assertEquals(.7f,markers[2]);
        int index=0;
        for(String id : new String[]{"AWAKENING","RIFT","OVERLOAD","LAST_SEAL"})
            assertEquals(index++, EndRiftBossBarHud.form(EndRiftBossBarHud.phaseIndex(id)));
        for (int i = 1; i < markers.length; i++) {
            assertTrue(markers[i] > markers[i - 1], "phase markers must ascend");
        }
    }

    @Test
    void theStagePipsTrackTheFourApprovedPhases() {
        assertEquals(1, EndRiftBossBarHud.stagePips(""));
        assertEquals(1, EndRiftBossBarHud.stagePips("AWAKENING"));
        assertEquals(2, EndRiftBossBarHud.stagePips("RIFT"));
        assertEquals(3, EndRiftBossBarHud.stagePips("OVERLOAD"));
        assertEquals(4, EndRiftBossBarHud.stagePips("LAST_SEAL"));
        // A wire value the client does not know must not fall off the row.
        assertEquals(1, EndRiftBossBarHud.stagePips("NOT_A_PHASE"));
        // The removed six-phase ladder must not be reintroduced behind the bar.
        assertEquals(1, EndRiftBossBarHud.stagePips("HUNT"));
        assertEquals(1, EndRiftBossBarHud.stagePips("RAGE"));
    }
}
