package me.copimine.client;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import me.copimine.protocol.KaguneRingFrame;
import me.copimine.protocol.KaguneSpellFrame;
import java.util.ArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.phys.Vec3;
import me.copimine.client.mixin.ClientWorldAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.UUID;

/**
 * Dedicated renderer for the event-owned tentacle carrier displays. The
 * carrier remains a real server entity for visibility and lifecycle, while
 * the supplied Kagune mesh is rendered with its six imported pieces, UVs,
 * hierarchy, and animation clips.
 */
public final class EndRiftTentacleRenderer {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
            "copimineclient", "textures/entity/end_rift_tentacle_hd.png");
    private static final net.minecraft.client.renderer.rendertype.RenderType TENTACLE_LAYER =
            RenderTypes.entityTranslucent(TEXTURE);
    private static final EndRiftTentacleRig.RenderRig RIG = EndRiftTentacleRig.createRenderRig();
    private static final Map<UUID, FacingState> FACING_BY_ENTITY = new HashMap<>();
    private static ClientLevel candidateWorld;
    private static long candidateGameTime = Long.MIN_VALUE;
    private static List<UUID> cachedCandidateIds = List.of();

    private EndRiftTentacleRenderer() {
    }

    public static Identifier textureForVisual(String visualId) {
        return EndRiftTentacleModel.VISUAL_ID.equals(normalize(visualId)) ? TEXTURE : null;
    }

    public static EndRiftTentaclePose.TentaclePose poseFor(String visualId,
                                                            String animationId,
                                                            long elapsedTicks) {
        if (!EndRiftTentacleModel.VISUAL_ID.equals(normalize(visualId))) {
            return EndRiftTentaclePose.TentaclePose.identity();
        }
        float progress = EndRiftTentacleAnimator.normalizedProgress(animationId, elapsedTicks);
        return EndRiftTentacleAnimator.poseFor(animationId, progress, 0L);
    }

    public static EndRiftTentaclePose.TentaclePose poseForAt(String visualId,
                                                              String animationId,
                                                              long elapsedMillis,
                                                              long durationMillis,
                                                              long deterministicSeed) {
        if (!EndRiftTentacleModel.VISUAL_ID.equals(normalize(visualId))) {
            return EndRiftTentaclePose.TentaclePose.identity();
        }
        return EndRiftTentacleAnimator.poseAt(animationId, elapsedMillis, durationMillis, deterministicSeed);
    }

    /**
     * Identifies the server-side ItemDisplay that carries a tentacle. The
     * bridge visual binding is preferred when present, but the item component
     * is authoritative enough to recover from a delayed or missed bind packet.
     */
    public static boolean isTentacleCarrier(Display entity) {
        if (!(entity instanceof Display.ItemDisplay)) return false;
        if (entity.getUUID() != null
                && ClientBridgeProtocol.isEndEventEntityRenderSuppressed(entity.getUUID().toString())) return false;
        return isBridgeBound(entity) || hasTentacleMarker(entity);
    }

    private static boolean isBridgeBound(Display entity) {
        return entity != null && entity.getUUID() != null
                && EndRiftTentacleModel.VISUAL_ID.equals(
                        ClientBridgeProtocol.endEventVisualForEntity(entity.getUUID().toString()));
    }

    private static boolean hasTentacleMarker(Display entity) {
        if (!(entity instanceof Display.ItemDisplay itemDisplay)) return false;
        if (entity.getUUID() != null
                && ClientBridgeProtocol.isEndEventEntityRenderSuppressed(entity.getUUID().toString())) return false;
        ItemStack stack = itemDisplay.getItemStack();
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        CustomModelData customModelData = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        return customModelData != null
                && EndRiftTentacleModel.isServerCustomModelData(
                        EndRiftItemModelData.firstFloatAsExactInteger(customModelData));
    }

    /** Whether the vanilla carrier is safe to hide for this entity. */
    public static boolean isCustomRenderEligible(Display entity) {
        if (entity == null || entity.getUUID() == null || !isTentacleCarrier(entity)) return false;
        return candidateEntityIds(Minecraft.getInstance().level).contains(entity.getUUID());
    }

    /** Draw all visible event tentacle carriers in one bounded world pass. */
    public static void render(LevelRenderContext context) {
        Minecraft client = Minecraft.getInstance();
        if (context == null || client.level == null) return;
        ClientLevel world = client.level;
        Camera camera = client.gameRenderer.mainCamera();
        if (camera == null || !camera.isInitialized()) return;
        Vec3 cameraPos = camera.position();
        float tickDelta = context.levelState().worldPartialTicks;
        long nowMillis = System.currentTimeMillis();
        List<UUID> candidateIds = candidateEntityIds(world);
        FACING_BY_ENTITY.keySet().retainAll(candidateIds);
        if (candidateIds.isEmpty()) return;
        submitConstructEffects(context, world, cameraPos, tickDelta, candidateIds);
        submitRingSeams(context, world, cameraPos, tickDelta, candidateIds);
        EndRiftRenderSubmission.submit(context, cameraPos, TENTACLE_LAYER, (matrices, buffer) -> {
            for (UUID entityUuid : candidateIds) {
                Entity entity = ((ClientWorldAccessor) world).copimine$getEntities().get(entityUuid);
                if (!(entity instanceof Display.ItemDisplay display)
                        || entity.isRemoved() || entity.getUUID() == null || !isTentacleCarrier(display)) continue;
                if (componentMarker(display) == EndRiftTentacleAnimator.SWEEP_MARKER) {
                    renderSweep(matrices, buffer, display, tickDelta, world);
                    continue;
                }
                if (componentMarker(display) == KaguneSpellFrame.MARKER) {
                    KaguneSpellFrame frame = spellFrame(display);
                    if (frame != null) renderSpell(matrices, buffer, display, frame, tickDelta, world);
                    continue;
                }
                if (isRingCarrier(display)) {
                    KaguneRingFrame frame = ringFrame(display);
                    if (frame != null) renderRing(matrices, buffer, display, frame, tickDelta);
                    continue;
                }
                String uuid = entityUuid.toString();
                EndRiftTentaclePose.TentaclePose pose = ClientBridgeProtocol.endEventTentaclePoseAt(uuid, nowMillis);
                if (pose == null) {
                    String fallbackAnimation = ClientBridgeProtocol.endEventAnimationForEntity(uuid);
                    pose = poseForAt(EndRiftTentacleModel.VISUAL_ID,
                            fallbackAnimation == null || fallbackAnimation.isBlank() ? "READY" : fallbackAnimation,
                            nowMillis, 0L,
                            EndRiftTentacleAnimator.stableSeed(uuid));
                }
                if (pose == null || !pose.isFinite()) continue;
                Vec3 position = entity.getPosition(tickDelta);
                if (position == null || !finite(position)) continue;
                String animation = ClientBridgeProtocol.endEventAnimationForEntity(uuid);
                boolean hurtFlash = showsHurtFlash(animation)
                        || ClientBridgeProtocol.endEventState().tentacleHurtFlashAt(uuid, nowMillis);
                matrices.pushPose();
                matrices.translate(position.x, position.y, position.z);
                String role = ClientBridgeProtocol.endEventState().tentacleRoleForEntity(uuid);
                boolean permanent = EndRiftTentacleWorldScalePolicy.isPermanentDefender(role);
                float yaw = (float) Math.toRadians(permanent ? -entity.getYRot(tickDelta) : -entity.getYRot());
                if ("TEMPORARY".equals(role)) {
                    Entity target = targetEntity(world, uuid);
                    Vec3 targetPosition = target == null ? null : target.getPosition(tickDelta);
                    yaw = facingYaw(entityUuid, animation, position, targetPosition, nowMillis);
                }
                matrices.rotate(Axis.YP, yaw);
                if (permanent) {
                    matrices.rotate(Axis.XP, (float) Math.toRadians(entity.getXRot(tickDelta)));
                }
                matrices.scale(EndRiftTentacleWorldScalePolicy.widthScaleForRole(pose.rigScale(), role),
                        EndRiftTentacleWorldScalePolicy.lengthScaleForRole(pose.rigScale(), role),
                        EndRiftTentacleWorldScalePolicy.widthScaleForRole(pose.rigScale(), role));
                int packedLight = net.minecraft.util.LightCoordsUtil.getLightCoords(world, entity.blockPosition());
                RIG.render(matrices, buffer, pose, packedLight,
                        OverlayTexture.pack(0.0F, hurtFlash), tintForRole(
                                ClientBridgeProtocol.endEventState().tentacleRoleForEntity(uuid), hurtFlash), permanent);
                matrices.popPose();
            }
        });
    }

    private record ConstructEffect(KaguneSpellFrame frame, Vec3 origin, int plates) {}

    private static void submitConstructEffects(LevelRenderContext context, ClientLevel world,
                                               Vec3 camera, float partialTick, List<UUID> candidates) {
        List<ConstructEffect> effects = new ArrayList<>();
        var entities = ((ClientWorldAccessor) world).copimine$getEntities();
        for (UUID id : candidates) {
            if (!(entities.get(id) instanceof Display.ItemDisplay display) || display.isRemoved()
                    || componentMarker(display) != KaguneSpellFrame.MARKER) continue;
            KaguneSpellFrame frame = spellFrame(display);
            Vec3 origin = display.getPosition(partialTick);
            if (frame == null || !finite(origin) || origin.distanceToSqr(camera) > 64D * 64D) continue;
            effects.add(new ConstructEffect(frame, origin, origin.distanceToSqr(camera) < 28D * 28D ? 8 : 4));
        }
        if (effects.isEmpty()) return;
        submitConstructLayer(context, camera, partialTick, effects, false);
        submitConstructLayer(context, camera, partialTick, effects, true);
    }

    private static void submitConstructLayer(LevelRenderContext context, Vec3 camera, float partialTick,
                                              List<ConstructEffect> effects, boolean energy) {
        var layer = energy ? SpellVisualRenderer.layer() : LastSealSpellEffects.MATERIAL_LAYER;
        EndRiftRenderSubmission.submit(context, camera, layer, (matrices, vertices) -> {
            for (ConstructEffect effect : effects) {
                KaguneSpellFrame frame = effect.frame();
                double progress = frame.previousProgress() + (frame.progress() - frame.previousProgress())
                        * Math.max(0F, Math.min(1F, partialTick));
                matrices.pushPose();
                matrices.translate(effect.origin().x, effect.origin().y, effect.origin().z);
                if (energy) LastSealSpellEffects.energy(matrices, vertices, frame, progress, effect.plates());
                else LastSealSpellEffects.render(matrices, vertices, frame, progress, effect.plates());
                matrices.popPose();
            }
        });
    }

    private static int componentMarker(Display.ItemDisplay display) {
        CustomModelData data = display.getItemStack().get(DataComponents.CUSTOM_MODEL_DATA);
        Float marker = data == null ? null : data.getFloat(1);
        return marker != null && Float.isFinite(marker) && marker == Math.rint(marker) ? marker.intValue() : -1;
    }

    private static KaguneSpellFrame spellFrame(Display.ItemDisplay display) {
        CustomModelData data = display.getItemStack().get(DataComponents.CUSTOM_MODEL_DATA);
        Float count = data == null ? null : data.getFloat(7);
        if (count == null || !Float.isFinite(count) || count < 1 || count > 5 || count != Math.rint(count)) return null;
        List<Float> values = new ArrayList<>();
        for (int i = 0; i < 8 + count.intValue() * 3; i++) {
            Float value = data.getFloat(i); if (value == null) return null; values.add(value);
        }
        return KaguneSpellFrame.decode(values);
    }

    /** One submission and original skin/rig; server and renderer use the same root kinematics. */
    private static void renderSpell(PoseStack matrices, VertexConsumer vertices, Display.ItemDisplay display,
                                    KaguneSpellFrame frame, float partialTick, ClientLevel world) {
        if (frame.stage() == KaguneSpellFrame.WARNING) return;
        Vec3 origin = display.getPosition(partialTick); if (!finite(origin)) return;
        double p = frame.previousProgress() + (frame.progress() - frame.previousProgress())
                * Math.max(0F, Math.min(1F, partialTick));
        double rise = frame.rise(p); if (rise <= 0D) return;
        // Procedural spell animation preserves every original bone, pivot and UV.
        // Tilt the continuous rig as one articulated spear; never detach its pieces.
        var pose = EndRiftTentacleAnimator.spellPose(frame,(float)p);
        int light = net.minecraft.util.LightCoordsUtil.getLightCoords(world, display.blockPosition());
        float width = EndRiftTentacleWorldScalePolicy.rendererScaleForRig((float) frame.scale());
        float height = EndRiftTentacleWorldScalePolicy.rendererLengthScaleForRig((float) frame.scale());
        for (var point : frame.points()) {
            matrices.pushPose();
            matrices.translate(origin.x + point.x(), origin.y + point.y() - frame.height() * (1D - rise), origin.z + point.z());
            matrices.rotate(Axis.YP, (float) (Math.PI / 2D - frame.heading()));
            matrices.rotate(Axis.XP, (float) frame.pitch(p));
            matrices.scale(width, height, width);
            RIG.render(matrices, vertices, pose, light, OverlayTexture.NO_OVERLAY,
                    frame.kind() == KaguneSpellFrame.STAB ? 0xFFE0BCFF : 0xFFB8A7DC);
            matrices.popPose();
        }
    }

    /** Paper publishes only the sweep clock; this rebuilds the identical bend locally. */
    private static void renderSweep(PoseStack matrices, VertexConsumer vertices,
                                    Display.ItemDisplay display, float partialTick, ClientLevel world) {
        CustomModelData data = display.getItemStack().get(DataComponents.CUSTOM_MODEL_DATA);
        if (data == null) return;
        Float heading = data.getFloat(2), previous = data.getFloat(3), current = data.getFloat(4);
        if (heading == null || previous == null || current == null || !Float.isFinite(heading)
                || !Float.isFinite(previous) || !Float.isFinite(current)
                || previous < 0F || current < previous
                || current > EndRiftTentacleAnimator.SWEEP_DURATION) return;
        double age = previous + (current - previous) * Math.max(0F, Math.min(1F, partialTick));
        Vec3 origin = display.getPosition(partialTick);
        if (!finite(origin)) return;
        long seed=EndRiftTentacleAnimator.stableSeed(display.getUUID().toString());
        var pose = EndRiftTentacleAnimator.sweepPose(age,seed);
        int light = net.minecraft.util.LightCoordsUtil.getLightCoords(world, display.blockPosition());
        float width = EndRiftTentacleWorldScalePolicy.widthScaleForRole(pose.rigScale(), "PERMANENT");
        float height = EndRiftTentacleWorldScalePolicy.lengthScaleForRole(pose.rigScale(), "PERMANENT");
        matrices.pushPose();
        matrices.translate(origin.x, origin.y, origin.z);
        matrices.rotate(Axis.YP, (float) Math.toRadians(-EndRiftTentacleAnimator.sweepYaw(heading, age, seed)));
        matrices.rotate(Axis.XP, (float) Math.toRadians(EndRiftTentacleAnimator.sweepPitch(age)));
        matrices.scale(width, height, width);
        boolean contact = age>=EndRiftTentacleAnimator.SWEEP_WARNING
                && age<EndRiftTentacleAnimator.SWEEP_WARNING+EndRiftTentacleAnimator.SWEEP_ACTIVE;
        int tint=EndRiftTentacleAnimator.sweepHand(seed)>0 ? 0xFFFF9985 : 0xFFA6DBFF;
        RIG.render(matrices, vertices, pose, contact ? 0xf000f0 : light, OverlayTexture.NO_OVERLAY,
                contact ? tint : 0xFFFFFFFF, true);
        matrices.popPose();
    }

    private static boolean isRingCarrier(Display.ItemDisplay display) {
        CustomModelData data = display.getItemStack().get(DataComponents.CUSTOM_MODEL_DATA);
        Float marker = data == null ? null : data.getFloat(1);
        return marker != null && marker == KaguneRingFrame.MARKER;
    }

    private static KaguneRingFrame ringFrame(Display.ItemDisplay display) {
        CustomModelData data = display.getItemStack().get(DataComponents.CUSTOM_MODEL_DATA);
        Float count = data == null ? null : data.getFloat(8);
        if (count == null || !Float.isFinite(count) || count < 2 || count > 7 || count != Math.rint(count)) return null;
        List<Float> values = new ArrayList<>(9 + count.intValue());
        for (int i = 0; i < 9 + count.intValue(); i++) {
            Float value = data.getFloat(i);
            if (value == null) return null;
            values.add(value);
        }
        return KaguneRingFrame.decode(values);
    }

    private static void submitRingSeams(LevelRenderContext context, ClientLevel world, Vec3 camera,
                                        float partialTick, List<UUID> candidates) {
        var entities = ((ClientWorldAccessor) world).copimine$getEntities();
        for (UUID id : candidates) {
            if (!(entities.get(id) instanceof Display.ItemDisplay display) || display.isRemoved()
                    || !isRingCarrier(display)) continue;
            KaguneRingFrame frame = ringFrame(display);
            Vec3 origin = display.getPosition(partialTick);
            if (frame == null || !finite(origin)
                    || Math.abs(Math.hypot(origin.x - camera.x, origin.z - camera.z) - frame.radius()) > 44D) continue;
            EndRiftRenderSubmission.submit(context, camera, SpellVisualRenderer.layer(), (matrices, buffer) -> {
                var section = SpellVisualRenderer.profile(SpellVisualGeometry.Quality.REDUCED, false);
                int count = frame.instances();
                // Keep the particle accents on the stable base stems as new model stems emerge.
                int stride = 2;
                double radius = frame.previousRadius() + (frame.radius() - frame.previousRadius()) * partialTick;
                double rise = frame.renderRise(partialTick);
                for (int i = 0; i < Math.min(count, 48); i += stride) {
                    if (!frame.drawsInstance(i, radius)) continue;
                    double accentRise = rise * frame.stemRise(i, radius);
                    if (accentRise <= .02D) continue;
                    double angle = frame.direction(i);
                    double x = Math.cos(angle), z = Math.sin(angle);
                    Vec3 root = origin.add(x * radius, .07D, z * radius);
                    double height = .12D + .96D * accentRise;
                    int alpha = (int) (189 * accentRise);
                    Vec3[] centers = {root.add(-x * .34D, 0, -z * .34D),
                            root, root.add(x * .15D, height * .52D, z * .15D),
                            root.add(-x * .21D, height, -z * .21D)};
                    boolean inward = frame.previousRadius()>frame.radius();
                    int[] colors = inward
                            ? new int[]{alpha << 24 | 0x951845, alpha << 24 | 0xffac68,
                                    alpha << 24 | 0xff385d, 0x00ffe5b8}
                            : new int[]{alpha << 24 | 0x4a2378, alpha << 24 | 0xcb83ff,
                                    alpha << 24 | 0x8e3ee0, 0x00dfc8ff};
                    SpellVisualRenderer.tube(buffer, matrices.last(), centers,
                            List.of(.035F, .08F, .045F, .01F), colors, section);
                    if (frame.stage() != KaguneRingFrame.TRAVEL || (i / stride) % 3 != 0) continue;
                    // Curved trailing spines stay behind the solid front and out of its gaps.
                    if (inward) { x = -x; z = -z; }
                    Vec3[] wake = {root.add(-x * 1.12D, .025D, -z * 1.12D),
                            root.add(-x * .67D - z * .13D, .13D, -z * .67D + x * .13D),
                            root.add(-x * .3D - z * .23D, .42D, -z * .3D + x * .23D),
                            root.add(0, .66D, 0)};
                    int[] wakeColors = inward ? new int[]{0x0067152c,0x699d1636,0xc8ff6951,0x20ffe398}
                            : new int[]{0x00432163, 0x694872ec, 0xc88c54f5, 0x20dcaaff};
                    SpellVisualRenderer.tube(buffer, matrices.last(), wake,
                            List.of(.018F, .066F, .085F, .02F), wakeColors, section);
                }
            });
        }
    }

    /** All repeated rigs share one geometry submission, skin and sampled pose. */
    private static void renderRing(PoseStack matrices, VertexConsumer vertices, Display.ItemDisplay display,
                                   KaguneRingFrame frame, float partialTick) {
        double renderRise=frame.renderRise(partialTick);
        if (renderRise <= 0D) return;
        Vec3 origin = display.getPosition(partialTick);
        if (!finite(origin)) return;
        float width = EndRiftTentacleWorldScalePolicy.rendererScaleForRig((float) KaguneRingFrame.RIG_SCALE);
        float height = EndRiftTentacleWorldScalePolicy.rendererLengthScaleForRig((float) KaguneRingFrame.RIG_SCALE);
        double radius = frame.previousRadius() + (frame.radius() - frame.previousRadius()) * Math.max(0F, Math.min(1F, partialTick));
        // The stems emerge from the rift. Sampling the carrier's dark floor
        // block lit every instance as if it were buried in that same block.
        int light = 0x00F000F0;
        int count = frame.instances();
        for (int i = 0; i < count; i++) {
            if (!frame.drawsInstance(i, radius)) continue;
            int angleIndex = frame.angularPhaseIndex(i);
            double phaseRise = frame.stage() == KaguneRingFrame.TRAVEL ? 1D
                    : EndRiftTentacleAnimator.ringInstanceRise(
                            angleIndex, KaguneRingFrame.MAX_INSTANCES, frame.stage(), renderRise, frame.strike());
            double instanceRise = frame.stemRise(i, radius) * phaseRise;
            if (instanceRise <= 0.02D) continue;
            var pose = EndRiftTentacleAnimator.ringPose(frame, angleIndex, KaguneRingFrame.MAX_INSTANCES);
            double angle = frame.direction(i);
            matrices.pushPose();
            matrices.translate(origin.x + Math.cos(angle) * radius,
                    origin.y-KaguneRingFrame.HEIGHT*(1D-instanceRise), origin.z + Math.sin(angle) * radius);
            matrices.rotate(Axis.YP, (float) (-angle + Math.PI / 2D));
            matrices.scale(width, height, width);
            RIG.render(matrices, vertices, pose, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            matrices.popPose();
        }
    }

    private static List<UUID> candidateEntityIds(ClientLevel world) {
        if (world == null) {
            candidateWorld = null;
            candidateGameTime = Long.MIN_VALUE;
            cachedCandidateIds = List.of();
            return cachedCandidateIds;
        }
        long gameTime = world.getGameTime();
        if (candidateWorld == world && candidateGameTime == gameTime) return cachedCandidateIds;

        LinkedHashSet<UUID> ids = new LinkedHashSet<>(EndRiftTentacleCandidatePolicy.MAX_CANDIDATES);
        var entityLookup = ((ClientWorldAccessor) world).copimine$getEntities();
        for (String uuidValue : ClientBridgeProtocol.endEventVisualEntityIds()) {
            if (EndRiftTentacleCandidatePolicy.isFull(ids)) break;
            try {
                UUID uuid = UUID.fromString(uuidValue);
                Entity entity = entityLookup.get(uuid);
                if (entity instanceof Display.ItemDisplay display && !entity.isRemoved()) {
                    EndRiftTentacleCandidatePolicy.admit(ids, uuid,
                            isBridgeBound(display), hasTentacleMarker(display));
                }
            } catch (IllegalArgumentException ignored) {
                // A malformed bridge entry must not prevent the item scan.
            }
        }
        if (!EndRiftTentacleCandidatePolicy.isFull(ids)) {
            int inspectedCount = 0;
            for (Entity entity : world.entitiesForRendering()) {
                if (!EndRiftTentacleCandidatePolicy.canInspectEntity(inspectedCount)) break;
                inspectedCount++;
                if (!(entity instanceof Display.ItemDisplay display)
                        || entity.isRemoved() || entity.getUUID() == null) continue;
                boolean bridgeBound = isBridgeBound(display);
                boolean markerPresent = hasTentacleMarker(display);
                if (EndRiftTentacleCandidatePolicy.admit(ids, entity.getUUID(), bridgeBound, markerPresent)
                        && EndRiftTentacleCandidatePolicy.isFull(ids)) {
                    break;
                }
            }
        }
        candidateWorld = world;
        candidateGameTime = gameTime;
        cachedCandidateIds = EndRiftTentacleCandidatePolicy.snapshot(ids);
        return cachedCandidateIds;
    }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    private static Entity targetEntity(ClientLevel world, String tentacleUuid) {
        String targetUuid = ClientBridgeProtocol.endEventTentacleTargetForEntity(tentacleUuid);
        if (targetUuid == null || targetUuid.isBlank() || world == null) {
            return null;
        }
        try {
            Entity target = ((ClientWorldAccessor) world)
                    .copimine$getEntities().get(UUID.fromString(targetUuid));
            return target instanceof Entity candidate && !candidate.isRemoved() ? candidate : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    static float targetYaw(Vec3 origin, Vec3 target) {
        if (origin == null || target == null || !finite(origin) || !finite(target)) {
            return 0.0F;
        }
        return (float) Math.atan2(target.x - origin.x, target.z - origin.z);
    }

    static int tintForRole(String role, boolean hurt) {
        if (hurt) return 0xFFFF6868;
        return switch (role == null ? "" : role) {
            case "UNDER_PLAYER" -> 0xFFFFA080;
            case "TEMPORARY" -> 0xFFD0B0FF;
            case "SMALL" -> 0xFFA0D8FF;
            default -> 0xFFFFFFFF;
        };
    }

    static boolean showsHurtFlash(String animation) {
        return "HIT_RECOVERY".equalsIgnoreCase(normalize(animation));
    }

    private static float facingYaw(UUID entityUuid, String animation, Vec3 origin,
                                   Vec3 target, long nowMillis) {
        FacingState previous = FACING_BY_ENTITY.get(entityUuid);
        float currentYaw = previous == null ? 0.0F : previous.yaw();
        long elapsedMillis = previous == null ? 0L : Math.max(0L, nowMillis - previous.updatedAtMillis());
        if (EndRiftTentacleFacingPolicy.tracksTarget(animation)
                && target != null && finite(origin) && finite(target)) {
            float targetYaw = targetYaw(origin, target);
            currentYaw = previous == null ? targetYaw
                    : EndRiftTentacleFacingPolicy.advanceYaw(currentYaw, targetYaw, elapsedMillis);
        }
        FACING_BY_ENTITY.put(entityUuid, new FacingState(currentYaw, nowMillis));
        return currentYaw;
    }

    private record FacingState(float yaw, long updatedAtMillis) {
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
