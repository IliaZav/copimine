package me.copimine.client;

import net.minecraft.client.model.geom.ModelPart;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftRamArmorGeometryTest {
    @Test
    void armourFaceIslandsNeverSampleTransparentSkin() throws Exception {
        try (var stream = getClass().getResourceAsStream(
                "/assets/copimineclient/textures/entity/end_rift_ram_siege.png")) {
            var atlas = javax.imageio.ImageIO.read(stream);
            assertEquals(128, atlas.getWidth());
            assertEquals(128, atlas.getHeight());
            for (int[] box : new int[][] {
                    {62,114,11,5,2}, {96,52,3,7,2}, {110,48,2,8,3},
                    {62,104,3,13,10}, {88,104,2,13,2}, {88,104,2,2,2},
                    {110,48,3,6,6}, {96,104,11,12,2}, {96,104,3,12,2},
                    {110,48,3,6,3}, {92,48,3,11,6}, {92,48,3,9,6}, {110,48,2,6,5}}) {
                int w=box[2], h=box[3], depth=box[4];
                for (int y=0; y<depth+h; y++) {
                    int margin = y < depth ? depth : 0;
                    for (int x=margin; x<2*(w+depth)-margin; x++)
                        assertEquals(255, atlas.getRGB(box[0]+x, box[1]+y) >>> 24);
                }
            }
        }
    }

    @Test
    void firstTrackingUsesStageOnlyForAnExplicitRamKey() {
        var root = RiftRamArmorGeometry.layer().bakeRoot();
        var visor = root.getChild("neck").getChild("head").getChild("rift_visor");
        for (int i=0;i<8;i++) {
            var id = RiftRamVisualPolicy.resolveVisual("", "copimine.rift.ram.stage."+i);
            assertEquals(i, RiftRamVisualPolicy.stageForVisual(id));
            RiftRamArmorGeometry.applyStage(root,i);
            assertEquals(i<7,visor.visible);
        }
        RiftRamArmorGeometry.applyStage(root,-1);
        assertFalse(visor.visible);
        assertEquals("", RiftRamVisualPolicy.resolveVisual("", "copimine.rift.ram.stage.9"));
        assertEquals("", RiftRamVisualPolicy.resolveVisual("", "entity.minecraft.ravager"));
        assertEquals("bound", RiftRamVisualPolicy.resolveVisual("bound","copimine.rift.ram.stage.2"));
    }

    @Test
    void sevenJointAttachedPlatesLeaveInImpactOrder() {
        ModelPart root = RiftRamArmorGeometry.layer().bakeRoot();
        ModelPart body = root.getChild("body");
        List<ModelPart> plates = List.of(
                body.getChild("ram_right_pauldron"), body.getChild("ram_left_pauldron"),
                body.getChild("ram_dorsal_keel"),
                root.getChild("right_front_leg").getChild("ram_right_bracer"),
                root.getChild("left_front_leg").getChild("ram_left_bracer"),
                root.getChild("right_hind_leg").getChild("ram_right_greave"),
                root.getChild("left_hind_leg").getChild("ram_left_greave"));

        for (int impacts = 0; impacts <= 7; impacts++) {
            int stage = RiftRamVisualPolicy.stageForVisual(RiftRamVisualPolicy.visualForArmorStage(impacts));
            RiftRamArmorGeometry.applyStage(root, stage);
            for (int plate = 0; plate < plates.size(); plate++) {
                assertEquals(plate >= impacts, plates.get(plate).visible,
                        "plate " + plate + " at stage " + stage);
            }
        }

        // The shared renderer can render an ordinary Ravager after an intact Ram.
        RiftRamArmorGeometry.applyStage(root, 0);
        RiftRamArmorGeometry.applyStage(root, RiftRamVisualPolicy.stageForVisual(""));
        for (ModelPart plate : plates) {
            assertFalse(plate.visible);
        }
    }

    @Test
    void aStillRamKeepsTheAuthoredPlatePoseAndAFreshBreakStaysBounded() {
        ModelPart root = RiftRamArmorGeometry.layer().bakeRoot();
        List<ModelPart> plates = List.of(
                root.getChild("body").getChild("ram_right_pauldron"),
                root.getChild("body").getChild("ram_left_pauldron"),
                root.getChild("body").getChild("ram_dorsal_keel"),
                root.getChild("right_front_leg").getChild("ram_right_bracer"),
                root.getChild("left_front_leg").getChild("ram_left_bracer"),
                root.getChild("right_hind_leg").getChild("ram_right_greave"),
                root.getChild("left_hind_leg").getChild("ram_left_greave"));

        // Bake the authored pose, then animate with no break and no walk clock.
        // The two must match exactly: the animation writes absolute values, so a
        // standing Ram cannot slowly drift away from its authored armour.
        float[][] rest = new float[plates.size()][6];
        for (int i = 0; i < plates.size(); i++) {
            rest[i] = pose(plates.get(i));
        }
        RiftRamArmorGeometry.applyStage(root, 0);
        RiftRamArmorGeometry.animate(root, 0, Float.POSITIVE_INFINITY, 0F, 0F);
        for (int i = 0; i < plates.size(); i++) {
            assertPose(rest[i], plates.get(i), "standing plate " + i);
        }

        // Repeating the same frame must not accumulate.
        RiftRamArmorGeometry.animate(root, 0, Float.POSITIVE_INFINITY, 0F, 0F);
        for (int i = 0; i < plates.size(); i++) {
            assertPose(rest[i], plates.get(i), "repeated plate " + i);
        }

        // A fresh chain break moves the survivors, but inside a readable bound.
        RiftRamArmorGeometry.applyStage(root, 4);
        RiftRamArmorGeometry.animate(root, 4, 0F, 0F, 0F);
        boolean moved = false;
        for (int i = 4; i < plates.size(); i++) {
            float[] now = pose(plates.get(i));
            assertEquals(rest[i][0] + RiftRamArmorAnimationPolicy.loosenessOffset(i, 4), now[0],
                    1.0E-5F, "plate " + i + " only follows the authored looseness");
            assertEquals(rest[i][2], now[2], 1.0E-5F, "plate " + i + " drifts forward");
            assertEquals(rest[i][4], now[4], 1.0E-5F, "plate " + i + " yaw is authored");
            assertTrue(Math.abs(now[1] - rest[i][1]) <= .05F, "plate " + i + " sink bound");
            assertTrue(Math.abs(now[3] - rest[i][3]) <= .12F, "plate " + i + " pitch bound");
            assertTrue(Math.abs(now[5] - rest[i][5]) <= .14F, "plate " + i + " roll bound");
            moved |= Math.abs(now[3] - rest[i][3]) + Math.abs(now[5] - rest[i][5]) > .01F;
        }
        assertTrue(moved, "the surviving chain must answer the break");

        for (int plate = 0; plate < 4; plate++) {
            assertFalse(plates.get(plate).visible, "plate " + plate + " already left the rig");
        }

        // Once the reaction window is over the armour settles back onto the
        // authored pose with only the stage's permanent looseness left.
        RiftRamArmorGeometry.animate(root, 4, 13F, 0F, 0F);
        for (int i = 4; i < plates.size(); i++) {
            assertSettled(rest[i], plates.get(i), i, 4);
        }

        // A reconnect sees no history: it lands on the same pose as a Ram that
        // has stood there since the break, with no replayed reaction.
        RiftRamArmorGeometry.animate(root, 4, Float.POSITIVE_INFINITY, 0F, 0F);
        for (int i = 4; i < plates.size(); i++) {
            assertSettled(rest[i], plates.get(i), i, 4);
        }
    }

    private static float[] pose(ModelPart part) {
        return new float[]{part.x, part.y, part.z, part.xRot, part.yRot, part.zRot};
    }

    private static void assertSettled(float[] rest, ModelPart part, int index, int stage) {
        float[] now = pose(part);
        assertEquals(rest[0] + RiftRamArmorAnimationPolicy.loosenessOffset(index, stage), now[0],
                1.0E-5F, "settled plate " + index + " looseness");
        assertEquals(rest[1], now[1], 1.0E-5F, "settled plate " + index + " height");
        assertEquals(rest[2], now[2], 1.0E-5F, "settled plate " + index + " forward");
        assertEquals(rest[3], now[3], 1.0E-5F, "settled plate " + index + " pitch");
        assertEquals(rest[4], now[4], 1.0E-5F, "settled plate " + index + " yaw");
        assertEquals(rest[5], now[5], 1.0E-5F, "settled plate " + index + " roll");
    }

    private static void assertPose(float[] expected, ModelPart part, String label) {
        float[] actual = pose(part);
        for (int axis = 0; axis < expected.length; axis++) {
            assertEquals(expected[axis], actual[axis], 1.0E-5F,
                    label + " component " + axis);
        }
    }
}
