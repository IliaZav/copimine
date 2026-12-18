package me.copimine.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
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
        // Preserve the original atlas for the legacy 26.3 client.
        return RavagerModel.createBodyLayer().apply(mesh->decorate(mesh,false));
    }

    /** Active Fabric: original base coordinates plus dedicated, non-overlapping forge UV islands. */
    public static LayerDefinition forgeLayer(){
        var nativeMesh=new MeshDefinition[1];
        RavagerModel.createBodyLayer().apply(mesh->{nativeMesh[0]=mesh;return mesh;});
        return LayerDefinition.create(decorate(nativeMesh[0],true),256,256);
    }
    private static CubeListBuilder material(boolean forge,int x,int y,int fx,int fy){
        return CubeListBuilder.create().texOffs(forge?fx:x,forge?fy:y);
    }

    private static MeshDefinition decorate(MeshDefinition mesh,boolean forge){
        PartDefinition root = mesh.getRoot();
            PartDefinition body = root.getChild("body");
            PartDefinition brow = root.getChild("neck").getChild("head").addOrReplaceChild("rift_visor",
                    material(forge,62,114,0,132).addBox(-5.5F,-3,-1,11,5,2),
                    PartPose.offset(0,-16,-14.5F));
            brow.addOrReplaceChild("keystone", material(forge,96,52,32,132)
                    .addBox(-1.5F,-5,-1,3,7,2), PartPose.offsetAndRotation(0,0,-1.5F,-.19F,0,0));
            for (int side : new int[]{-1,1}) {
                brow.addOrReplaceChild(side<0 ? "west_fin":"east_fin",
                        material(forge,110,48,48,132).mirror(side>0)
                                .addBox(-1,-7,-1.5F,2,8,3),
                        PartPose.offsetAndRotation(side*4.4F,-1,0,-.52F,0,side*.4F));
            }
            for (int side : new int[]{-1, 1}) {
                int index = side < 0 ? 0 : 1;
                PartDefinition pauldron = body.addOrReplaceChild(PLATES[index],
                        material(forge,62,104,0,148).mirror(side > 0)
                                .addBox(-1.5F, -6.5F, -5, 3, 13, 10),
                        PartPose.offsetAndRotation(side * 7.7F, -4.5F, 5.6F,
                                -.11F, -side * .26F, side * .17F));
                pauldron.addOrReplaceChild("forged_ridge",
                        material(forge,88,104,32,148)
                                .addBox(-1, -6.5F, -1, 2, 13, 2),
                        PartPose.offsetAndRotation(side * 1.7F, 0, 3.9F,
                                .12F, 0, side * .05F));
                for (int rivet = 0; rivet < 3; rivet++) {
                pauldron.addOrReplaceChild("clasp_" + rivet,
                        material(forge,88,104,48,148).addBox(-1, -1, -1, 2, 2, 2),
                        PartPose.offsetAndRotation(side * 1.52F, -4F + rivet * 4F, -2.72F,
                                .78F, 0, side * .17F));
            }
            pauldron.addOrReplaceChild("forward_flange",
                        material(forge,110,48,64,148)
                                .addBox(-1.5F, -1, -3, 3, 6, 6),
                        PartPose.offsetAndRotation(side * .5F, -6.5F, .6F,
                                -.25F, side * .18F, side * .31F));
            }
            // The body cube is rotated 90 degrees around X. Its local +Z is
            // up in the world and local +Y follows the spine toward the tail.
            PartDefinition keel = body.addOrReplaceChild(PLATES[2],
                    material(forge,96,104,0,176)
                            .addBox(-5.5F, -6, -1, 11, 12, 2),
                    PartPose.offsetAndRotation(0, -2.5F, 13.4F, .03F, 0, 0));
            for (int side : new int[]{-1, 1}) {
                keel.addOrReplaceChild(side < 0 ? "right_slope" : "left_slope",
                        material(forge,96,104,32,176)
                                .addBox(-1.5F, -6, -1, 3, 12, 2),
                        PartPose.offsetAndRotation(side * 5.2F, .4F, -.45F,
                                0, side * .45F, 0));
            }
            keel.addOrReplaceChild("back_spur", material(forge,110,48,48,176)
                            .addBox(-1.5F, -2, -1.5F, 3, 6, 3),
                    PartPose.offsetAndRotation(0, 4.7F, 1.5F, .57F, 0, 0));

            for (int i = 3; i < PLATES.length; i++) {
                boolean front = i <= 4;
                int side = i % 2 == 1 ? -1 : 1;
                PartDefinition leg = root.getChild(JOINTS[i]);
                PartDefinition plate = leg.addOrReplaceChild(PLATES[i],
                        material(forge,92,48,0,200).mirror(side > 0)
                                .addBox(-1.5F, 0, -3, 3, front ? 11 : 9, 6),
                        PartPose.offsetAndRotation(side * 3.5F, front ? 7 : 12,
                                front ? -1.5F : 1.3F, front ? -.12F : .24F, 0, side * .07F));
                plate.addOrReplaceChild("lapped_scale",
                        material(forge,110,48,24,200).mirror(side > 0)
                                .addBox(-1, 0, -2.5F, 2, 6, 5),
                        PartPose.offsetAndRotation(side * 1.15F, front ? 4.7F : 2,
                                front ? -.4F : .65F, .03F, side * .23F, -side * .11F));
            }
            if(forge){
                for(int side:new int[]{-1,1}){
                    var hornName=side<0?"ram_right_crown_tooth":"ram_left_crown_tooth";
                    var bits=material(true,0,0,72,176).addBox(-1,-4,-1,2,5,2);
                    brow.addOrReplaceChild(hornName,bits,
                            PartPose.offsetAndRotation(side*5.25F,-3.8F,-.5F,-.36F,0,side*.28F));
                    int shoulder=side<0?0:1;
                    body.getChild(PLATES[shoulder]).addOrReplaceChild("forge_saddle_fin",
                            material(true,0,0,128,176).addBox(-1,-5,-1.5F,2,6,3),
                            PartPose.offsetAndRotation(side*.82F,-5.7F,2.4F,-.46F,0,side*.18F));
                }
                keel.addOrReplaceChild("ram_crown_bar",
                        material(true,0,0,88,176).addBox(-3,-.6F,-4,6,2,8),
                        PartPose.offset(0,-7.2F,-.5F));
                // Exposed metal fittings sit INSIDE the silhouette of the matching
                // removable plate. They reveal actual physical losses, no screens or decal text.
                for(int i=0;i<PLATES.length;i++){
                    var joint=root.getChild(JOINTS[i]);
                    float inner=REST_X[i]*.90F;
                    var fit=i<2?material(true,0,0,0,230).addBox(-1,-3,-3,2,6,6):
                            i==2?material(true,0,0,20,230).addBox(-4,-3,-1,8,6,2):
                            material(true,0,0,44,230).addBox(-1,3,-3,2,3,6);
                    var opening=joint.addOrReplaceChild("forge_open_"+i,fit,
                            PartPose.offsetAndRotation(inner,REST_Y[i],REST_Z[i]-(i==2?.4F:0),
                                    REST_X_ROT[i],REST_Y_ROT[i],REST_Z_ROT[i]));
                    if(i>=3)opening.addOrReplaceChild("scar_rim",
                            material(true,0,0,64,230).addBox(-1,.4F,-3,2,1,6),
                            PartPose.offset(0,3.8F,0));
                }
            }
            return mesh;
    }

    public static void applyStage(ModelPart root, int stage) {
        ModelPart head = root.getChild("neck").getChild("head");
        if (head.hasChild("rift_visor")) head.getChild("rift_visor").visible = stage >= 0 && stage < 7;
        for (int i = 0; i < PLATES.length; i++) {
            var joint = root.getChild(JOINTS[i]);
            if (joint.hasChild(PLATES[i])) {
                joint.getChild(PLATES[i]).visible = stage >= 0 && i >= stage;
            }
            if(joint.hasChild("forge_open_"+i))joint.getChild("forge_open_"+i).visible=stage>i;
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
