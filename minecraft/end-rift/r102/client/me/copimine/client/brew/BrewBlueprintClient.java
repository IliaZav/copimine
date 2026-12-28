package me.copimine.client.brew;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.*;
import me.copimine.fabric.brew.BrewBlueprintModule;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * R88 Litematica-style Holographic Brewing Blueprint Client Renderer:
 * Renders semi-transparent color-coded ghost blocks & wireframes in-world for all 4 CopiMine brewing presets
 * when the admin holds or anchors the /cmbrew blueprint item. Pure client visual guide (no auto-build).
 */
public final class BrewBlueprintClient implements ClientModInitializer {
    private static final Identifier WHITE = Identifier.fromNamespaceAndPath("copimine", "textures/effect/white.png");
    private static final int FULL_LIGHT = 0x00F000F0;

    record Entry(int x, int y, int z, String blockId, int colorRgb, String label) {}

    private static final String[] PRESET_NAMES = {
        "Стандартная (3 котла)",
        "Малая (1 котёл)",
        "Большая (9 котлов)",
        "Подпольный цех со скруббером (4 котла)"
    };

    private static final List<List<Entry>> PRESETS = List.of(
        buildStandard(false),
        buildSmall(),
        buildStandard(true),
        buildScrubber()
    );

    static List<Entry> engineerPreset(int n){return PRESETS.get(Math.clamp(n,0,PRESETS.size()-1));}
    static String engineerName(int n){return PRESET_NAMES[Math.clamp(n,0,PRESETS.size()-1)];}
    private static BlockPos anchor;
    private static int presetIndex = 0;
    private static int heldPreset=-1;
    private static void selectBlueprint(ItemStack stack){
        if(!BrewBlueprintModule.isBlueprintItem(stack)){heldPreset=-1;return;}
        var data=stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        int selected=Math.clamp(data.copyTag().getIntOr(BrewBlueprintModule.PRESET_KEY,0),0,PRESETS.size()-1);
        if(selected!=heldPreset){
            if(anchor==null&&selected!=presetIndex){presetIndex=selected;rotationSteps=0;}
            heldPreset=selected;
        }
    }
    private static int rotationSteps = 0; // 0, 1, 2, 3 -> 0°, 90°, 180°, 270°
    private static int hudTick = 0;

    private static void add(Map<Long, Entry> map, int x, int y, int z, String id, int rgb, String label) {
        map.put(BlockPos.asLong(x, y, z), new Entry(x, y, z, id, rgb, label));
    }

    private static void deck(Map<Long, Entry> m, int w, int d) {
        for (int x = -w; x <= w; x++) {
            for (int z = -d; z <= d; z++) {
                boolean edge = Math.abs(x) == w || Math.abs(z) == d;
                String b = edge ? (Math.abs(x) == w && Math.abs(z) == d ? "polished_deepslate" : "deepslate_bricks") : "deepslate_tiles";
                add(m, x, 0, z, b, 0x5c6878, "Основание (сланец)");
            }
        }
    }

    private static List<Entry> buildSmall() {
        Map<Long, Entry> m = new LinkedHashMap<>();
        deck(m, 2, 1);
        add(m, -1, 1, 0, "magma_block", 0xff6e2b, "Магма");
        add(m, -1, 2, 0, "water_cauldron", 0x3ba4ff, "Котёл с водой");
        add(m, 0, 1, 0, "furnace", 0xff9a3d, "Печь");
        add(m, 0, 2, 0, "chiseled_copper", 0xd87a4a, "Точёная медь");
        add(m, -2, 1, 0, "cut_copper", 0xd87a4a, "Резная медь");
        add(m, 0, 2, 1, "lever", 0xffe46b, "Рычаг (клапан)");
        add(m, 0, 3, 0, "copper_grate", 0x5be3b8, "Медная решётка (труба)");
        add(m, 0, 4, 0, "deepslate_brick_wall", 0x5be3b8, "Ограда (труба)");
        add(m, 0, 5, 0, "copper_grate", 0x5be3b8, "Медная решётка (выход пара)");
        add(m, 1, 2, 0, "copper_grate", 0x5be3b8, "Медная решётка");
        add(m, 1, 1, 0, "barrel", 0x8be85b, "Бочка (дистиллят)");
        add(m, 2, 1, 0, "lantern", 0xffd27a, "Фонарь");
        return List.copyOf(m.values());
    }

    private static List<Entry> buildStandard(boolean large) {
        Map<Long, Entry> m = new LinkedHashMap<>();
        deck(m, large ? 5 : 4, large ? 3 : 2);
        for (int x = -2; x <= 0; x++) {
            for (int z = large ? -1 : 1; z <= 1; z++) {
                boolean isFurn = (z == 1 && x != -1);
                add(m, x, 1, z, isFurn ? "furnace" : "magma_block", isFurn ? 0xff9a3d : 0xff6e2b, isFurn ? "Печь" : "Магма");
                add(m, x, 2, z, "water_cauldron", 0x3ba4ff, "Котёл с водой");
            }
        }
        int back = large ? -2 : 0;
        for (int x = -3; x <= 1; x++) {
            add(m, x, 1, back, x == -1 ? "glowstone" : "cut_copper", x == -1 ? 0xffe67a : 0xd87a4a, x == -1 ? "Светокамень" : "Резная медь");
            add(m, x, 2, back, x == -1 ? "cyan_stained_glass" : "cut_copper", x == -1 ? 0x5ceeff : 0xd87a4a, x == -1 ? "Бирюзовое стекло" : "Резная медь");
            for (int z = back + 1; z <= 1; z++) {
                if (x == -3 || x == 1) {
                    add(m, x, 1, z, x == 1 ? "cut_copper" : "polished_blackstone_bricks", 0xd87a4a, "Корпус");
                    add(m, x, 2, z, z == 1 ? "chiseled_copper" : "cut_copper", 0xd87a4a, "Медный корпус");
                }
            }
        }
        for (int x : new int[]{-3, 1}) {
            add(m, x, 3, back, "chiseled_copper", 0xd87a4a, "Точёная медь");
            add(m, x, 4, back, "cut_copper", 0xd87a4a, "Резная медь");
            add(m, x, 5, back, "oxidized_chiseled_copper", 0x62c4a8, "Окисленная медь");
        }
        for (int x = -2; x <= 0; x++) add(m, x, 5, back, "cut_copper", 0xd87a4a, "Медная балка");
        add(m, 1, 2, 2, "lever", 0xffe46b, "Рычаг (клапан)");
        for (int z = back + 1; z <= 1; z++) add(m, -1, 5, z, "copper_grate", 0x5be3b8, "Медная решётка");
        add(m, -3, 6, back, "deepslate_brick_wall", 0x5be3b8, "Вытяжная труба");
        add(m, -3, 7, back, "copper_grate", 0x5be3b8, "Выход пара");
        add(m, 1, 6, back, "copper_grate", 0x5be3b8, "Выход пара");
        int right = large ? 4 : 3;
        for (int x = 2; x <= right; x++) add(m, x, 4, back, "copper_grate", 0x5be3b8, "Медная труба");
        for (int y = 2; y <= 3; y++) add(m, right, y, back, "deepslate_brick_wall", 0x5be3b8, "Охлаждающая труба");
        for (int z = back + 1; z <= 0; z++) add(m, right, 2, z, "copper_grate", 0x5be3b8, "Медная труба");
        add(m, right, 1, 0, "copper_grate", 0x5be3b8, "Медная труба");
        add(m, right, 1, 1, "barrel", 0x8be85b, "Бочка (дистиллят)");
        add(m, right + 1, 1, 1, "spruce_planks", 0xc79248, "Сушилка (доски)");
        add(m, 2, 1, 1, "smooth_quartz_slab", 0x86f2ff, "Кварцевая плита (порошок)");
        add(m, 2, 1, 0, "anvil", 0xd980ff, "Наковальня (пресс таблеток)");
        add(m, -3, 4, 1, "lantern", 0xffd27a, "Фонарь");
        add(m, 1, 4, 1, "lantern", 0xffd27a, "Фонарь");
        return List.copyOf(m.values());
    }

    private static List<Entry> buildScrubber() {
        Map<Long, Entry> m = new LinkedHashMap<>();
        deck(m, 5, 3);
        for (int x = -2; x <= -1; x++) {
            for (int z = 0; z <= 1; z++) {
                boolean soul = (z == 1);
                add(m, x, 1, z, soul ? "soul_campfire" : "magma_block", soul ? 0x4df2ff : 0xff6e2b, soul ? "Костёр душ" : "Магма");
                add(m, x, 2, z, "water_cauldron", 0x3ba4ff, "Котёл с водой");
            }
        }
        for (int x = -3; x <= 0; x++) {
            add(m, x, 1, -1, x == -1 ? "glowstone" : "polished_blackstone_bricks", 0xd87a4a, "Корпус");
            add(m, x, 2, -1, x == -1 ? "cyan_stained_glass" : "cut_copper", 0xd87a4a, "Корпус");
        }
        for (int z = 0; z <= 1; z++) {
            add(m, -3, 1, z, "polished_blackstone_bricks", 0x626b78, "Стенка");
            add(m, -3, 2, z, "cut_copper", 0xd87a4a, "Медь");
            add(m, 0, 1, z, "cut_copper", 0xd87a4a, "Медь");
            add(m, 0, 2, z, "chiseled_copper", 0xd87a4a, "Точёная медь");
        }
        for (int x : new int[]{-3, 0}) {
            add(m, x, 3, -1, "chiseled_copper", 0xd87a4a, "Стойка");
            add(m, x, 4, -1, "cut_copper", 0xd87a4a, "Стойка");
            add(m, x, 5, -1, "oxidized_chiseled_copper", 0x62c4a8, "Стойка");
        }
        add(m, -2, 5, -1, "cut_copper", 0xd87a4a, "Балка");
        add(m, -1, 5, -1, "cut_copper", 0xd87a4a, "Балка");
        add(m, 0, 2, 2, "lever", 0xffe46b, "Рычаг (клапан)");
        add(m, -3, 6, -1, "deepslate_brick_wall", 0x5be3b8, "Отвод скруббера");
        for (int y = 2; y <= 6; y++) add(m, -4, y, -1, "copper_grate", 0x5be3b8, "Труба скруббера");
        add(m, -4, 1, -1, "water_cauldron", 0x3cf5ff, "Водный скруббер (котёл с водой)");
        for (int x = 1; x <= 3; x++) add(m, x, 4, -1, "copper_grate", 0x5be3b8, "Труба");
        add(m, 3, 3, -1, "deepslate_brick_wall", 0x5be3b8, "Охлаждение");
        add(m, 3, 2, -1, "deepslate_brick_wall", 0x5be3b8, "Охлаждение");
        add(m, 3, 2, 0, "copper_grate", 0x5be3b8, "Труба");
        add(m, 3, 1, 0, "copper_grate", 0x5be3b8, "Труба");
        add(m, 2, 1, 0, "copper_grate", 0x5be3b8, "Труба");
        add(m, 3, 1, 1, "barrel", 0x8be85b, "Бочка");
        add(m, 4, 1, 1, "spruce_planks", 0xc79248, "Сушилка");
        add(m, 2, 1, 1, "smooth_quartz_slab", 0x86f2ff, "Кварцевая плита");
        add(m, 1, 1, 0, "anvil", 0xd980ff, "Наковальня (пресс)");
        return List.copyOf(m.values());
    }

    private static BlockPos rotated(BlockPos origin, int dx, int dy, int dz) {
        return switch (rotationSteps & 3) {
            case 1 -> origin.offset(-dz, dy, dx);
            case 2 -> origin.offset(-dx, dy, -dz);
            case 3 -> origin.offset(dz, dy, -dx);
            default -> origin.offset(dx, dy, dz);
        };
    }

    private static boolean matchesBlock(BlockState actual, String expectedId) {
        String actId = BuiltInRegistries.BLOCK.getKey(actual.getBlock()).getPath();
        if (actId.equals(expectedId)) return true;
        // Accept any waxed/weathered copper casing or grate variant, any anvil wear state, any planks/glass
        if (expectedId.contains("copper_grate") && actId.contains("copper_grate")) return true;
        if (expectedId.contains("copper") && !expectedId.contains("grate") && actId.contains("copper") && !actId.contains("grate")) return true;
        if (expectedId.equals("anvil") && actId.contains("anvil")) return true;
        if (expectedId.contains("glass") && actId.contains("glass")) return true;
        if (expectedId.contains("wall") && actId.contains("wall")) return true;
        if (expectedId.equals("furnace") && (actId.equals("blast_furnace") || actId.equals("smoker"))) return true;
        if (expectedId.equals("spruce_planks") && actId.endsWith("_planks")) return true;
        if (expectedId.contains("deepslate") && !expectedId.contains("wall") && (actId.contains("deepslate") || actId.contains("stone_bricks") || actId.contains("blackstone"))) return true;
        return false;
    }

    private static boolean holdingBlueprint(Minecraft mc) {
        if (mc == null || mc.player == null) return false;
        return BrewBlueprintModule.isBlueprintItem(mc.player.getMainHandItem())
            || BrewBlueprintModule.isBlueprintItem(mc.player.getOffhandItem());
    }

    private static void toast(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal(text));
        }
    }

    @Override
    public void onInitializeClient() {
        ClientPlayConnectionEvents.DISCONNECT.register((h, m) -> anchor = null);
        ClientPlayConnectionEvents.JOIN.register((h, s, m) -> anchor = null);

        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!world.isClientSide() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            ItemStack stack = player.getItemInHand(hand);
            if (!BrewBlueprintModule.isBlueprintItem(stack)) return InteractionResult.PASS;
            selectBlueprint(stack);
            if (player.isShiftKeyDown()) {
                rotationSteps = (rotationSteps + 1) & 3;
                toast("§b[Чертёж]§r Поворот: §e" + (rotationSteps * 90) + "°");
            } else {
                presetIndex = (presetIndex + 1) % PRESETS.size();
                toast("§b[Чертёж]§r Схема: §a" + PRESET_NAMES[presetIndex]);
            }
            return InteractionResult.SUCCESS;
        });

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!world.isClientSide() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            ItemStack stack = player.getItemInHand(hand);
            if (!BrewBlueprintModule.isBlueprintItem(stack)) return InteractionResult.PASS;
            selectBlueprint(stack);
            if (player.isShiftKeyDown()) {
                rotationSteps = (rotationSteps + 1) & 3;
                toast("§b[Чертёж]§r Поворот: §e" + (rotationSteps * 90) + "°");
                return InteractionResult.SUCCESS;
            }
            BlockPos target = hit.getBlockPos().above();
            if (anchor != null && anchor.distManhattan(target) <= 1) {
                anchor = null;
                toast("§b[Чертёж]§r Проекция снята.");
            } else {
                anchor = target;
                toast("§b[Чертёж]§r Закреплён: §a" + PRESET_NAMES[presetIndex] + "§r (" + target.getX() + ", " + target.getY() + ", " + target.getZ() + ")");
            }
            return InteractionResult.SUCCESS;
        });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc == null || mc.player == null || mc.level == null) return;
            if(!holdingBlueprint(mc))heldPreset=-1;
            else if(BrewBlueprintModule.isBlueprintItem(mc.player.getMainHandItem()))selectBlueprint(mc.player.getMainHandItem());
            if (anchor == null && !holdingBlueprint(mc)) return;
            if ((++hudTick % 12) != 0) return;
            BlockPos origin = activeOrigin(mc);
            if (origin == null) return;
            List<Entry> list = PRESETS.get(presetIndex);
            int done = 0;
            String nextNeeded = null;
            for (Entry e : list) {
                BlockPos wp = rotated(origin, e.x(), e.y(), e.z());
                BlockState bs = mc.level.getBlockState(wp);
                if (matchesBlock(bs, e.blockId())) {
                    done++;
                } else if (nextNeeded == null) {
                    nextNeeded = e.label();
                }
            }
            if (holdingBlueprint(mc) || (anchor != null && mc.player.blockPosition().distManhattan(anchor) <= 24)) {
                String msg = done >= list.size()
                    ? "§a[Чертёж] Сборка завершена (" + done + "/" + list.size() + ") · " + PRESET_NAMES[presetIndex]
                    : "§b[Чертёж]§r " + PRESET_NAMES[presetIndex] + " · §e" + done + "/" + list.size()
                        + "§r · Поворот " + (rotationSteps * 90) + "° · Далее: §f" + nextNeeded;
                toast(msg);
            }
        });

        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.level == null || mc.player == null) return;
            BlockPos origin = activeOrigin(mc);
            if (origin == null) return;
            if (mc.player.blockPosition().distManhattan(origin) > 64) return;
            var q = ctx.levelState();
            renderBlueprint(ctx.submitNodeCollector(), mc, origin, q.cameraRenderState.pos, q.gameTime + q.worldPartialTicks);
        });
    }

    private static BlockPos activeOrigin(Minecraft mc) {
        if (anchor != null) return anchor;
        if (!holdingBlueprint(mc)) return null;
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult bhr && hit.getType() == HitResult.Type.BLOCK) {
            return bhr.getBlockPos().above();
        }
        return mc.player.blockPosition().relative(mc.player.getDirection(), 4);
    }

    private static void renderBlueprint(SubmitNodeCollector collector, Minecraft mc, BlockPos origin, Vec3 cam, double time) {
        List<Entry> list = PRESETS.get(presetIndex);
        boolean locked = anchor != null;
        float pulse = 0.86f + 0.14f * (float) Math.sin(time * 0.12);
        PoseStack ps = new PoseStack();

        collector.submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(WHITE), (pose, vc) -> {
            for (Entry e : list) {
                BlockPos wp = rotated(origin, e.x(), e.y(), e.z());
                BlockState actual = mc.level.getBlockState(wp);
                if (matchesBlock(actual, e.blockId())) {
                    continue;
                }
                boolean wrong = !actual.isAir() && !actual.canBeReplaced();
                int rgb = wrong ? 0xff4b3e : e.colorRgb();
                int alpha = wrong
                    ? (int) (135 * pulse)
                    : (int) ((locked ? 92 : 68) * pulse);
                int fillColor = (alpha << 24) | (rgb & 0x00FFFFFF);
                int edgeColor = ((Math.min(220, alpha + 85)) << 24) | (wrong ? 0xff9488 : 0xe4f9ff);

                double x0 = wp.getX() - cam.x + 0.04;
                double y0 = wp.getY() - cam.y + 0.04;
                double z0 = wp.getZ() - cam.z + 0.04;
                double x1 = x0 + 0.92;
                double y1 = y0 + 0.92;
                double z1 = z0 + 0.92;
                emitBox(pose, vc, x0, y0, z0, x1, y1, z1, fillColor);
                emitEdgeStrip(pose, vc, x0, y0, z0, x1, y0 + 0.045, z0 + 0.045, edgeColor);
                emitEdgeStrip(pose, vc, x0, y1 - 0.045, z0, x1, y1, z0 + 0.045, edgeColor);
                emitEdgeStrip(pose, vc, x0, y0, z1 - 0.045, x1, y0 + 0.045, z1, edgeColor);
                emitEdgeStrip(pose, vc, x0, y1 - 0.045, z1 - 0.045, x1, y1, z1, edgeColor);
            }
        });
    }

    static void emitBox(PoseStack.Pose p, VertexConsumer vc, double x0, double y0, double z0, double x1, double y1, double z1, int col) {
        quad(p, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, col);
        quad(p, vc, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, col);
        quad(p, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, col);
        quad(p, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, col);
        quad(p, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, col);
        quad(p, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, col);
    }

    private static void emitEdgeStrip(PoseStack.Pose p, VertexConsumer vc, double x0, double y0, double z0, double x1, double y1, double z1, int col) {
        quad(p, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, col);
        quad(p, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, col);
    }

    private static void quad(
        PoseStack.Pose p, VertexConsumer vc,
        double ax, double ay, double az,
        double bx, double by, double bz,
        double cx, double cy, double cz,
        double dx, double dy, double dz,
        float nx, float ny, float nz, int col
    ) {
        vc.addVertex(p, (float) ax, (float) ay, (float) az).setColor(col).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_LIGHT).setNormal(p, nx, ny, nz);
        vc.addVertex(p, (float) bx, (float) by, (float) bz).setColor(col).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_LIGHT).setNormal(p, nx, ny, nz);
        vc.addVertex(p, (float) cx, (float) cy, (float) cz).setColor(col).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_LIGHT).setNormal(p, nx, ny, nz);
        vc.addVertex(p, (float) dx, (float) dy, (float) dz).setColor(col).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_LIGHT).setNormal(p, nx, ny, nz);
    }
}
