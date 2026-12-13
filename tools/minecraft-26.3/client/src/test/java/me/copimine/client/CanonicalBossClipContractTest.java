package me.copimine.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Canonical boss clip contract: the seven authored gameplay clips plus the
 * staged defeat clips must resolve in the active 26.3 client with their
 * documented lengths and artist aliases.
 *
 * <p>This is the automated half of Kagune canonical section 4. Native visual
 * acceptance of the rendered poses is still the owner's playtest.</p>
 */
class CanonicalBossClipContractTest {
    private static final float EPSILON = 0.0002F;

    @Test
    void theSevenCanonicalGameplayClipsKeepTheirAuthoredLengths() {
        assertEquals(4.0F, UserEndBossAnimationPlayer.clipLengthSeconds("IDLE_BREATH"), EPSILON);
        assertEquals(2.0417F, UserEndBossAnimationPlayer.clipLengthSeconds("RUN"), EPSILON);
        assertEquals(3.0F, UserEndBossAnimationPlayer.clipLengthSeconds("MELEE_SWIPE"), EPSILON);
        assertEquals(1.0F, UserEndBossAnimationPlayer.clipLengthSeconds("HURT"), EPSILON);
        assertEquals(2.0F, UserEndBossAnimationPlayer.clipLengthSeconds("DYING"), EPSILON);
        assertEquals(4.0417F, UserEndBossAnimationPlayer.clipLengthSeconds("CHEST_STRIKE"), EPSILON);
        assertEquals(9.0417F, UserEndBossAnimationPlayer.clipLengthSeconds("GROUND_SLAM"), EPSILON);
    }

    @Test
    void artistAliasesResolveToTheCanonicalWireNames() {
        assertEquals("IDLE_BREATH", BossAnimationId.fromWire("Idle").wireId());
        assertEquals("RUN", BossAnimationId.fromWire("Running2").wireId());
        assertEquals("MELEE_SWIPE", BossAnimationId.fromWire("Swipe2").wireId());
        assertEquals("HURT", BossAnimationId.fromWire("Hurt2").wireId());
        assertEquals("DYING", BossAnimationId.fromWire("Dying2").wireId());
        assertEquals("CHEST_STRIKE", BossAnimationId.fromWire("udar_iz_grudi").wireId());
        assertEquals("GROUND_SLAM", BossAnimationId.fromWire("udar_po_zemle2").wireId());
    }

    @Test
    void everyDocumentedWireNameResolvesToItsCanonicalAnimationId() {
        for (String wire : new String[]{"IDLE_BREATH", "RUN", "MELEE_SWIPE", "HURT", "DYING",
                "CHEST_STRIKE", "GROUND_SLAM", "DEATH_STAGGER", "DEATH_KNEEL", "DEATH_SHATTER"}) {
            assertEquals(wire, BossAnimationId.fromWire(wire).wireId(), wire);
        }
    }

    @Test
    void stagedDefeatClipsCoverTheFourteenSecondSequenceAndAreNotFrozen() {
        // BossDefeatSequencePolicy: 60 + 80 + 60 ticks, then an 80-tick stream.
        assertEquals(3.0F, UserEndBossAnimationPlayer.clipLengthSeconds("DEATH_STAGGER"), EPSILON);
        assertEquals(4.0F, UserEndBossAnimationPlayer.clipLengthSeconds("DEATH_KNEEL"), EPSILON);
        assertEquals(3.0F, UserEndBossAnimationPlayer.clipLengthSeconds("DEATH_SHATTER"), EPSILON);
        for (String clip : new String[]{"DEATH_STAGGER", "DEATH_KNEEL", "DEATH_SHATTER"}) {
            assertTrue(UserEndBossAnimationPlayer.hasClip(clip), clip);
            ChameleonGuardianGeometry.GuardianPose start =
                    UserEndBossAnimationPlayer.sample(clip, 0.0F);
            ChameleonGuardianGeometry.GuardianPose middle =
                    UserEndBossAnimationPlayer.sample(clip,
                            UserEndBossAnimationPlayer.clipLengthSeconds(clip) * 20.0F * 0.5F);
            assertNotNull(start);
            assertNotNull(middle);
            assertNotEquals(start, middle, clip + " must visibly move through its clip");
        }
    }

    @Test
    void slamKeepsLegsPlantedWhileBeamUsesTheDeepBrace() {
        for (int tick=0;tick<185;tick++) {
            var slam = UserEndBossAnimationPlayer.sample("GROUND_SLAM",tick);
            for (String side : new String[]{"left_leg_low","right_leg_low"}) {
                float angle = slam.deltas().get(side).rotation().x();
                assertEquals(0F,angle,9.01F);
                var beam = UserEndBossAnimationPlayer.braceBeam(slam,1F);
                assertEquals(112.5F,beam.deltas().get(side).rotation().x(),EPSILON);
            }
        }
    }

    @Test
    void unknownWireNamesStillMapToARealPoseInsteadOfTheBindPose() {
        ChameleonGuardianGeometry.GuardianPose pose = UserEndBossAnimationPlayer.sample("NOT_A_CLIP", 8.0F);
        assertNotNull(pose);
        assertTrue(pose.hasBoneDelta("head"));
        assertFalse(pose.equals(ChameleonGuardianGeometry.GuardianPose.identity()));
    }
}
