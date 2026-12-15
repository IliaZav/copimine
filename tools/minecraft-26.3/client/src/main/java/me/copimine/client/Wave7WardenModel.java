package me.copimine.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.monster.warden.WardenModel;
import net.minecraft.client.renderer.entity.state.WardenRenderState;
import net.minecraft.util.Mth;

/**
 * Named trial Warden rig: the vanilla colossus plus a rift crown, a chest
 * plate, back spines and shoulder shards.
 *
 * <p>The additions are deliberately read as armour bolted onto the Warden
 * rather than as another creature, because the trial must still be instantly
 * recognisable as "the big one". Every added part is baked into the vanilla
 * head/body so it inherits the Warden's own head tracking and breathing — a
 * part parented to the root would stay fixed while the creature turned.</p>
 */
public final class Wave7WardenModel extends WardenModel {
    private final ModelPart riftCrown;
    private final ModelPart chestPlate;
    private final ModelPart backSpines;
    private final ModelPart leftShard;
    private final ModelPart rightShard;
    private final ModelPart riftCore;

    public Wave7WardenModel(ModelPart root) {
        super(root);
        EndRiftAtlasUvLayout.fit(root, "end_rift_wave7_warden.png");
        ModelPart body = root.getChild("bone").getChild("body");
        this.riftCrown = body.getChild("head").getChild("rift_crown");
        this.chestPlate = body.getChild("rift_chest_plate");
        this.backSpines = body.getChild("rift_back_spines");
        this.leftShard = body.getChild("rift_shard_left");
        this.rightShard = body.getChild("rift_shard_right");
        this.riftCore = body.getChild("rift_core");
    }

    public static LayerDefinition createLayer() {
        return WardenModel.createBodyLayer().apply(mesh -> {
            ModelPartParts.addWardenDetails(mesh.getRoot());
            return mesh;
        });
    }

    /**
     * Animation is layered so the additions never fight the vanilla motion.
     *
     * <p>The Warden's own rig already owns head tracking, arm swing and the
     * roar; the rift pieces only breathe against it. Because each added part is
     * a child of the vanilla body or head, the offsets below are small local
     * adjustments on top of that motion, which is what makes the armour look
     * attached instead of hovering.</p>
     */
    @Override
    public void setupAnim(WardenRenderState state) {
        super.setupAnim(state);
        float age = state.ageInTicks;
        float pulse = Mth.sin(age * 0.075F);
        float breath = Mth.cos(age * 0.038F);
        riftCrown.yRot = pulse * 0.035F;
        riftCrown.xRot = breath * 0.018F;
        chestPlate.yScale = 1.0F + Math.abs(pulse) * 0.055F;
        chestPlate.xRot = breath * 0.012F;
        ModelPart chest = root().getChild("bone").getChild("body");
        var frame = ((EndRiftRenderStateAccess) state).copimine$trialFrame();
        float flare = frame == null ? .055F : .28F;
        chest.getChild("west_mantle").zRot = -.26F - flare*(1+pulse);
        chest.getChild("east_mantle").zRot = .26F + flare*(1+pulse);
        backSpines.zRot = pulse * 0.025F;
        backSpines.xRot = -0.04F + breath * 0.02F;
        // The shards fan outward on the breath and pull back on the beat, which
        // reads as a living mantle rather than a static prop.
        leftShard.zRot = -0.10F - Math.abs(pulse) * 0.07F;
        rightShard.zRot = 0.10F + Math.abs(pulse) * 0.07F;
        // Attack intent. The vanilla flags below only fire when the mob's own AI
        // plays a swing, and the trial Warden's AI is off -- its swings are
        // resolved by the plugin -- so they were permanently false and the core
        // never told the player anything. The wave pose is the authoritative
        // signal: it is leased from the same action field the damage uses.
        String wavePose = ((EndRiftRenderStateAccess) state).copimine$wavePose();
        boolean winding = ((EndRiftRenderStateAccess) state).copimine$trialFrame() == null && ("WAVE_WINDUP".equals(wavePose) || "WAVE_FROZEN".equals(wavePose));
        boolean releasing = ((EndRiftRenderStateAccess) state).copimine$trialFrame() == null && "WAVE_RELEASE".equals(wavePose);
        boolean recovering = ((EndRiftRenderStateAccess) state).copimine$trialFrame() == null && "WAVE_RECOVER".equals(wavePose);
        boolean hit = "WAVE_HIT".equals(wavePose);
        boolean dying = ((EndRiftRenderStateAccess) state).copimine$trialFrame() == null && "WAVE_DEATH".equals(wavePose);
        boolean charging = winding || releasing
                || state.attackAnimationState.isStarted()
                || state.sonicBoomAnimationState.isStarted();
        float charge = charging ? 1.0F : 0.0F;
        riftCore.yScale = 1.0F + Math.abs(pulse) * 0.10F + charge * 0.22F;
        riftCore.xScale = 1.0F + Math.abs(pulse) * 0.06F + charge * 0.14F;
        riftCore.zScale = riftCore.yScale;
        if (dying) {
            // Collapse. The trial Warden has no vanilla death animation the
            // client could reuse -- it is a scripted actor -- so the body folds
            // forward, the arms lose their guard and the rift core spends its
            // last light instead of vanishing on the removal tick.
            float sag = Mth.sin(age * 0.20F) * 0.02F;
            body.xRot += 0.88F + sag;
            body.zRot += 0.18F;
            head.xRot += 0.52F;
            leftArm.xRot += 0.70F;
            rightArm.xRot += 0.62F;
            leftArm.zRot -= 0.30F;
            rightArm.zRot += 0.26F;
            leftShard.zRot -= 0.42F;
            rightShard.zRot += 0.38F;
            backSpines.xRot += 0.30F;
            chestPlate.yScale = 0.86F;
            riftCore.yScale = 0.40F;
            riftCore.xScale = 0.40F;
            riftCore.zScale = 0.40F;
        } else if (hit) {
            // Flinch: the mass rocks back off the blow and the core gutters.
            // Deliberately short and shallow -- the miniboss has no real
            // hit-stun, so this must not read as a stagger.
            float recoil = 1.0F + Mth.sin(age * 0.42F) * 0.10F;
            body.xRot -= 0.16F * recoil;
            head.xRot -= 0.20F * recoil;
            leftArm.xRot -= 0.22F;
            rightArm.xRot -= 0.26F;
            leftShard.zRot -= 0.14F;
            rightShard.zRot += 0.14F;
            riftCore.yScale *= 0.72F;
            riftCore.xScale *= 0.72F;
            riftCore.zScale = riftCore.yScale;
        } else if (winding) {
            // Coil: the Warden rocks back onto its heels and lifts the swinging
            // arm, and the shards spread wide so the silhouette itself reads as
            // "something is coming" even before the warning particles land.
            float coil = 0.10F + Mth.sin(age * 0.30F) * 0.02F;
            body.yRot -= .32F;
            head.yRot += .22F;
            rightArm.zRot += .38F;
            riftCore.xScale *= 1.24F;
            riftCore.yScale *= 1.24F;
            body.xRot -= coil;
            head.xRot += coil * 0.6F;
            leftArm.xRot -= 0.55F;
            rightArm.xRot -= 0.55F;
            leftShard.zRot -= 0.22F;
            rightShard.zRot += 0.22F;
            backSpines.xRot -= 0.10F;
        } else if (releasing) {
            // Commit: the whole body drives forward through the swing.
            body.yRot += .28F;
            leftArm.zRot -= .32F;
            head.yRot -= .18F;
            body.xRot += 0.25F;
            head.xRot += 0.10F;
            leftArm.xRot += 0.85F;
            rightArm.xRot += 0.85F;
            leftShard.zRot += 0.10F;
            rightShard.zRot -= 0.10F;
            chestPlate.yScale += 0.08F;
        } else if (recovering) {
            // Open: the follow-through leaves the guard down, which is the
            // window the party is meant to punish.
            float slump = 0.06F + Mth.sin(age * 0.16F) * 0.015F;
            body.xRot += slump;
            head.xRot += slump;
            leftArm.xRot += 0.28F;
            rightArm.xRot += 0.28F;
            leftShard.zRot += 0.06F;
            rightShard.zRot -= 0.06F;
        }
        if (!hit && !dying) Wave7ActorAnimator.apply(root(), state, true);
    }

    private static final class ModelPartParts {
        private ModelPartParts() {
        }

        private static void addWardenDetails(net.minecraft.client.model.geom.builders.PartDefinition root) {
            var body = root.getChild("bone").getChild("body");
            for (int side : new int[]{-1,1}) {
                var mantle = body.addOrReplaceChild(side<0 ? "west_mantle":"east_mantle",
                        CubeListBuilder.create().texOffs(0, 0).mirror(side>0)
                                .addBox(-3,-2,-5,6,6,10), PartPose.offsetAndRotation(side*9,-19,0,0,0,side*.26F));
                for (int i=0;i<3;i++) {
                    mantle.addOrReplaceChild("resonator_"+i, CubeListBuilder.create().texOffs(4,4)
                            .addBox(-1,-8-i*2,-1,2,9+i*2,2),
                            PartPose.offsetAndRotation(side*(i+1),0,-3+i*3,-.24F*i,0,side*(.35F+i*.19F)));
                    body.addOrReplaceChild("rib_"+side+"_"+i,CubeListBuilder.create().texOffs(12,6)
                            .addBox(-4,-1,-1,8,2,2),
                            PartPose.offsetAndRotation(side*(5+i),-9-i*3,-6,0,side*.18F,-side*.35F));
                }
            }
            body.getChild("head").addOrReplaceChild("rift_crown",
                    CubeListBuilder.create().texOffs(72, 0)
                            .addBox(-4.0F, -20.0F, -1.5F, 8.0F, 4.0F, 3.0F),
                    PartPose.ZERO);
            body.addOrReplaceChild("rift_chest_plate",
                    CubeListBuilder.create().texOffs(72, 12)
                            .addBox(-5.0F, -10.0F, -4.8F, 10.0F, 7.0F, 1.0F),
                    PartPose.ZERO);
            body.addOrReplaceChild("rift_back_spines",
                    CubeListBuilder.create().texOffs(96, 0)
                            .addBox(-4.0F, -8.0F, 4.0F, 8.0F, 10.0F, 2.0F),
                    PartPose.ZERO);
            body.addOrReplaceChild("rift_shard_left",
                    CubeListBuilder.create().texOffs(96, 16)
                            .addBox(5.0F, -9.0F, -2.0F, 2.0F, 8.0F, 4.0F),
                    PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.10F));
            body.addOrReplaceChild("rift_shard_right",
                    CubeListBuilder.create().texOffs(110, 16)
                            .addBox(-7.0F, -9.0F, -2.0F, 2.0F, 8.0F, 4.0F),
                    PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.10F));
            body.addOrReplaceChild("rift_core",
                    CubeListBuilder.create().texOffs(72, 24)
                            .addBox(-2.0F, -6.0F, -5.6F, 4.0F, 4.0F, 1.0F),
                    PartPose.ZERO);
        }
    }
}
