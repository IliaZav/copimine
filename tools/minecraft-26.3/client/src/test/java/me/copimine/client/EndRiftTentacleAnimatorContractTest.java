package me.copimine.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Canonical Kagune clip contract for the active 26.3 client.
 *
 * <p>Section 7.2 of the guardian canonical names twelve authored clips with
 * exact lengths. The animator must accept every gameplay state used by the
 * server and map THROW onto the artist's {@code trow} clip, never onto a
 * different gesture.</p>
 */
class EndRiftTentacleAnimatorContractTest {
    private static final float EPSILON = 0.0001F;

    @Test
    void theRuntimeImportKeepsAllTwelveAuthoredClipsAtTheirDocumentedLengths() {
        Map<String, KaguneModelImporter.Animation> clips = KaguneModelImporter.load().animations();
        assertEquals(12, clips.size());
        assertLength(clips, "idle", 4.0F);
        assertLength(clips, "emerge", 1.0F);
        assertLength(clips, "telegraph_grab", 1.25F);
        assertLength(clips, "grab_success", 0.83333F);
        assertLength(clips, "hold", 1.20833F);
        assertLength(clips, "trow", 0.875F);
        assertLength(clips, "grab_miss", 0.83333F);
        assertLength(clips, "hurt", 0.25F);
        assertLength(clips, "death", 1.25F);
        assertLength(clips, "retract", 0.875F);
        assertLength(clips, "spawn_under_player", 0.41667F);
        assertLength(clips, "shield_channel", 0.41667F);
    }

    @Test
    void everyGameplayStateUsedByTheServerResolvesToAnAuthoredClip() {
        for (String state : new String[]{"EMERGING", "READY", "TELEGRAPH_GRAB", "GRAB_SUCCESS",
                "HOLD", "THROW", "MISS_RECOVERY", "HIT_RECOVERY", "DYING", "DEAD_RESPAWN",
                "RETRACT", "SPAWN_UNDER_PLAYER", "SHIELD_CHANNEL", "RECOVERY", "IDLE",
                "EMERGE", "GRAB_MISS", "HURT", "DEATH"}) {
            assertTrue(EndRiftTentacleAnimator.supportsAnimation(state), state);
        }
    }

    @Test
    void grabHoldAndThrowAreThreeDistinctGestures() {
        assertFalse(EndRiftTentacleAnimator.sameClip("TELEGRAPH_GRAB", "GRAB_SUCCESS"));
        assertFalse(EndRiftTentacleAnimator.sameClip("GRAB_SUCCESS", "HOLD"));
        assertFalse(EndRiftTentacleAnimator.sameClip("HOLD", "THROW"));
        assertFalse(EndRiftTentacleAnimator.sameClip("THROW", "GRAB_SUCCESS"));
        // The release uses the authored trow clip (0.875 s -> 18 ticks), not hold.
        assertEquals(18, EndRiftTentacleAnimator.durationTicks("THROW"));
        assertEquals(25, EndRiftTentacleAnimator.durationTicks("HOLD"));
        assertEquals(17, EndRiftTentacleAnimator.durationTicks("GRAB_SUCCESS"));
        assertEquals(9, EndRiftTentacleAnimator.durationTicks("SPAWN_UNDER_PLAYER"));
    }

    @Test
    void idleStatesShareTheFourSecondLoopAndDeathIsTerminal() {
        assertTrue(EndRiftTentacleAnimator.sameClip("IDLE", "READY"));
        assertTrue(EndRiftTentacleAnimator.sameClip("READY", "SHIELD_CHANNEL"));
        assertTrue(EndRiftTentacleAnimator.loops("READY"));
        assertFalse(EndRiftTentacleAnimator.loops("DYING"));
        assertEquals(80, EndRiftTentacleAnimator.durationTicks("READY"));
        assertEquals(25, EndRiftTentacleAnimator.durationTicks("DYING"));
    }

    private static void assertLength(Map<String, KaguneModelImporter.Animation> clips,
                                     String name, float expected) {
        KaguneModelImporter.Animation clip = clips.get(name);
        assertEquals(expected, clip == null ? -1.0F : clip.lengthSeconds(), EPSILON, name);
    }
}
