package me.copimine.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.EvokerRenderState;
import net.minecraft.util.Mth;

/**
 * Custom Evoker rig for the Wave 7 Archmage.
 *
 * <p>Deliberately not a re-skin of the vanilla illager: the Archmage is the only
 * trial whose body is a spellcaster, so the silhouette carries a hood, a
 * floating focus orb, a hovering sigil ring and a robe that opens in the
 * middle. The arms are the spell casters' own — while a spell winds up the
 * staff hand rises and the free hand pulls a rune circle open.</p>
 */
public final class Wave7ArchmageModel extends EntityModel<EvokerRenderState> {
    private final ModelPart head;
    private final ModelPart body;
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final ModelPart rightLeg;
    private final ModelPart leftLeg;
    private final ModelPart hoodRune;
    private final ModelPart focusOrb;
    private final ModelPart sigilRing;
    private final ModelPart robeHemis;
    private final ModelPart leftRuneHand;

    public Wave7ArchmageModel(ModelPart root) {
        super(root);
        EndRiftAtlasUvLayout.fit(root, "end_rift_wave7_archmage.png");
        this.head = root.getChild("head");
        this.body = root.getChild("body");
        this.rightArm = root.getChild("right_arm");
        this.leftArm = root.getChild("left_arm");
        this.rightLeg = root.getChild("right_leg");
        this.leftLeg = root.getChild("left_leg");
        this.hoodRune = head.getChild("rift_hood_rune");
        this.focusOrb = rightArm.getChild("rift_focus_orb");
        this.sigilRing = rightArm.getChild("rift_sigil_ring");
        this.robeHemis = body.getChild("rift_robe");
        this.leftRuneHand = leftArm.getChild("rift_rune_hand");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition head = root.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(0, 0)
                        .addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F),
                PartPose.offset(0.0F, 0.0F, 0.0F));
        head.addOrReplaceChild("rift_hood",
                CubeListBuilder.create().texOffs(32, 0)
                        .addBox(-4.0F, -10.0F, -4.0F, 8.0F, 12.0F, 8.0F,
                                new CubeDeformation(0.35F)),
                PartPose.ZERO);
        head.addOrReplaceChild("rift_hood_rune",
                CubeListBuilder.create().texOffs(56, 0)
                        .addBox(-1.0F, -13.0F, -2.0F, 2.0F, 3.0F, 1.0F),
                PartPose.ZERO);
        for (int i = -2; i <= 2; i++) {
            head.addOrReplaceChild("prism_" + (i+2), CubeListBuilder.create().texOffs(56,0)
                    .addBox(-.6F,-4F,.1F,1.2F,4F,1.2F),
                    PartPose.offsetAndRotation(i*2.7F, -10F + Math.abs(i), 3F, -.3F, 0, i*.25F));
        }
        head.addOrReplaceChild("nose",
                CubeListBuilder.create().texOffs(24, 0)
                        .addBox(-1.0F, -1.0F, -5.0F, 2.0F, 4.0F, 2.0F),
                PartPose.offset(0.0F, -2.0F, 0.0F));

        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create().texOffs(16, 20)
                        .addBox(-4.0F, 0.0F, -3.0F, 8.0F, 12.0F, 6.0F),
                PartPose.ZERO);
        body.addOrReplaceChild("rift_robe",
                CubeListBuilder.create().texOffs(16, 38)
                        .addBox(-5.0F, 6.0F, -3.8F, 10.0F, 8.0F, 7.6F),
                PartPose.ZERO);
        body.addOrReplaceChild("rift_seal",
                CubeListBuilder.create().texOffs(48, 20)
                        .addBox(-2.0F, 2.0F, -3.35F, 4.0F, 5.0F, 0.5F),
                PartPose.ZERO);

        PartDefinition rightArm = root.addOrReplaceChild("right_arm",
                CubeListBuilder.create().texOffs(40, 22)
                        .addBox(-2.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F),
                PartPose.offset(-5.0F, 2.0F, 0.0F));
        rightArm.addOrReplaceChild("rift_focus_staff",
                CubeListBuilder.create().texOffs(56, 38)
                        .addBox(-0.5F, 4.0F, -0.5F, 1.0F, 18.0F, 1.0F),
                PartPose.ZERO);
        rightArm.addOrReplaceChild("rift_focus_orb",
                CubeListBuilder.create().texOffs(48, 42)
                        .addBox(-2.0F, 2.0F, -2.0F, 4.0F, 4.0F, 4.0F),
                PartPose.offset(0.0F, 3.0F, 0.0F));
        // Four open ribs bracket the focus with a second tier of suspended facets.
        rightArm.addOrReplaceChild("rift_sigil_ring",
                CubeListBuilder.create().texOffs(12, 54)
                        .addBox(-3.5F, 1.4F, -4F, 7F, 0.65F, 0.65F)
                        .texOffs(12, 54).addBox(-3.5F, 1.4F, 3.35F, 7F, 0.65F, 0.65F)
                        .texOffs(12, 54).addBox(-4F, 1.4F, -3.5F, 0.65F, 0.65F, 7F)
                        .texOffs(12, 54).addBox(3.35F, 1.4F, -3.5F, 0.65F, 0.65F, 7F)
                        .texOffs(48, 42).addBox(-4.3F, 0.65F, -4.3F, 1.6F, 2.15F, 1.6F)
                        .texOffs(48, 42).addBox(2.7F, 0.65F, 2.7F, 1.6F, 2.15F, 1.6F),
                PartPose.offsetAndRotation(0.0F, 3.0F, 0.0F, 0.0F, 0.0F, 0.0F));

        PartDefinition leftArm = root.addOrReplaceChild("left_arm",
                CubeListBuilder.create().texOffs(40, 38)
                        .addBox(-2.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F),
                PartPose.offset(5.0F, 2.0F, 0.0F));
        leftArm.addOrReplaceChild("rift_rune_hand",
                CubeListBuilder.create().texOffs(0, 52)
                        .addBox(-1.5F, 10.0F, -1.5F, 3.0F, 3.0F, 3.0F),
                PartPose.ZERO);

        root.addOrReplaceChild("right_leg",
                CubeListBuilder.create().texOffs(0, 22)
                        .addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F),
                PartPose.offset(-2.0F, 12.0F, 0.0F));
        root.addOrReplaceChild("left_leg",
                CubeListBuilder.create().texOffs(0, 38)
                        .addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F),
                PartPose.offset(2.0F, 12.0F, 0.0F));

        return LayerDefinition.create(mesh, 64, 64);
    }

    /**
     * Three-layer animation: a real walk, a spell channel, and an idle mantle.
     *
     * <p>The previous rig zeroed both arms on the spell pose and then reset
     * {@code zRot} to zero every frame, so an idle Archmage walked with both
     * arms locked to its sides and every cast looked identical. The arms now
     * keep the gait underneath and add the channel on top, so a moving caster
     * still visibly strides.</p>
     */
    @Override
    public void setupAnim(EvokerRenderState state) {
        root().getAllParts().forEach(ModelPart::resetPose);
        float walk = state.walkAnimationPos * 0.6662F;
        float speed = state.walkAnimationSpeed;
        float age = state.ageInTicks;
        head.xRot = state.xRot * Mth.DEG_TO_RAD;
        head.yRot = state.yRot * Mth.DEG_TO_RAD;
        body.xRot = 0.0F;

        // Base layer: a slightly heavier gait than a villager, because the
        // Archmage is taller, plus a slower cadence.
        rightArm.xRot = Mth.cos(walk + Mth.PI) * 1.4F * speed;
        leftArm.xRot = Mth.cos(walk) * 1.4F * speed;
        rightArm.zRot = Mth.cos(walk) * 0.05F * speed;
        leftArm.zRot = -Mth.cos(walk) * 0.05F * speed;
        rightLeg.xRot = Mth.cos(walk) * 1.2F * speed;
        leftLeg.xRot = Mth.cos(walk + Mth.PI) * 1.2F * speed;
        hoodRune.yRot = Mth.sin(age * 0.08F) * 0.07F;

        // The Evoker's own casting flag is only set by the vanilla Evoker spell
        // AI, and the trial Archmage runs with its AI off: every cast is
        // resolved by the plugin. So `isCastingSpell` was false for the whole
        // fight and this branch -- arms, focus orb and, most importantly, the
        // sigil ring that IS the "a spell is coming" telegraph -- never ran.
        // The wave pose is leased from the same cast receipt the damage uses.
        String wavePose = ((EndRiftRenderStateAccess) state).copimine$wavePose();
        boolean winding = ((EndRiftRenderStateAccess) state).copimine$trialFrame() == null && ("WAVE_WINDUP".equals(wavePose) || "WAVE_FROZEN".equals(wavePose));
        boolean releasing = ((EndRiftRenderStateAccess) state).copimine$trialFrame() == null && "WAVE_RELEASE".equals(wavePose);
        boolean recovering = ((EndRiftRenderStateAccess) state).copimine$trialFrame() == null && "WAVE_RECOVER".equals(wavePose);
        boolean hit = "WAVE_HIT".equals(wavePose);
        boolean dying = ((EndRiftRenderStateAccess) state).copimine$trialFrame() == null && "WAVE_DEATH".equals(wavePose);
        boolean casting = state.isCastingSpell || winding || releasing;

        if (dying) {
            // Collapse. The scripted Archmage has no vanilla death animation to
            // fall back on, so the robe folds under the body, the staff arm
            // drops and the focus dies with it -- a caster that keeps
            // channelling through its own corpse is the statue defect again.
            float sag = Mth.sin(age * 0.22F) * 0.02F;
            body.xRot = 0.92F + sag;
            body.zRot = 0.20F;
            head.xRot += 0.46F;
            rightArm.xRot = 0.30F;
            leftArm.xRot = 0.36F;
            rightArm.zRot = -0.34F;
            leftArm.zRot = 0.30F;
            rightLeg.xRot = -0.55F;
            leftLeg.xRot = 0.22F;
            hoodRune.yRot = 0.0F;
            focusOrb.visible = false;
            sigilRing.visible = false;
            sigilRing.yScale = 1.0F;
            leftRuneHand.yScale = 0.6F;
            robeHemis.xRot = 0.45F;
        } else if (hit) {
            // Flinch: the caster breaks off, the hood snaps back and the focus
            // gutters. Short and shallow on purpose -- there is no hit-stun.
            float recoil = 1.0F + Mth.sin(age * 0.40F) * 0.10F;
            body.xRot = -0.13F * recoil;
            head.xRot -= 0.18F * recoil;
            rightArm.xRot -= 0.30F;
            leftArm.xRot -= 0.26F;
            rightArm.zRot += 0.10F;
            leftArm.zRot -= 0.10F;
            focusOrb.yScale = 0.55F;
            focusOrb.xScale = 0.55F;
            focusOrb.zScale = 0.55F;
            sigilRing.visible = false;
            sigilRing.yScale = 1.0F;
            leftRuneHand.yScale = 0.8F;
        } else if (casting) {
            float spellPulse = Mth.sin(age * 0.32F) * 0.08F;
            float channel = Mth.sin(age * 0.18F) * 0.045F;
            // Channel overlays the gait: the staff hand rises in front of the
            // chest, the free hand opens the rune circle beside it.
            rightArm.xRot = -2.15F + spellPulse;
            rightArm.zRot = -0.34F + channel;
            leftArm.xRot = -1.24F - spellPulse;
            leftArm.zRot = 0.42F - channel;
            body.xRot = 0.08F;
            head.xRot -= 0.12F;
            focusOrb.yScale = 1.0F + Math.abs(spellPulse) * 2.2F;
            focusOrb.xScale = 1.0F + Math.abs(spellPulse) * 1.4F;
            focusOrb.zScale = focusOrb.xScale;
            // The ring opens only during a channel, and closes between casts, so
            // "ring visible" is a reliable read of "a spell is coming".
            sigilRing.yScale = 1.0F + Math.abs(spellPulse) * 3.4F;
            sigilRing.yRot = age * 0.22F;
            sigilRing.xRot = .36F*Mth.cos(age*.13F);
            sigilRing.zRot = .18F*Mth.sin(age*.26F);
            body.yRot -= .16F;
            head.yRot += .11F;
            focusOrb.yRot = -age*.19F;
            sigilRing.visible = true;
            leftRuneHand.yScale = 1.0F + Math.abs(channel) * 6.0F;
            if (releasing) {
                // The frame the spell leaves: the staff hand punches out, the
                // free hand snaps shut and the ring flares past its telegraph
                // size, so a committed cast is visibly different from a wind-up.
                rightArm.xRot += 0.55F;
                leftArm.xRot += 0.40F;
                sigilRing.yScale += 1.6F;
                leftRuneHand.yScale += 0.8F;
                body.xRot += 0.05F;
            }
        } else if (recovering) {
            // Overcast: the hood tips forward and both arms hang, which is the
            // punish window the party is supposed to read.
            rightArm.xRot -= 0.34F;
            leftArm.xRot -= 0.30F;
            rightArm.zRot = 0.0F;
            leftArm.zRot = 0.0F;
            body.xRot = 0.05F;
            head.xRot += 0.10F;
            focusOrb.yScale = 1.0F;
            focusOrb.xScale = 1.0F;
            focusOrb.zScale = 1.0F;
            sigilRing.visible = false;
            sigilRing.yRot = 0.0F;
            sigilRing.yScale = 1.0F;
            leftRuneHand.yScale = 1.0F;
        } else {
            rightArm.xRot -= 0.12F;
            leftArm.xRot -= 0.12F;
            focusOrb.yScale = 1.0F;
            focusOrb.xScale = 1.0F;
            focusOrb.zScale = 1.0F;
            sigilRing.visible = false;
            sigilRing.yRot = 0.0F;
            sigilRing.yScale = 1.0F;
            leftRuneHand.yScale = 1.0F;
        }
        // The robe always trails the stride a little; it is the cheapest cue that
        // the model has weight rather than being a stick figure.
        robeHemis.xRot = -0.05F * speed * Mth.cos(walk);
        Wave7ActorAnimator.apply(root(), state, false);
    }
}
