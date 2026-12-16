package me.copimine.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** The boss visibly changes material as the fight grinds it down. */
class GuardianStageTextureTest {
    @Test
    void everyPhaseWearsItsOwnProgressiveStage() {
        RiftGuardianModelRenderer renderer = new RiftGuardianModelRenderer();
        String[] phases = {"AWAKENING", "HUNT", "RIFT", "OVERLOAD", "RAGE", "LAST_SEAL"};
        for (int stage = 0; stage < phases.length; stage++) {
            assertEquals(stage, RiftGuardianModelRenderer.stageFor(phases[stage]));
            assertEquals("textures/entity/end_rift_user_boss_stage" + stage + ".png",
                    renderer.textureForPhase(phases[stage]).getPath());
        }
        // Unknown/blank phases must not fall off the sheet.
        assertEquals(0, RiftGuardianModelRenderer.stageFor(null));
        assertEquals(0, RiftGuardianModelRenderer.stageFor("NOT_A_PHASE"));
    }

    @Test
    void everyStageSheetShipsInTheClientResources() throws Exception {
        for (int stage = 0; stage < 6; stage++) {
            String path = "/assets/copimineclient/textures/entity/end_rift_user_boss_stage"
                    + stage + ".png";
            try (InputStream stream = GuardianStageTextureTest.class.getResourceAsStream(path)) {
                assertNotNull(stream, path);
                assertTrue(stream.read() >= 0, path);
            }
        }
    }

    @Test
    void canonicalFourPhaseBossUsesTheNew256pxPaintedArmourSheets() throws Exception {
        RiftGuardianModelRenderer renderer = new RiftGuardianModelRenderer();
        String[][] expected = {
                {"AWAKENING", "rift_sovereign_0.png"},
                {"RIFT", "rift_sovereign_1.png"},
                {"OVERLOAD", "rift_sovereign_2.png"},
                {"LAST_SEAL", "rift_sovereign_3.png"},
        };
        Set<String> signatures = new HashSet<>();
        for (String[] row : expected) {
            var texture = renderer.textureForEntity("boss-uuid", row[0], "IDLE_BREATH");
            assertEquals("textures/entity/" + row[1], texture.getPath(), row[0]);
            String path = "/assets/copimineclient/" + texture.getPath();
            try (InputStream stream = GuardianStageTextureTest.class.getResourceAsStream(path)) {
                assertNotNull(stream, path);
                BufferedImage image = ImageIO.read(stream);
                assertNotNull(image, path);
                assertEquals(256, image.getWidth(), path);
                assertEquals(256, image.getHeight(), path);
                int opaque = 0;
                long checksum = 1469598103934665603L;
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        int argb = image.getRGB(x, y);
                        if ((argb >>> 24) >= 128) opaque++;
                        checksum = (checksum ^ argb) * 1099511628211L;
                    }
                }
                assertTrue(opaque > 4_000, path + " paints only " + opaque + " pixels");
                signatures.add(Long.toHexString(checksum));
            }
        }
        assertEquals(4, signatures.size(), "each canonical phase must have a distinct armour sheet");
    }

    @Test
    void legacyAndNonEndermanCarrierFallbacksStayOnTheCurrentFamily() {
        RiftGuardianModelRenderer renderer = new RiftGuardianModelRenderer();
        assertEquals("textures/entity/rift_sovereign_0.png",
                RiftGuardianModelRenderer.bossTexture().getPath());
        for (String legacy : new String[]{"HUNT", "RAGE", null, "NOT_A_PHASE"}) {
            var texture = renderer.textureForEntity("decoy", legacy, "IDLE_BREATH");
            assertNotNull(texture, "legacy carrier phase " + legacy);
            assertTrue(texture.getPath().startsWith("textures/entity/"), texture.getPath());
        }
    }
}