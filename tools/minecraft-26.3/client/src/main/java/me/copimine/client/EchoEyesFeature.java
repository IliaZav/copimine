package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * The two presentation marks that make a copy read as the owner, drained.
 *
 * <p>ECHO-003 and the user's requirement are the same thing: the copy wears the
 * owner's real skin, that skin is darkened, and the eyes stay bright. The user
 * additionally asked for violet eyes, so the emissive eye layer is tinted violet
 * instead of drawn at full white.</p>
 *
 * <p>Both presentation marks are still rendered, but by different owners: the
 * base player pass multiplies the skin by
 * {@link EchoVanillaRenderer#ECHO_BODY_TINT}, and this layer adds only the
 * emissive eye islands. Submitting a second darkened body here would double the
 * skin submission and cover the copy's equipment, so it does not.</p>
 */
public final class EchoEyesFeature extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final Identifier EYES = Identifier.fromNamespaceAndPath(
            "copimine", "textures/entity/end_event_echo_eyes.png");
    /** One shared eye layer: rebuilding it per copy per frame splits submissions. */
    private static final RenderType EYE_LAYER = RenderTypes.eyes(EYES);

    /** Violet eye glow. Bright enough to read at night, still clearly not white. */
    static final int ECHO_EYE_TINT = 0xFFB27CFF;

    public EchoEyesFeature(RenderLayerParent<AvatarRenderState, PlayerModel> context) {
        super(context);
    }

    @Override
    public void submit(PoseStack matrices, SubmitNodeCollector collector, int light,
                       AvatarRenderState state, float bodyYaw, float headPitch) {
        if (!(state instanceof EndRiftRenderStateAccess bound) || !bound.copimine$isEcho()) return;
        // A freshly materialised copy keeps its eyes dark for a moment and then
        // lights them up, so it arrives looking like a player before it stares.
        // The drain is not part of that ramp: the base player pass already
        // multiplies the skin by EchoVanillaRenderer.ECHO_BODY_TINT, so this
        // layer adds only the eye islands and never a second body submission.
        float glow = bound.copimine$echoEyeGlow();
        if (!EchoEyePassPlan.eyesVisible(glow)) return;
        int eyeTint = (Math.round(255.0F * Math.min(1.0F, glow)) << 24)
                | (ECHO_EYE_TINT & 0x00FFFFFF);
        collector.submitModel(getParentModel(), state, matrices, EYE_LAYER,
                0x00f000f0, OverlayTexture.NO_OVERLAY, eyeTint);
    }
}
