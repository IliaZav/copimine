package me.copimine.client;

import net.minecraft.client.model.geom.ModelPart;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class RiftRamArmorGeometryTest {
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
}
