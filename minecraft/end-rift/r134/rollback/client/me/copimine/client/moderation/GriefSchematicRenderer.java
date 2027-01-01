package me.copimine.client.moderation;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import me.copimine.fabric.moderation.GriefBlueprintWire;
import me.copimine.fabric.moderation.GriefBlueprintWire.BlueprintFrame;
import me.copimine.fabric.moderation.GriefBlueprintWire.GhostBlock;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * R128 Hybrid Litematica-style 3D Grief Blueprint Renderer & Crosshair Inspector HUD.
 *
 * Rendering strategy (user-approved hybrid):
 *  - <= 2500 changed blocks: renders REAL translucent textured 3D block models (BakedQuad + Block Atlas)
 *    with subtle semantic tinting + glowing edge highlights (green=restore, red=remove, gold=container/NBT, amber=changed).
 *  - > 2500 changed blocks: automatically switches to lightweight colored translucent cubes
 *    culled to the nearest 1800 blocks within 72m of camera so client FPS never drops.
 */
public final class GriefSchematicRenderer implements ClientModInitializer {
    private static final Identifier SELECTION_TEX = Identifier.fromNamespaceAndPath("copimine", "textures/selection.png");
    private static final Identifier HUD_ID = Identifier.fromNamespaceAndPath("copimine", "grief_blueprint_hud");
    private static final int DETAILED_LIMIT = 2500;
    private static final int FAST_MAX_DRAWN = 1800;
    private static final double FAST_MAX_DIST_SQ = 72.0 * 72.0;
    private static final Direction[] ALL_DIRS = {
        null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("dd.MM HH:mm:ss").withZone(ZoneId.systemDefault());

    public record ParsedGhost(GhostBlock raw, BlockState state) {}

    private static volatile BlueprintFrame current = BlueprintFrame.clear();
    private static volatile List<ParsedGhost> parsedGhosts = List.of();
    private static volatile Map<BlockPos, ParsedGhost> ghostByPos = Map.of();
    private static volatile boolean renderEnabled = true;

    public static BlueprintFrame currentFrame() { return current; }
    public static boolean isRenderEnabled() { return renderEnabled; }
    public static void setRenderEnabled(boolean enabled) { renderEnabled = enabled; }
    public static void toggleRender() { renderEnabled = !renderEnabled; }

    public static void sendAction(String action, long timeMs, String value) {
        if (ClientPlayNetworking.canSend(GriefBlueprintWire.ZoneAction.ID)) {
            ClientPlayNetworking.send(new GriefBlueprintWire.ZoneAction(action, timeMs, value));
        }
    }

    @Override
    public void onInitializeClient() {
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> {
            current = BlueprintFrame.clear();
            parsedGhosts = List.of();
            ghostByPos = Map.of();
            renderEnabled = true;
        });

        ClientPlayNetworking.registerGlobalReceiver(BlueprintFrame.ID, (frame, ctx) -> {
            List<ParsedGhost> parsed = new ArrayList<>(frame.ghosts().size());
            Map<BlockPos, ParsedGhost> byPos = new HashMap<>(frame.ghosts().size() * 2 + 1);
            for (GhostBlock g : frame.ghosts()) {
                BlockState st = parseClientState(g.ghostState());
                ParsedGhost pg = new ParsedGhost(g, st);
                parsed.add(pg);
                byPos.put(g.pos(), pg);
            }
            ctx.client().execute(() -> {
                boolean newSelection = !current.visible() && frame.visible();
                current = frame;
                parsedGhosts = List.copyOf(parsed);
                ghostByPos = Map.copyOf(byPos);
                if (newSelection) renderEnabled = true;
                if (frame.openUi()) {
                    ctx.client().gui.setScreen(new GriefZoneScreen(frame));
                } else if (ctx.client().gui.screen() instanceof GriefZoneScreen screen) {
                    screen.updateFrame(frame);
                }
            });
        });

        var boxType = RenderTypes.entityTranslucentEmissive(SELECTION_TEX);
        var blockGhostType = RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS);

        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            BlueprintFrame frame = current;
            Minecraft mc = Minecraft.getInstance();
            if (!shouldShow(mc,frame)) return;
            if (!mc.level.dimension().identifier().toString().equals(frame.dimension())) return;

            Vec3 camera = ctx.levelState().cameraRenderState.pos;
            List<ParsedGhost> ghosts = parsedGhosts;
            boolean detailed = ghosts.size() <= DETAILED_LIMIT && frame.totalAffected() <= DETAILED_LIMIT;

            // Pass 1: Real translucent 3D block models (Litematica schematic ghost!) in detailed mode
            if (detailed && !ghosts.isEmpty()) {
                var modelSet = mc.getModelManager().getBlockStateModelSet();
                ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), blockGhostType, (pose, out) -> {
                    RandomSource rng = RandomSource.create(42L);
                    List<BlockStateModelPart> parts = new ArrayList<>(4);
                    for (ParsedGhost pg : ghosts) {
                        BlockPos bp = pg.raw().pos();
                        double dx = bp.getX() + 0.5 - camera.x;
                        double dy = bp.getY() + 0.5 - camera.y;
                        double dz = bp.getZ() + 0.5 - camera.z;
                        if (dx * dx + dy * dy + dz * dz > 96.0 * 96.0) continue;

                        BlockState st = pg.state();
                        if (st == null || st.isAir()) continue;
                        BlockStateModel model = modelSet.get(st);
                        if (model == null) continue;

                        parts.clear();
                        rng.setSeed(bp.asLong());
                        model.collectParts(rng, parts);
                        int tint = ghostModelTint(pg.raw().kind());
                        float ox = (float) (bp.getX() - camera.x);
                        float oy = (float) (bp.getY() - camera.y);
                        float oz = (float) (bp.getZ() - camera.z);

                        boolean drewAny = false;
                        for (BlockStateModelPart part : parts) {
                            for (Direction dir : ALL_DIRS) {
                                List<BakedQuad> quads = part.getQuads(dir);
                                for (BakedQuad quad : quads) {
                                    emitGhostQuad(pose, out, quad, ox, oy, oz, tint);
                                    drewAny = true;
                                }
                            }
                        }
                        if (!drewAny) {
                            // Fluids / special blocks without baked quads fallback to particle sprite cube
                            var mat = model.particleMaterial();
                            if (mat != null && mat.sprite() != null) {
                                emitSpriteCube(pose, out, ox, oy, oz, mat.sprite().getU0(), mat.sprite().getU1(),
                                    mat.sprite().getV0(), mat.sprite().getV1(), tint);
                            }
                        }
                    }
                });
            }

            // Pass 2: Selection frame (pos1/pos2/AABB) + semantic colored outlines (or fast cubes if huge zone)
            ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), boxType, (pose, out) -> {
                if (frame.hasPos1()) {
                    drawBox(pose, out, camera, frame.pos1(), frame.pos1(), 0xd84cf5e0, 0.028);
                }
                if (frame.hasPos2()) {
                    drawBox(pose, out, camera, frame.pos2(), frame.pos2(), 0xd8ffca5c, 0.030);
                }
                if (frame.hasPos1() && frame.hasPos2()) {
                    drawBox(pose, out, camera, frame.pos1(), frame.pos2(), 0x523fdcff, 0.014);
                }

                if (detailed) {
                    for (ParsedGhost pg : ghosts) {
                        BlockPos bp = pg.raw().pos();
                        double dx = bp.getX() + 0.5 - camera.x;
                        double dy = bp.getY() + 0.5 - camera.y;
                        double dz = bp.getZ() + 0.5 - camera.z;
                        if (dx * dx + dy * dy + dz * dz > 64.0 * 64.0) continue;
                        drawBox(pose, out, camera, bp, bp, outlineTint(pg.raw().kind(), true), 0.005);
                    }
                } else if (!ghosts.isEmpty()) {
                    int drawn = 0;
                    for (ParsedGhost pg : ghosts) {
                        if (drawn >= FAST_MAX_DRAWN) break;
                        BlockPos bp = pg.raw().pos();
                        double dx = bp.getX() + 0.5 - camera.x;
                        double dy = bp.getY() + 0.5 - camera.y;
                        double dz = bp.getZ() + 0.5 - camera.z;
                        if (dx * dx + dy * dy + dz * dz > FAST_MAX_DIST_SQ) continue;
                        drawBox(pose, out, camera, bp, bp, outlineTint(pg.raw().kind(), false), 0.004);
                        drawn++;
                    }
                }
            });
        });

        HudElementRegistry.addLast(HUD_ID, GriefSchematicRenderer::renderHud);
    }

    private static boolean shouldShow(Minecraft mc, BlueprintFrame frame) {
        if (frame == null || !frame.visible() || !renderEnabled || mc.player == null || mc.level == null) return false;
        var held=mc.player.getMainHandItem();
        var name=held.get(DataComponents.CUSTOM_NAME);
        return held.is(Items.BLAZE_ROD) && name != null && name.getString().contains("Жезл инспектора грифа");
    }

    private static void renderHud(GuiGraphicsExtractor g) {
        BlueprintFrame frame = current;
        Minecraft mc = Minecraft.getInstance();
        if (!shouldShow(mc,frame) || mc.gui.screen() != null) return;
        if (!mc.level.dimension().identifier().toString().equals(frame.dimension())) return;

        int sw = g.guiWidth();
        int sh = g.guiHeight();
        var font = mc.font;

        // Top compact status bar
        boolean fastMode = frame.totalAffected() > DETAILED_LIMIT;
        String timeStr = frame.targetTimeMs() > 0 ? TS_FMT.format(Instant.ofEpochMilli(frame.targetTimeMs())) : "не выбрано";
        String bar = "Антигриф-чертёж  •  Блоков: " + frame.totalAffected()
            + " (↑" + frame.restoreCount() + " ↓" + frame.removeCount() + (frame.containerCount() > 0 ? " ★" + frame.containerCount() : "") + ")"
            + "  •  Откат до: " + timeStr
            + (fastMode ? "  •  [Упрощ. FPS]" : "")
            ;
        int bw = Math.min(sw - 20, font.width(bar) + 18);
        int bx = (sw - bw) / 2;
        int by = 8;
        g.fill(bx, by, bx + bw, by + 16, 0xc812171a);
        g.outline(bx, by, bw, 16, 0xaa47d6c8);
        g.text(font, font.plainSubstrByWidth(bar, bw - 12), bx + 6, by + 4, 0xffeef6f2);

        String sub = "ЛКМ/ПКМ — точки · Shift+ПКМ — история/шкала · сменить предмет — скрыть · /cmgrief clear — снять зону";
        int sbw = Math.min(sw - 20, font.width(sub) + 14);
        int sbx = (sw - sbw) / 2;
        g.fill(sbx, by + 18, sbx + sbw, by + 31, 0xa80e1215);
        g.text(font, font.plainSubstrByWidth(sub, sbw - 10), sbx + 5, by + 21, 0xff9fb6b0);

        // Crosshair ghost block inspector (raymarch 0.25 step up to 16m)
        ParsedGhost looked = raycastGhost(mc);
        if (looked != null) {
            GhostBlock raw = looked.raw();
            String kindLabel = switch (raw.kind()) {
                case GriefBlueprintWire.KIND_REMOVE -> "Убрать лишнее: ";
                case GriefBlueprintWire.KIND_CONTAINER -> "Восстановить контейнер (+NBT): ";
                case GriefBlueprintWire.KIND_CHANGED -> "Вернуть блок: ";
                default -> "Восстановить: ";
            };
            int kindColor = switch (raw.kind()) {
                case GriefBlueprintWire.KIND_REMOVE -> 0xffff8282;
                case GriefBlueprintWire.KIND_CONTAINER -> 0xffffd873;
                case GriefBlueprintWire.KIND_CHANGED -> 0xffffb86c;
                default -> 0xff6df5b2;
            };
            String blockName = shortState(raw.ghostState());
            String meta = raw.actorName()
                + (raw.tool().isEmpty() ? "" : " (" + raw.tool() + ")")
                + "  •  " + TS_FMT.format(Instant.ofEpochMilli(raw.timeMs()))
                + "  •  " + raw.pos().getX() + "," + raw.pos().getY() + "," + raw.pos().getZ();
            int tw = Math.max(font.width(kindLabel + blockName), font.width(meta)) + 16;
            int tx = (sw - tw) / 2;
            int ty = sh / 2 + 16;
            g.fill(tx, ty, tx + tw, ty + 28, 0xd4111619);
            g.outline(tx, ty, tw, 28, (kindColor & 0x00FFFFFF) | 0xb0000000);
            g.text(font, kindLabel + blockName, tx + 8, ty + 5, kindColor);
            g.text(font, meta, tx + 8, ty + 16, 0xffd0ded9);
        }
    }

    private static ParsedGhost raycastGhost(Minecraft mc) {
        Map<BlockPos, ParsedGhost> map = ghostByPos;
        if (map.isEmpty() || mc.player == null) return null;
        Vec3 eye = mc.player.getEyePosition(1.0f);
        Vec3 look = mc.player.getViewVector(1.0f);
        BlockPos last = null;
        for (double dist = 0.5; dist <= 16.0; dist += 0.25) {
            BlockPos bp = BlockPos.containing(eye.x + look.x * dist, eye.y + look.y * dist, eye.z + look.z * dist);
            if (bp.equals(last)) continue;
            last = bp;
            ParsedGhost found = map.get(bp);
            if (found != null) return found;
        }
        return null;
    }

    private static int ghostModelTint(byte kind) {
        return switch (kind) {
            case GriefBlueprintWire.KIND_REMOVE -> 0x9cff8c8c;    // 61% alpha soft red tint
            case GriefBlueprintWire.KIND_CONTAINER -> 0xbcffe58f; // 74% alpha warm gold tint
            case GriefBlueprintWire.KIND_CHANGED -> 0xa4ffd199;   // 64% alpha amber tint
            default -> 0xa6b8ffe0;                                // 65% alpha emerald-cyan tint
        };
    }

    private static int outlineTint(byte kind, boolean subtle) {
        int alpha = subtle ? 0x38000000 : 0x76000000;
        int rgb = switch (kind) {
            case GriefBlueprintWire.KIND_REMOVE -> 0x00ff4f5e;
            case GriefBlueprintWire.KIND_CONTAINER -> 0x00ffd452;
            case GriefBlueprintWire.KIND_CHANGED -> 0x00ffa84c;
            default -> 0x003ee89e;
        };
        return alpha | rgb;
    }

    private static void emitGhostQuad(PoseStack.Pose pose, VertexConsumer out, BakedQuad quad,
                                      float ox, float oy, float oz, int color) {
        // Scale 0.992 around block center (0.5, 0.5, 0.5) to eliminate z-fighting with adjacent blocks
        final float scale = 0.992f;
        final float half = 0.5f;
        Direction d = quad.direction();
        float nx = d == null ? 0f : d.getStepX();
        float ny = d == null ? 1f : d.getStepY();
        float nz = d == null ? 0f : d.getStepZ();
        for (int i = 0; i < 4; i++) {
            Vector3fc p = quad.position(i);
            long uv = quad.packedUV(i);
            float vx = ox + half + (p.x() - half) * scale;
            float vy = oy + half + (p.y() - half) * scale;
            float vz = oz + half + (p.z() - half) * scale;
            out.addVertex(pose, vx, vy, vz)
                .setColor(color)
                .setUv(UVPair.unpackU(uv), UVPair.unpackV(uv))
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(0xf000f0)
                .setNormal(pose, nx, ny, nz);
        }
    }

    private static void emitSpriteCube(PoseStack.Pose pose, VertexConsumer out, float ox, float oy, float oz,
                                       float u0, float u1, float v0, float v1, int color) {
        float lo = 0.008f, hi = 0.992f;
        float[] a = {ox + lo, oy + lo, oz + lo};
        float[] b = {ox + hi, oy + hi, oz + hi};
        for (int axis = 0; axis < 3; axis++) {
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            for (int side = 0; side < 2; side++) {
                for (int i = 0; i < 4; i++) {
                    boolean right = i == 1 || i == 2;
                    boolean top = i >= 2;
                    float x = axis == 0 ? (side == 0 ? a[0] : b[0]) : (u == 0 ? right : top) ? b[0] : a[0];
                    float y = axis == 1 ? (side == 0 ? a[1] : b[1]) : (u == 1 ? right : top) ? b[1] : a[1];
                    float z = axis == 2 ? (side == 0 ? a[2] : b[2]) : (u == 2 ? right : top) ? b[2] : a[2];
                    out.addVertex(pose, x, y, z)
                        .setColor(color)
                        .setUv(right ? u1 : u0, top ? v1 : v0)
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(0xf000f0)
                        .setNormal(pose, 0, 1, 0);
                }
            }
        }
    }

    private static void drawBox(PoseStack.Pose pose, VertexConsumer out, Vec3 camera, BlockPos a, BlockPos b, int color, double pad) {
        double[] lo = {
            Math.min(a.getX(), b.getX()) - camera.x - pad,
            Math.min(a.getY(), b.getY()) - camera.y - pad,
            Math.min(a.getZ(), b.getZ()) - camera.z - pad
        };
        double[] hi = {
            Math.max(a.getX(), b.getX()) + 1 - camera.x + pad,
            Math.max(a.getY(), b.getY()) + 1 - camera.y + pad,
            Math.max(a.getZ(), b.getZ()) + 1 - camera.z + pad
        };
        for (int axis = 0; axis < 3; axis++) {
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            for (int side = 0; side < 2; side++) {
                for (int i = 0; i < 4; i++) {
                    boolean right = i == 1 || i == 2;
                    boolean top = i >= 2;
                    float x = (float) (axis == 0 ? (side == 0 ? lo[0] : hi[0]) : (u == 0 ? right : top) ? hi[0] : lo[0]);
                    float y = (float) (axis == 1 ? (side == 0 ? lo[1] : hi[1]) : (u == 1 ? right : top) ? hi[1] : lo[1]);
                    float z = (float) (axis == 2 ? (side == 0 ? lo[2] : hi[2]) : (u == 2 ? right : top) ? hi[2] : lo[2]);
                    out.addVertex(pose, x, y, z)
                        .setColor(color)
                        .setUv(right ? (float) Math.max(1.0, Math.rint(hi[u] - lo[u])) : 0f,
                               top ? (float) Math.max(1.0, Math.rint(hi[v] - lo[v])) : 0f)
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(0xf000f0)
                        .setNormal(pose, 0, 1, 0);
                }
            }
        }
    }

    private static BlockState parseClientState(String raw) {
        if (raw == null || raw.isBlank()) return Blocks.AIR.defaultBlockState();
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, raw, false).blockState();
        } catch (Throwable ignored) {
            int br = raw.indexOf('[');
            String base = br >= 0 ? raw.substring(0, br) : raw;
            Identifier id = Identifier.tryParse(base);
            if (id != null) {
                Block b = BuiltInRegistries.BLOCK.getValue(id);
                if (b != null) return b.defaultBlockState();
            }
            return Blocks.GLASS.defaultBlockState();
        }
    }

    private static String shortState(String s) {
        if (s == null || s.isBlank()) return "block";
        int br = s.indexOf('[');
        String base = br >= 0 ? s.substring(0, br) : s;
        return base.startsWith("minecraft:") ? base.substring(10) : base;
    }
}
