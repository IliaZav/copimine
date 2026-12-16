package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.EndermanRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.List;
import java.util.Set;

/** Renders local-only grey Enderman phantoms while the local player is marked in Wave 2. */
public final class WaveTwoPhantomRenderer {
    private static final Identifier TEXTURE = EndEventTextureCatalog.textureForVisual("END_RIFT_ENDERMAN_V1");
    private static final Identifier SCREAM_TEXTURE = Identifier.fromNamespaceAndPath(
            "copimineclient", "textures/entity/end_rift_user_enderman_scream.png");
    private static final net.minecraft.client.renderer.rendertype.RenderType PHANTOM_LAYER =
            RenderTypes.entityTranslucent(TEXTURE);
    private static final net.minecraft.client.renderer.rendertype.RenderType SCREAM_LAYER =
            RenderTypes.entityTranslucent(SCREAM_TEXTURE);
    private static final int PHANTOM_TINT = 0x99B0B0B0;
    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final int MAX_RENDER_DISTANCE_SQUARED = 128 * 128;

    private static final RiftEventEndermanModel MODEL = createModel();
    private static final EndermanRenderState MODEL_STATE = stationaryModelState();
    private static ClientLevel currentWorld;
    private static String presentationKey = "";
    private static long lastAge;
    private static long nextAppearanceSoundMillis;
    private static int lastVisibleCount;
    private static int firstObserverIndex;

    private WaveTwoPhantomRenderer() { }

    /** Draws translucent phantoms without creating or registering any entity. */
    public static void render(LevelRenderContext context) {
        Minecraft client = Minecraft.getInstance();
        if (context == null || client.level == null || client.player == null
                || client.player.isDeadOrDying()) {
            clear();
            return;
        }

        ClientLevel world = client.level;
        if (currentWorld != world) {
            clearActivationPresentation();
            currentWorld = world;
        }

        EndEventPlayerVisualManager manager = ClientBridgeProtocol.endEventPlayerVisuals();
        if (manager == null) {
            clearActivationPresentation();
            return;
        }
        long nowMillis = System.currentTimeMillis();
        String dimension = world.dimension().identifier().getPath();
        EndEventPlayerVisualManager.VisualState visual = manager.visualState(dimension, nowMillis);
        if (visual == null || visual.kind() != EndEventPlayerVisualManager.Kind.HUNT) {
            clearActivationPresentation();
            return;
        }

        WaveTwoPhantomLayoutManager layoutManager = ClientBridgeProtocol.waveTwoPhantomLayouts();
        int layoutCycle = layoutManager.cycle(dimension, manager.eventId(), manager.generation());
        if (layoutCycle < 1 || !layoutManager.isComplete(
                dimension, manager.eventId(), manager.generation(), layoutCycle)) {
            return;
        }
        List<WaveTwoPhantomLayoutManager.Phantom> phantoms = layoutManager.layout(
                dimension, manager.eventId(), manager.generation(), layoutCycle);

        float tickDelta = context.levelState().worldPartialTicks;
        Vec3 playerPosition = client.player.getPosition(tickDelta);

        WaveTwoPhantomActivationManager activationManager = ClientBridgeProtocol.waveTwoPhantomActivations();
        WaveTwoPhantomActivationManager.Activation activation = activationManager.active(dimension, nowMillis);
        int activationIndex = -1;
        if (activation != null && activation.eventId().equals(manager.eventId())
                && activation.generation() == manager.generation()
                && activation.cycle() == layoutCycle
                && activation.acceptedAtMillis() >= visual.startedAtMillis()) {
            for (int index = 0; index < phantoms.size(); index++) {
                WaveTwoPhantomLayoutManager.Phantom phantom = phantoms.get(index);
                if (phantom.id().equals(activation.phantomId())
                        && phantom.position().equals(activation.position())) {
                    activationIndex = index;
                    break;
                }
            }
        } else if (activation != null) {
            activationManager.clearPresentation();
        }
        if (activationIndex < 0) activation = null;
        int selectedActivationIndex = activationIndex;
        Set<String> materializedPhantomIds = activationManager.usedPhantomIds(
                dimension, manager.eventId(), manager.generation(), layoutCycle);

        var camera = client.gameRenderer.mainCamera();
        if (camera == null || !camera.isInitialized()) return;
        Vec3 cameraPosition = camera.position();
        var forward = camera.forwardVector();
        Vec3 cameraForward = new Vec3(forward.x(), forward.y(), forward.z());
        WaveTwoPhantomLayout.Position target = new WaveTwoPhantomLayout.Position(
                playerPosition.x, playerPosition.y + client.player.getBbHeight() * 0.82D,
                playerPosition.z);
        long age = Math.max(0L, nowMillis - visual.startedAtMillis());
        String key = manager.eventId() + '|' + manager.generation() + '|' + layoutCycle;
        int visibleCount = WaveTwoCinematicTimeline.visibleCount(age, phantoms.size());
        boolean fresh = !key.equals(presentationKey);
        if (fresh) {
            presentationKey = key;
            firstObserverIndex = openingObserver(phantoms, target, client.player.getYRot());
            nextAppearanceSoundMillis = nowMillis;
            lastAge = age;
            lastVisibleCount = visibleCount;
        }
        // Private cinematic sounds follow only this living marked viewer. The server owns
        // materialization warnings; these cues never repeat that combat scream.
        if (!fresh && lastAge < WaveTwoCinematicTimeline.GAZE_START_MILLIS
                && age >= WaveTwoCinematicTimeline.GAZE_START_MILLIS
                && age < WaveTwoCinematicTimeline.EYES_DARKEN_MILLIS && !phantoms.isEmpty()) {
            var witness = phantoms.get(firstObserverIndex).position();
            world.playLocalSound(witness.x(), witness.y() + 2D, witness.z(),
                    SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, .62F, .78F, false);
        }
        if (!fresh && WaveTwoCinematicTimeline.screamCue(lastAge, age) && !phantoms.isEmpty()) {
            var position = phantoms.get(firstObserverIndex).position();
            world.playLocalSound(position.x(), position.y() + 2.0D, position.z(),
                    SoundEvents.ENDERMAN_SCREAM, SoundSource.HOSTILE, 0.65F, 0.85F, false);
        }
        if (!fresh && age < WaveTwoCinematicTimeline.INTRO_MILLIS && nowMillis >= nextAppearanceSoundMillis) {
            for (int index = WaveTwoCinematicTimeline.firstAudibleAppearance(lastVisibleCount, visibleCount);
                    index < visibleCount; index++) {
                var phantom = phantoms.get(index);
                if (materializedPhantomIds.contains(phantom.id())) continue;
                var position = phantom.position();
                world.playLocalSound(position.x(), position.y() + 1.5D, position.z(),
                        net.minecraft.sounds.SoundEvent.createVariableRangeEvent(
                                net.minecraft.resources.Identifier.fromNamespaceAndPath("copimineclient", "score/phantom")),
                        SoundSource.HOSTILE, 0.38F,
                        0.9F + (index % 5) * 0.04F, false);
                nextAppearanceSoundMillis = nowMillis + 300L;
                break;
            }
        }
        lastVisibleCount = visibleCount;
        lastAge = age;
        final int openingIndex = firstObserverIndex;
        final boolean opening = WaveTwoCinematicTimeline.firstObserverVisible(age);
        final boolean scream = WaveTwoCinematicTimeline.screaming(age);
        EndRiftRenderSubmission.submit(context, cameraPosition,
                scream ? SCREAM_LAYER : PHANTOM_LAYER, (matrices, buffer) -> {
                    for (int index = 0; index < phantoms.size(); index++) {
                        WaveTwoPhantomLayoutManager.Phantom phantom = phantoms.get(index);
                        if (opening ? index != openingIndex : index >= visibleCount) continue;
                        if (isRetiredPhantom(index, selectedActivationIndex, phantom.id(),
                                materializedPhantomIds)) continue;
                        WaveTwoPhantomLayout.Position position = phantom.position();
                        double dx = position.x() - cameraPosition.x;
                        double dy = position.y() + 1.5D - cameraPosition.y;
                        double dz = position.z() - cameraPosition.z;
                        if (dx * dx + dy * dy + dz * dz > MAX_RENDER_DISTANCE_SQUARED
                                || dx * cameraForward.x + dy * cameraForward.y + dz * cameraForward.z < -3D) continue;
                        WaveTwoPhantomLayout.LookPose lookPose = WaveTwoPhantomLayout.lookAt(position, target);
                        applyHeadLook(MODEL_STATE, lookPose);
                        double distance = Math.hypot(target.x() - position.x(), target.z() - position.z());
                        MODEL_STATE.xRot = (float) Math.clamp(Math.toDegrees(
                                Math.atan2(position.y() + 2.65D - target.y(), distance)), -55D, 55D);
                        matrices.pushPose();
                        // Match LivingEntityRenderer's feet-anchored model transform:
                        // Rotate the body in world space; model yRot is bounded relative head yaw.
                        matrices.translate(position.x(), position.y() + 1.501D, position.z());
                        matrices.rotateDegrees(Axis.YP, 180.0F - lookPose.bodyYawDegrees());
                        matrices.scale(-1.0F, -1.0F, 1.0F);
                        MODEL_STATE.isCreepy = index == selectedActivationIndex;
                        if (scream) MODEL.setupWaveTwoScream(MODEL_STATE, age);
                        else if (opening) MODEL.setupWaveTwoOpening(MODEL_STATE, age);
                        else if (age < WaveTwoCinematicTimeline.INTRO_MILLIS) MODEL.setupCouncil(MODEL_STATE, age, index);
                        else MODEL.setupAnim(MODEL_STATE);
                        MODEL.renderToBuffer(matrices, buffer, FULL_BRIGHT,
                                OverlayTexture.NO_OVERLAY, PHANTOM_TINT);
                        matrices.popPose();
                    }
                    MODEL_STATE.isCreepy = false;
                });
    }

    /** Select only from server-validated safe positions, favouring the near forward field. */
    private static int openingObserver(List<WaveTwoPhantomLayoutManager.Phantom> phantoms,
                                       WaveTwoPhantomLayout.Position viewer, float viewerYaw) {
        double forwardX = -Math.sin(Math.toRadians(viewerYaw));
        double forwardZ = Math.cos(Math.toRadians(viewerYaw));
        int best = 0;
        double bestScore = Double.POSITIVE_INFINITY;
        for (int index = 0; index < phantoms.size(); index++) {
            var position = phantoms.get(index).position();
            double dx = position.x() - viewer.x(), dz = position.z() - viewer.z();
            double distance = Math.hypot(dx, dz);
            double dot = distance < 0.001 ? -1 : (dx * forwardX + dz * forwardZ) / distance;
            double score = distance + (1.0 - dot) * 24.0;
            if (score < bestScore) { best = index; bestScore = score; }
        }
        return best;
    }

    /** A materialized phantom is replaced by its real entity, except during its own warning. */
    static boolean isRetiredPhantom(int index, int selectedActivationIndex, String phantomId,
                                    Set<String> materializedPhantomIds) {
        return index != selectedActivationIndex && materializedPhantomIds.contains(phantomId);
    }

    static void applyHeadLook(EndermanRenderState state, WaveTwoPhantomLayout.LookPose lookPose) {
        state.yRot = lookPose.headYawDegrees();
        state.xRot = 0.0F;
    }

    private static RiftEventEndermanModel createModel() {
        return new RiftEventEndermanModel(
                RiftEventEndermanModel.getTexturedModelData(
                        RiftEventEndermanModel.Variant.ORDINARY).bakeRoot(),
                RiftEventEndermanModel.Variant.ORDINARY);
    }

    private static EndermanRenderState stationaryModelState() {
        EndermanRenderState state = new EndermanRenderState();
        state.ageInTicks = 0.0F;
        state.isCreepy = false;
        state.walkAnimationPos = 0.0F;
        state.walkAnimationSpeed = 0.0F;
        return state;
    }

    private static void clear() {
        clearActivationPresentation();
        currentWorld = null;
    }

    private static void clearActivationPresentation() {
        presentationKey = "";
        ClientBridgeProtocol.waveTwoPhantomActivations().clearPresentation();
        ClientBridgeProtocol.waveTwoPhantomLayouts().clearPresentation();
    }
}
