package me.copimine.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.monster.ravager.RavagerModel;

/** Seven forged plates baked into the Ravager's body and four leg joints. */
public final class RiftRamArmorGeometry {
    private static final String[] JOINTS = {"body", "body", "body", "right_front_leg",
            "left_front_leg", "right_hind_leg", "left_hind_leg"};
    private static final String[] PLATES = {"ram_right_pauldron", "ram_left_pauldron", "ram_dorsal_keel",
            "ram_right_bracer", "ram_left_bracer", "ram_right_greave", "ram_left_greave"};
    // Authored rest pose of each plate, mirrored from the PartPose values in
    // layer(). The per-frame animation sets the pose absolutely instead of
    // accumulating, because a ModelPart keeps its rotations between frames.
    private static final float[] REST_X = {-7.7F, 7.7F, 0F, -3.5F, 3.5F, -3.5F, 3.5F};
    private static final float[] REST_Y = {-4.5F, -4.5F, -2.5F, 7F, 7F, 12F, 12F};
    private static final float[] REST_Z = {5.6F, 5.6F, 13.4F, -1.5F, -1.5F, 1.3F, 1.3F};
    private static final float[] REST_X_ROT = {-.11F, -.11F, .03F, -.12F, -.12F, .24F, .24F};
    private static final float[] REST_Y_ROT = {.26F, -.26F, 0F, 0F, 0F, 0F, 0F};
    private static final float[] REST_Z_ROT = {-.17F, .17F, 0F, -.07F, .07F, -.07F, .07F};

    private RiftRamArmorGeometry() {
    }

    public static LayerDefinition layer() {
        // The extra UV islands sit between native faces on the 128x128 atlas.
        return RavagerModel.createBodyLayer().apply(mesh -> {
            PartDefinition root = mesh.getRoot();
            PartDefinition body = root.getChild("body");
            PartDefinition brow = root.getChild("neck").getChild("head").addOrReplaceChild("rift_visor",
                    CubeListBuilder.create().texOffs(62,104).addBox(-5.5F,-3,-1,11,5,2),
                    PartPose.offset(0,-16,-14.5F));
            brow.addOrReplaceChild("keystone", CubeListBuilder.create().texOffs(92,48)
                    .addBox(-1.5F,-5,-1,3,7,2), PartPose.offsetAndRotation(0,0,-1.5F,-.19F,0,0));
            for (int side : new int[]{-1,1}) {
                brow.addOrReplaceChild(side<0 ? "west_fin":"east_fin",
                        CubeListBuilder.create().texOffs(110,48).mirror(side>0)
                                .addBox(-1,-7,-1.5F,2,8,3),
                        PartPose.offsetAndRotation(side*4.4F,-1,0,-.52F,0,side*.4F));
            }
            for (int side : new int[]{-1, 1}) {
                int index = side < 0 ? 0 : 1;
                PartDefinition pauldron = body.addOrReplaceChild(PLATES[index],
                        CubeListBuilder.create().texOffs(62, 104).mirror(side > 0)
                                .addBox(-1.5F, -6.5F, -5, 3, 13, 10),
                        PartPose.offsetAndRotation(side * 7.7F, -4.5F, 5.6F,
                                -.11F, -side * .26F, side * .17F));
                pauldron.addOrReplaceChild("forged_ridge",
                        CubeListBuilder.create().texOffs(88, 104)
                                .addBox(-1, -6.5F, -1, 2, 13, 2),
                        PartPose.offsetAndRotation(side * 1.7F, 0, 3.9F,
                                .12F, 0, side * .05F));
                for (int rivet = 0; rivet < 3; rivet++) {
                pauldron.addOrReplaceChild("clasp_" + rivet,
                        CubeListBuilder.create().texOffs(88, 104).addBox(-1, -1, -1, 2, 2, 2),
                        PartPose.offsetAndRotation(side * 1.52F, -4F + rivet * 4F, -2.72F,
                                .78F, 0, side * .17F));
            }
            pauldron.addOrReplaceChild("forward_flange",
                        CubeListBuilder.create().texOffs(110, 48)
                                .addBox(-1.5F, -1, -3, 3, 6, 6),
                        PartPose.offsetAndRotation(side * .5F, -6.5F, .6F,
                                -.25F, side * .18F, side * .31F));
            }
            // The body cube is rotated 90 degrees around X. Its local +Z is
            // up in the world and local +Y follows the spine toward the tail.
            PartDefinition keel = body.addOrReplaceChild(PLATES[2],
                    CubeListBuilder.create().texOffs(96, 104)
                            .addBox(-5.5F, -6, -1, 11, 12, 2),
                    PartPose.offsetAndRotation(0, -2.5F, 13.4F, .03F, 0, 0));
            for (int side : new int[]{-1, 1}) {
                keel.addOrReplaceChild(side < 0 ? "right_slope" : "left_slope",
                        CubeListBuilder.create().texOffs(96, 106)
                                .addBox(-1.5F, -6, -.8F, 3, 12, 1.6F),
                        PartPose.offsetAndRotation(side * 5.2F, .4F, -.45F,
                                0, side * .45F, 0));
            }
            keel.addOrReplaceChild("back_spur", CubeListBuilder.create().texOffs(110, 48)
                            .addBox(-1.5F, -2, -1.5F, 3, 6, 3),
                    PartPose.offsetAndRotation(0, 4.7F, 1.5F, .57F, 0, 0));

            for (int i = 3; i < PLATES.length; i++) {
                boolean front = i <= 4;
                int side = i % 2 == 1 ? -1 : 1;
                PartDefinition leg = root.getChild(JOINTS[i]);
                PartDefinition plate = leg.addOrReplaceChild(PLATES[i],
                        CubeListBuilder.create().texOffs(92, 48).mirror(side > 0)
                                .addBox(-1.5F, 0, -3, 3, front ? 11 : 9, 6),
                        PartPose.offsetAndRotation(side * 3.5F, front ? 7 : 12,
                                front ? -1.5F : 1.3F, front ? -.12F : .24F, 0, side * .07F));
                plate.addOrReplaceChild("lapped_scale",
                        CubeListBuilder.create().texOffs(110, 48).mirror(side > 0)
                                .addBox(-1, 0, -2.5F, 2, 6, 5),
                        PartPose.offsetAndRotation(side * 1.15F, front ? 4.7F : 2,
                                front ? -.4F : .65F, .03F, side * .23F, -side * .11F));
            }
            return mesh;
        });
    }

    public static void applyStage(ModelPart root, int stage) {
        ModelPart head = root.getChild("neck").getChild("head");
        if (head.hasChild("rift_visor")) head.getChild("rift_visor").visible = stage >= 0 && stage < 7;
        for (int i = 0; i < PLATES.length; i++) {
            var joint = root.getChild(JOINTS[i]);
            if (joint.hasChild(PLATES[i])) {
                joint.getChild(PLATES[i]).visible = stage >= 0 && i >= stage;
            }
        }
    }

    /**
     * Poses the plates that are still bolted on.
     *
     * <p>Visibility stays owned by {@link #applyStage}: the server's visual id is
     * the single authority for how many plates exist. This method only adds the
     * local reaction around that stage. Every pose is written absolutely from
     * the authored rest values, so repeated frames cannot accumulate drift and a
     * reconnect resumes at the current pose.</p>
     *
     * @param sinceBreak ticks since the client observed the last stage increase;
     *                   {@link Float#POSITIVE_INFINITY} means "no recent break"
     */
    public static void animate(ModelPart root, int stage, float sinceBreak,
                               float walkPosition, float walkSpeed) {
        int clamped = RiftRamArmorAnimationPolicy.clampStage(stage);
        for (int i = 0; i < PLATES.length; i++) {
            var joint = root.getChild(JOINTS[i]);
            if (!joint.hasChild(PLATES[i])) continue;
            ModelPart plate = joint.getChild(PLATES[i]);
            float rotation = RiftRamArmorAnimationPolicy.plateRotation(
                    i, clamped, sinceBreak, walkPosition, walkSpeed);
            float drift = RiftRamArmorAnimationPolicy.loosenessOffset(i, clamped);
            plate.x = REST_X[i] + drift;
            plate.y = REST_Y[i] - Math.abs(rotation) * .35F;
            plate.z = REST_Z[i];
            plate.xRot = REST_X_ROT[i] + rotation * .75F;
            plate.yRot = REST_Y_ROT[i];
            plate.zRot = REST_Z_ROT[i] + rotation;
        }
    }
}
