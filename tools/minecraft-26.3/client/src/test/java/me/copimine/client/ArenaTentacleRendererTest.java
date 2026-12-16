package me.copimine.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.List;
import javax.imageio.ImageIO;
import me.copimine.endevent.domain.SpellCastPacket;
import org.junit.jupiter.api.Test;

class ArenaTentacleRendererTest {
    @Test
    void arenaCarriesSixHugeTentaclesWithTheSameAuthoredPixels() throws Exception {
        assertEquals(6, ArenaTentacleRenderer.TENTACLE_COUNT);
        BufferedImage huge = read("/assets/copimineclient/textures/entity/end_rift_arena_tentacle_hd.png");
        BufferedImage source = read("/assets/copimineclient/textures/entity/end_rift_tentacle_hd.png");
        assertNotNull(huge);
        assertNotNull(source);
        assertEquals(source.getWidth() * 4, huge.getWidth());
        assertEquals(source.getHeight() * 4, huge.getHeight());
        // No redraw: every texel is the authored pixel repeated as a 4x4 block.
        for (int y = 0; y < huge.getHeight(); y++) {
            for (int x = 0; x < huge.getWidth(); x++) {
                assertEquals(source.getRGB(x / 4, y / 4), huge.getRGB(x, y),
                        "arena skin changed an authored texel at " + x + "," + y);
            }
        }
    }

    @Test
    void arenaRadiusAndHeightAdaptToProductionCircleAndLowCeilings() {
        ArenaTentacleRenderer.reset();
        SpellCastPacket dais = new SpellCastPacket(
                SpellCastPacket.Phase.START, 1, "seal_dais", 42L, 100, 260,
                16 | 64, 0, 0, 0.0F, 70.0F, 0.0F, 0.0F,
                List.of(new SpellCastPacket.Lane(20.0F, 70.0F, 0.0F, 0.0F, 0.0F, 1.0F, 1.18F, 6.0F))
        );
        var bounds = new me.copimine.protocol.EndEventBridgeBodyCodec.ArenaBounds(
                java.util.UUID.randomUUID(), 1L, "arena", -34, 10, -31, 29, 92, 40);
        assertEquals(29D, SignedSpellVisuals.signedArenaRadius(bounds, dais));
        assertEquals(22D, SignedSpellVisuals.signedArenaHeadroom(bounds, dais));
        // Even though seal_dais clamps its inner course to 20 blocks, the signed 60-block
        // arena envelope places the rim tentacles and crown at the real outer boundary.
        ArenaTentacleRenderer.observe(dais, 1_000L, 2_000L, 10_000L, 60.0D, 22.0D);
        assertTrue(ArenaTentacleRenderer.arenaRadiusForTest() >= 55.0D,
                "rim tentacles must follow the 60-block signed arena envelope");
        assertEquals(22.0D, ArenaTentacleRenderer.arenaHeadroomForTest(), 1.0e-6D);
        for (int i = 0; i < ArenaTentacleRenderer.TENTACLE_COUNT; i++) {
            double h = ArenaTentacleRenderer.resolveTentacleHeight(i, 2, 58.0D, 22.0D);
            assertTrue(h <= 22.0D * 0.92D + 1.0e-6D, "tentacle height must respect low ceiling headroom");
        }
        assertTrue(RiftArenaCrown.resolveRimRadius(dais, 60.0D) >= 55.0D);
        assertTrue(RiftArenaCrown.resolveZenithHeight(true, 18.0D) <= 13.0D);
        ArenaTentacleRenderer.reset();
    }

    @Test
    void oppositePairsRiseInOrderAndFinishTogetherWithinTheScene() {
        for (int i = 0; i < 3; i++) {
            double previous = 0;
            for (long age = 0; age <= 4500; age += 25) {
                double rise = ArenaTentacleRenderer.emergenceAt(age, i);
                assertEquals(rise, ArenaTentacleRenderer.emergenceAt(age, i + 3));
                assertTrue(rise >= previous && rise <= 1);
                if (age <= i * 520L) assertEquals(0.0D, rise);
                previous = rise;
            }
            assertEquals(1.0D, previous);
        }
    }

    @Test
    void resetDropsPreviousArenaState() {
        ArenaTentacleRenderer.reset();
        ArenaTentacleRenderer.reset();
        assertEquals(0.0D, ArenaTentacleRenderer.arenaRadiusForTest(), 1.0e-6D);
    }

    private static BufferedImage read(String path) throws Exception {
        try (InputStream stream = ArenaTentacleRendererTest.class.getResourceAsStream(path)) {
            return stream == null ? null : ImageIO.read(stream);
        }
    }
}
