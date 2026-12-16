package me.copimine.client;

import me.copimine.client.mixin.ClientWorldAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.phys.Vec3;
import java.util.LinkedHashSet;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Set;
import java.util.UUID;

/** Client mesh for the server-positioned Last Seal shield ItemDisplays. */
public final class EndRiftGuardianShieldRenderer {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
            "copimineclient", "textures/entity/end_rift_guardian_shield_hd.png");
    private static final net.minecraft.client.renderer.rendertype.RenderType SHIELD_LAYER =
            RenderTypes.entityTranslucent(TEXTURE);
    private static final int FULL_BRIGHT_LIGHT = 0x00F000F0;
    private static final float MODEL_UNITS_PER_BLOCK = 16.0F;
    private static final float HALF_DEPTH_PIXELS = 1.5F;
    private static final ShellVertex[] CLOSE_SHELL = buildShell(10, 6);
    private static final ShellVertex[] DISTANT_SHELL = buildShell(6, 4);

    private record ShellVertex(Vec3 point, Vec3 normal, int color, float u, float v) { }
    private static java.lang.ref.WeakReference<ClientLevel> candidateWorld;
    private static long candidateGameTime = Long.MIN_VALUE;
    private static Set<UUID> cachedCandidateIds = new LinkedHashSet<>();

    private EndRiftGuardianShieldRenderer() {
    }

    public static boolean isShieldCarrier(Display entity) {
        if (!(entity instanceof Display.ItemDisplay itemDisplay)) {
            return false;
        }
        if (isBridgeBound(entity)) return true;
        return hasShieldMarker(itemDisplay);
    }

    private static boolean isBridgeBound(Display entity) {
        return entity != null && entity.getUUID() != null && EndRiftGuardianShieldModel.VISUAL_ID.equals(
                ClientBridgeProtocol.endEventVisualForEntity(entity.getUUID().toString()));
    }

    private static boolean hasShieldMarker(Display.ItemDisplay itemDisplay) {
        if (itemDisplay.getUUID() != null
                && ClientBridgeProtocol.isEndEventEntityRenderSuppressed(itemDisplay.getUUID().toString())) return false;
        ItemStack stack = itemDisplay.getItemStack();
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        CustomModelData modelData = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        return EndRiftGuardianShieldModel.isServerCustomModelData(
                EndRiftItemModelData.firstFloatAsExactInteger(modelData));
    }

    /** Hide the carrier as soon as its authoritative model id arrives.  The
     * bridge packet is intentionally not required: it can arrive one or two
     * client ticks after the display, and drawing the vanilla carrier during
     * that gap produces the black square seen in-game. */
    public static boolean isCustomRenderEligible(Display entity) {
        if (entity == null || entity.getUUID() == null || !isShieldCarrier(entity)) return false;
        Set<UUID> candidates = candidateEntityIds(Minecraft.getInstance().level);
        if (candidates.contains(entity.getUUID())) return true;
        return EndRiftGuardianShieldCandidatePolicy.admit(candidates, entity.getUUID(),
                isBridgeBound(entity), entity instanceof Display.ItemDisplay itemDisplay
                        && hasShieldMarker(itemDisplay));
    }

    /** Draws only at real server ItemDisplay positions; it never derives an orbit locally. */
    public static void render(LevelRenderContext context) {
        Minecraft client = Minecraft.getInstance();
        if (context == null || client.level == null) return;
        ClientLevel world = client.level;
        var camera = client.gameRenderer.mainCamera();
        if (camera == null || !camera.isInitialized()) return;
        Vec3 cameraPos = camera.position();
        float tickDelta = context.levelState().worldPartialTicks;
        long time = world.getGameTime();
        Set<UUID> candidateIds = candidateEntityIds(world);
        if (candidateIds.isEmpty()) return;
        EndRiftRenderSubmission.submit(context, cameraPos, SHIELD_LAYER, (matrices, buffer) -> {
            for (UUID entityId : candidateIds) {
                Entity entity = ((ClientWorldAccessor) world).copimine$getEntities().get(entityId);
                if (!(entity instanceof Display.ItemDisplay display) || entity.isRemoved()
                        || !isShieldCarrier(display)) continue;
                Vec3 position = entity.getPosition(tickDelta);
                if (!finite(position)) continue;
                double distance = position.distanceToSqr(cameraPos);
                if (distance > 96D * 96D) continue;
                EndRiftGuardianShieldModel.Pose pose = EndRiftGuardianShieldModel.pose(
                        (time + tickDelta + (entityId.getLeastSignificantBits() & 31L)) / 40.0F);
                if (!pose.isFinite()) continue;
                matrices.pushPose();
                matrices.translate(position.x, position.y, position.z);
                float yaw = EndRiftGuardianShieldModel.faceRotationDegrees(
                        entity.yRotO, entity.getYRot(), tickDelta);
                matrices.rotate(Axis.YP, (float) Math.toRadians(yaw));
                renderShell(matrices.last(), buffer, distance < 28D * 28D ? CLOSE_SHELL : DISTANT_SHELL);
                matrices.scale(1.24F, 1.45F, 1.40F);
                if (!SpellVisualRenderer.reducedMotion()) matrices.rotate(Axis.ZP, pose.shieldRoll());
                renderShieldMesh(matrices, buffer);
                matrices.popPose();
            }
        });
    }

    private static ShellVertex[] buildShell(int segments, int sides) {
        var vertices = new java.util.ArrayList<ShellVertex>(2 * (segments + 2) * sides * 4);
        for (int branch : new int[]{-1, 1}) {
            ShellVertex[][] sections = new ShellVertex[segments + 1][sides];
            for (int row = 0; row <= segments; row++) {
                double t = row / (double) segments;
                double y = 5.1D * (t - .5D);
                double bow = Math.sin(t * Math.PI);
                double x = branch * (.24D + .44D * bow + .16D * Math.sin(t * Math.PI * 2D));
                double z = 1.66D * (1D - bow) - .15D;
                Vec3 center = new Vec3(x, y, z);
                double slope = Math.PI * Math.cos(t * Math.PI);
                Vec3 tangent = new Vec3(branch * (.44D * slope + .32D * Math.PI * Math.cos(t * Math.PI * 2D)),
                        5.1D, -1.66D * slope).normalize();
                Vec3 normal = new Vec3(0, 0, 1).cross(tangent).normalize();
                Vec3 binormal = tangent.cross(normal);
                double radius = .04D + .27D * bow;
                for (int side = 0; side < sides; side++) {
                    double angle = side * Math.PI * 2D / sides;
                    Vec3 outward = normal.scale(Math.cos(angle)).add(binormal.scale(Math.sin(angle)));
                    boolean vein = side == 1;
                    sections[row][side] = new ShellVertex(center.add(outward.scale(radius)), outward,
                            vein ? 0xFFDBCBFF : 0xEE977BFB, vein ? .507F : .458F, .47F + (float) t * .07F);
                }
            }
            for (int row = 0; row < segments; row++) {
                for (int side = 0; side < sides; side++) {
                    int next = (side + 1) % sides;
                    vertices.add(sections[row][side]);
                    vertices.add(sections[row][next]);
                    vertices.add(sections[row + 1][next]);
                    vertices.add(sections[row + 1][side]);
                }
            }
            for (int side = 1; side + 1 < sides; side++) {
                vertices.add(sections[0][0]);
                vertices.add(sections[0][side + 1]);
                vertices.add(sections[0][side]);
                vertices.add(sections[0][side]);
                vertices.add(sections[segments][0]);
                vertices.add(sections[segments][side]);
                vertices.add(sections[segments][side + 1]);
                vertices.add(sections[segments][side + 1]);
            }
        }
        return vertices.toArray(ShellVertex[]::new);
    }

    private static void renderShell(PoseStack.Pose pose, VertexConsumer buffer, ShellVertex[] mesh) {
        for (ShellVertex vertex : mesh) {
            Vec3 point = vertex.point();
            Vec3 normal = vertex.normal();
            buffer.addVertex(pose, (float) point.x, (float) point.y, (float) point.z)
                    .setColor(vertex.color())
                    .setUv(vertex.u(), vertex.v())
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(FULL_BRIGHT_LIGHT)
                    .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
        }
    }

    private static Set<UUID> candidateEntityIds(ClientLevel world) {
        if (world == null) {
            candidateWorld = null;
            candidateGameTime = Long.MIN_VALUE;
            cachedCandidateIds = new LinkedHashSet<>();
            return cachedCandidateIds;
        }
        long gameTime = world.getGameTime();
        if (candidateWorld != null && candidateWorld.get() == world && candidateGameTime == gameTime) return cachedCandidateIds;

        LinkedHashSet<UUID> ids = new LinkedHashSet<>(EndRiftGuardianShieldCandidatePolicy.MAX_CANDIDATES);
        var entityLookup = ((ClientWorldAccessor) world).copimine$getEntities();
        int inspectedCount = 0;
        for (String raw : ClientBridgeProtocol.endEventVisualEntityIds()) {
            if (!EndRiftGuardianShieldCandidatePolicy.canInspectEntity(inspectedCount)
                    || EndRiftGuardianShieldCandidatePolicy.isFull(ids)) break;
            inspectedCount++;
            try {
                UUID entityId = UUID.fromString(raw);
                Entity entity = entityLookup.get(entityId);
                if (entity instanceof Display.ItemDisplay display && !entity.isRemoved()) {
                    EndRiftGuardianShieldCandidatePolicy.admit(ids, entityId,
                            isBridgeBound(display), hasShieldMarker(display));
                }
            } catch (IllegalArgumentException ignored) {
                // Malformed bridge state must not prevent fallback discovery.
            }
        }
        if (!EndRiftGuardianShieldCandidatePolicy.isFull(ids)) {
            for (Entity entity : world.entitiesForRendering()) {
                if (!EndRiftGuardianShieldCandidatePolicy.canInspectEntity(inspectedCount)) break;
                inspectedCount++;
                if (!(entity instanceof Display.ItemDisplay display) || entity.isRemoved()
                        || entity.getUUID() == null) continue;
                boolean bridgeBound = isBridgeBound(display);
                boolean markerPresent = hasShieldMarker(display);
                if (EndRiftGuardianShieldCandidatePolicy.admit(
                        ids, entity.getUUID(), bridgeBound, markerPresent)
                        && EndRiftGuardianShieldCandidatePolicy.isFull(ids)) {
                    break;
                }
            }
        }
        candidateWorld = new java.lang.ref.WeakReference<>(world);
        candidateGameTime = gameTime;
        cachedCandidateIds = ids;
        return cachedCandidateIds;
    }

    /** Shared plate geometry for Wave 6; carrier motion and ownership remain with its caller. */
    public static void renderShieldMesh(PoseStack matrices, VertexConsumer buffer) {
        PoseStack.Pose entry = matrices.last();
        List<EndRiftGuardianShieldModel.Quad> front = EndRiftGuardianShieldModel.frontQuads();
        for (EndRiftGuardianShieldModel.Quad quad : front) {
            emitQuad(buffer, entry, quad.first(), quad.second(), quad.third(), quad.fourth(),
                    -HALF_DEPTH_PIXELS, 0.0F, 0.0F, -1.0F,
                    EndRiftGuardianShieldModel.renderTint());
            emitQuad(buffer, entry, quad.third(), quad.second(), quad.first(), quad.first(),
                    HALF_DEPTH_PIXELS, 0.0F, 0.0F, 1.0F,
                    EndRiftGuardianShieldModel.renderTint());
        }

        List<EndRiftGuardianShieldModel.Point> outline = EndRiftGuardianShieldModel.outline();
        for (int index = 0; index < outline.size(); index++) {
            EndRiftGuardianShieldModel.Point first = outline.get(index);
            EndRiftGuardianShieldModel.Point second = outline.get((index + 1) % outline.size());
            float dx = second.x() - first.x();
            float dy = second.y() - first.y();
            float length = (float) Math.hypot(dx, dy);
            if (length <= 0.0001F) {
                continue;
            }
            float normalX = dy / length;
            float normalY = dx / length;
            emitVertex(buffer, entry, first, -HALF_DEPTH_PIXELS, normalX, normalY, 0.0F,
                    EndRiftGuardianShieldModel.sideTint());
            emitVertex(buffer, entry, second, -HALF_DEPTH_PIXELS, normalX, normalY, 0.0F,
                    EndRiftGuardianShieldModel.sideTint());
            emitVertex(buffer, entry, second, HALF_DEPTH_PIXELS, normalX, normalY, 0.0F,
                    EndRiftGuardianShieldModel.sideTint());
            emitVertex(buffer, entry, first, HALF_DEPTH_PIXELS, normalX, normalY, 0.0F,
                    EndRiftGuardianShieldModel.sideTint());
        }
    }

    private static void emitQuad(VertexConsumer buffer, PoseStack.Pose entry,
                                 EndRiftGuardianShieldModel.Point first,
                                 EndRiftGuardianShieldModel.Point second,
                                 EndRiftGuardianShieldModel.Point third,
                                 EndRiftGuardianShieldModel.Point fourth, float z,
                                 float normalX, float normalY, float normalZ, int tint) {
        emitVertex(buffer, entry, first, z, normalX, normalY, normalZ, tint);
        emitVertex(buffer, entry, second, z, normalX, normalY, normalZ, tint);
        emitVertex(buffer, entry, third, z, normalX, normalY, normalZ, tint);
        emitVertex(buffer, entry, fourth, z, normalX, normalY, normalZ, tint);
    }

    private static void emitVertex(VertexConsumer buffer, PoseStack.Pose entry,
                                   EndRiftGuardianShieldModel.Point point, float z,
                                   float normalX, float normalY, float normalZ, int tint) {
        buffer.addVertex(entry, point.x() / MODEL_UNITS_PER_BLOCK,
                        EndRiftGuardianShieldModel.worldY(point), z / MODEL_UNITS_PER_BLOCK)
                .setColor(tint)
                .setUv(EndRiftGuardianShieldModel.textureU(point),
                        EndRiftGuardianShieldModel.textureV(point))
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT_LIGHT)
                .setNormal(entry, normalX, normalY, normalZ);
    }

    private static boolean finite(Vec3 value) {
        return value != null && Double.isFinite(value.x) && Double.isFinite(value.y)
                && Double.isFinite(value.z);
    }
}
