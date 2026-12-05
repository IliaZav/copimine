package me.copimine.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftRamArmorAnimationPolicyTest {

    @Test
    void theStageIsClampedToTheSevenPlateChain() {
        assertEquals(0, RiftRamArmorAnimationPolicy.clampStage(-3));
        assertEquals(0, RiftRamArmorAnimationPolicy.clampStage(0));
        assertEquals(4, RiftRamArmorAnimationPolicy.clampStage(4));
        assertEquals(7, RiftRamArmorAnimationPolicy.clampStage(7));
        assertEquals(7, RiftRamArmorAnimationPolicy.clampStage(99));
    }

    @Test
    void anUnknownOrExpiredBreakCarriesNoKnock() {
        assertEquals(0F, RiftRamArmorAnimationPolicy.breakKnock(0, Float.POSITIVE_INFINITY), 1.0E-6F);
        assertEquals(0F, RiftRamArmorAnimationPolicy.breakKnock(0, Float.NaN), 1.0E-6F);
        assertEquals(0F, RiftRamArmorAnimationPolicy.breakKnock(0, -1F), 1.0E-6F);
        assertEquals(0F, RiftRamArmorAnimationPolicy.breakKnock(0, 12.1F), 1.0E-6F);
        assertFalse(RiftRamArmorAnimationPolicy.reactionActive(Float.POSITIVE_INFINITY));
        assertTrue(RiftRamArmorAnimationPolicy.reactionActive(0F));
        assertTrue(RiftRamArmorAnimationPolicy.reactionActive(12F));
    }

    @Test
    void theChainShockDecaysAndStaysTiny() {
        // A fresh break must be readable, but never a full plate flip.
        float fresh = 0F;
        for (int plate = 0; plate < RiftRamArmorAnimationPolicy.PLATE_COUNT; plate++) {
            float knock = Math.abs(RiftRamArmorAnimationPolicy.breakKnock(plate, 0F));
            assertTrue(knock <= .14F, "plate " + plate + " knock " + knock);
            fresh = Math.max(fresh, knock);
        }
        assertTrue(fresh > .05F, "a fresh break has to be visible, got " + fresh);

        float late = 0F;
        for (int plate = 0; plate < RiftRamArmorAnimationPolicy.PLATE_COUNT; plate++) {
            late = Math.max(late, Math.abs(RiftRamArmorAnimationPolicy.breakKnock(plate, 11.5F)));
        }
        assertTrue(late < fresh, "shock must decay: " + late + " vs " + fresh);
    }

    @Test
    void theShockTravelsAlongTheChainInsteadOfMovingItAsOneBlock() {
        for (int sinceBreak = 0; sinceBreak <= 8; sinceBreak++) {
            float first = RiftRamArmorAnimationPolicy.breakKnock(0, sinceBreak);
            float second = RiftRamArmorAnimationPolicy.breakKnock(1, sinceBreak);
            assertTrue(Math.abs(first - second) > .002F,
                    "plates 0 and 1 move together at tick " + sinceBreak);
        }
    }

    @Test
    void theRattleGrowsAsTheChainLosesPlatesAndStopsWithTheRam() {
        // sin(walkPos * .6662 + plate * 1.15) == 1 for plate 0 at this clock.
        float clock = (float) ((Math.PI / 2) / .6662);
        float intact = Math.abs(RiftRamArmorAnimationPolicy.rattle(0, 0, clock, 1F));
        float broken = Math.abs(RiftRamArmorAnimationPolicy.rattle(0, 7, clock, 1F));
        assertTrue(intact > .008F, "intact armour still rattles a little, got " + intact);
        assertTrue(broken > intact * 2F, "loose armour rattles more: " + broken + " vs " + intact);
        assertTrue(broken <= .038F, "rattle stays subtle, got " + broken);

        // A standing Ram has no walk clock, so the armour is still.
        assertEquals(0F, RiftRamArmorAnimationPolicy.rattle(0, 7, clock, 0F), 1.0E-6F);
    }

    @Test
    void theCombinedRotationIsTheSumOfBothLayers() {
        float clock = 1.7F;
        float knock = RiftRamArmorAnimationPolicy.breakKnock(3, 4F);
        float rattle = RiftRamArmorAnimationPolicy.rattle(3, 5, clock, .8F);
        assertEquals(knock + rattle,
                RiftRamArmorAnimationPolicy.plateRotation(3, 5, 4F, clock, .8F), 1.0E-6F);
        assertEquals(rattle,
                RiftRamArmorAnimationPolicy.plateRotation(3, 5, Float.POSITIVE_INFINITY, clock, .8F),
                1.0E-6F);
    }

    @Test
    void theTwoSidesOpenOutwardAsTheChainLoosens() {
        assertEquals(0F, RiftRamArmorAnimationPolicy.loosenessOffset(0, 0), 1.0E-6F);
        assertTrue(RiftRamArmorAnimationPolicy.loosenessOffset(0, 7) < 0F);
        assertTrue(RiftRamArmorAnimationPolicy.loosenessOffset(1, 7) > 0F);
        assertEquals(-RiftRamArmorAnimationPolicy.loosenessOffset(0, 7),
                RiftRamArmorAnimationPolicy.loosenessOffset(1, 7), 1.0E-6F);
        assertEquals(0F, RiftRamArmorAnimationPolicy.loosenessOffset(1, 7)
                + RiftRamArmorAnimationPolicy.loosenessOffset(0, 7), 1.0E-6F);
    }
}
