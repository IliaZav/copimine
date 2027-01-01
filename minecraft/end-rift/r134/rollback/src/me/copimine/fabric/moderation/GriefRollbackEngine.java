package me.copimine.fabric.moderation;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import me.copimine.fabric.anticheat.SupremeAdmins;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.InteractionHand;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.TagValueInput;

/**
 * R127 Smart Grief Forensics & Two-Pass Rollback Engine.
 *
 * Capabilities:
 *  - Tracks every player block break, placement, TNT/Creeper/Crystal explosion, lava/water pour, and fire ignition.
 *  - Records WHO did it (UUID + name), WHAT changed (full BlockState with all properties),
 *    WITH WHAT tool/cause (e.g. netherite_pickaxe, tnt, lava_bucket, flint_and_steel, creeper),
 *    EXACT timestamp & coordinates, AND BlockEntity SNBT (chest/barrel/shulker/furnace/sign contents!).
 *  - Smart 2-Pass Rollback:
 *      Pass 1: clears griefed lava/fire/water/TNT and restores structural/solid blocks.
 *      Pass 2: restores attached/fragile blocks (doors, torches, signs, ladders, redstone, crops)
 *              and BlockEntity contents (chests/barrels/shulkers/signs) cleanly without popping drops!
 *  - Particle visual preview (20s highlight), 1-click Undo per admin, Inspector Wand,
 *    direct AdminHubScreen Player Card integration, and Web Admin bridge JSON API.
 */
public final class GriefRollbackEngine {
    public static final String WAND_MARKER = "copimine:grief_inspector_wand";
    private static final Gson GSON = new Gson();
    private static final int MAX_MEMORY_EVENTS = 250_000;
    private static final int MAX_ROLLBACK_BLOCKS = 12_000;
    private static final int MAX_NBT_CHARS = 8192;
    private static final long MAX_LOG_BYTES = 128L * 1024L * 1024L;
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("dd.MM HH:mm:ss XXX").withZone(ZoneId.systemDefault());
    private static final PermissionCheck ADMIN_CHECK = new PermissionCheck.Require(Permissions.COMMANDS_ADMIN);

    private static final Set<String> PROTECTED_BLOCKS = Set.of(
        "minecraft:bedrock",
        "minecraft:barrier",
        "minecraft:command_block",
        "minecraft:chain_command_block",
        "minecraft:repeating_command_block",
        "minecraft:structure_block",
        "minecraft:structure_void",
        "minecraft:jigsaw",
        "minecraft:end_portal_frame",
        "minecraft:end_portal",
        "minecraft:end_gateway",
        "minecraft:light"
    );

    public enum Mode {
        ALL("Всё (восстановить + убрать)"),
        DAMAGE("Только разрушенное"),
        HAZARDS("Только лава, огонь, TNT и поставленное");

        public final String label;
        Mode(String label) { this.label = label; }
        public static Mode parse(String raw) {
            if (raw == null) return ALL;
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "damage", "broken", "breaks" -> DAMAGE;
                case "hazards", "placed", "lava", "fire" -> HAZARDS;
                default -> ALL;
            };
        }
    }

    public record GriefEvent(
        long seq,
        long timeMs,
        String dim,
        int x, int y, int z,
        String actorUuid,
        String actorName,
        String action,
        String beforeState,
        String afterState,
        String tool,
        String beforeNbt
    ) {
        public BlockPos pos() { return new BlockPos(x, y, z); }
        public boolean isDamage() {
            return "BREAK".equals(action) || "EXPLOSION".equals(action);
        }
        public boolean isHazard() {
            return "LAVA_POUR".equals(action) || "WATER_POUR".equals(action) || "FIRE_IGNITE".equals(action)
                || ("PLACE".equals(action) && (afterState.contains("tnt") || afterState.contains("lava") || afterState.contains("fire")));
        }
        public boolean isPlacement() {
            return "PLACE".equals(action) || "LAVA_POUR".equals(action) || "WATER_POUR".equals(action) || "FIRE_IGNITE".equals(action);
        }
    }

    private record PendingUse(
        ServerLevel level,
        UUID actorUuid,
        String actorName,
        String action,
        String tool,
        long createdTick,
        List<BlockSnap> snaps
    ) {}

    private record BlockSnap(BlockPos pos, String stateStr, String nbtStr) {}

    private record UndoBlock(String dim, int x, int y, int z, String stateStr, String nbtStr) {}

    private record UndoBatch(long createdMs, String targetName, List<UndoBlock> blocks) {}

    private record PreviewHighlight(ServerLevel level, long expireTick, List<BlockPos> restorePts, List<BlockPos> removePts) {}

    public record RollbackStep(GriefEvent source, String targetState, String targetNbt, boolean isClearHazard) {}

    public record RollbackPlan(
        String targetLabel,
        int windowMinutes,
        int radius,
        Mode mode,
        List<RollbackStep> steps,
        int brokenCount,
        int placedCount,
        int explosionCount,
        int hazardCount,
        int containerCount,
        int skippedProtected,
        String hotspotDim,
        BlockPos hotspot
    ) {}

    public record RollbackResult(
        boolean ok,
        String summary,
        int restoredBlocks,
        int clearedBlocks,
        int restoredContainers,
        int skipped,
        BlockPos hotspot
    ) {}

    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static final AtomicLong SEQ = new AtomicLong(1);
    private static volatile MinecraftServer activeServer;
    private static volatile Path logFile;
    private static final Object LOCK = new Object();

    private static final ArrayDeque<GriefEvent> TIMELINE = new ArrayDeque<>();
    private static final Map<String, List<GriefEvent>> BY_ACTOR_LOW = new HashMap<>();
    private static final Map<String, ArrayDeque<GriefEvent>> BY_POS = new HashMap<>();
    private static final List<PendingUse> PENDING_USES = new ArrayList<>();
    private static final Map<UUID, UndoBatch> UNDO_STACK = new ConcurrentHashMap<>();
    private static final Map<UUID, PreviewHighlight> PREVIEWS = new ConcurrentHashMap<>();
    private static final Map<UUID, ZoneSelection> ZONES = new ConcurrentHashMap<>();
    private static final Map<BlockPos, String> PRE_BREAK_NBT = new ConcurrentHashMap<>();
    private static final Map<BlockPos, String> PRE_BREAK_TOOL = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> INTERNAL_WRITE = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<MutationBatch> MUTATION = new ThreadLocal<>();
    private static final int MAX_ACTION_MUTATIONS = MAX_ROLLBACK_BLOCKS;
    // Do not emit drops or run neighbor/on-place effects while restoring a historical snapshot.
    private static final int ROLLBACK_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS;

    public static final class ZoneSelection {
        public String dim = "";
        public BlockPos pos1;
        public BlockPos pos2;
        public long targetTimeMs;
        public long autoSpikeTimeMs;
        public String actorFilter = "";
        public Mode mode = Mode.ALL;
        public boolean manualTime;
        public boolean visible = true;
    }

    public record ZoneAnalysis(
        String dim,
        BlockPos min,
        BlockPos max,
        long targetTimeMs,
        long autoSpikeTimeMs,
        String autoSpikeSummary,
        List<GriefBlueprintWire.Checkpoint> checkpoints,
        List<String> actors,
        List<RollbackStep> steps,
        List<GriefBlueprintWire.GhostBlock> ghosts,
        int restoreCount,
        int removeCount,
        int containerCount
    ) {}

    private GriefRollbackEngine() {}

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;

        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            activeServer = server;
            Path dir = server.getWorldPath(LevelResource.ROOT).resolve("copimine-moderation");
            try {
                Files.createDirectories(dir);
            } catch (IOException ignored) {}
            logFile = dir.resolve("grief-v2.jsonl");
            loadFromDisk(logFile);
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            synchronized (LOCK) {
                PENDING_USES.clear();
                PREVIEWS.clear();
                ZONES.clear();
                PRE_BREAK_NBT.clear();
                PRE_BREAK_TOOL.clear();
            }
            activeServer = null;
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ZONES.remove(handler.player.getUUID());
            PREVIEWS.remove(handler.player.getUUID());
        });

        // 0. Inspector Wand left-click: set Zone Point 1 (pos1) without breaking the block!
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (!(world instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!isInspectorWand(sp.getMainHandItem()) || !isAdmin(level.getServer(), sp)) return InteractionResult.PASS;
            setZonePoint(level.getServer(), sp, level, pos.immutable(), true);
            return InteractionResult.SUCCESS;
        });

        // 0b. Inspector Wand Shift+Right-Click in air: open 3D Grief Zone Timeline UI!
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!(world instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!isInspectorWand(sp.getMainHandItem()) || !isAdmin(level.getServer(), sp)) return InteractionResult.PASS;
            if (sp.isShiftKeyDown()) {
                pushZoneBlueprint(level.getServer(), sp, true);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        // 1. Capture BlockEntity NBT & tool BEFORE a player breaks a block
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) return true;
            if (Boolean.TRUE.equals(INTERNAL_WRITE.get()) || MUTATION.get() != null) return true;
            if (inProtectedRift(level, pos)) return true;
            BlockPos imm = pos.immutable();
            String nbt = captureBlockEntitySnbt(level, blockEntity);
            if (!nbt.isEmpty()) PRE_BREAK_NBT.put(imm, nbt);
            PRE_BREAK_TOOL.put(imm, itemName(sp.getMainHandItem()));
            return true;
        });

        // 2. Record confirmed player block break AFTER it succeeds
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) return;
            if (Boolean.TRUE.equals(INTERNAL_WRITE.get()) || MUTATION.get() != null) return;
            if (inProtectedRift(level, pos)) return;
            BlockPos imm = pos.immutable();
            String nbt = PRE_BREAK_NBT.remove(imm);
            if (nbt == null) nbt = "";
            String tool = PRE_BREAK_TOOL.remove(imm);
            if (tool == null) tool = itemName(sp.getMainHandItem());
            BlockState after = level.getBlockState(imm);
            String beforeStr = serializeState(state);
            String afterStr = serializeState(after);
            if (beforeStr.equals(afterStr)) return;
            record(level, imm, sp.getUUID().toString(), sp.getGameProfile().name(),
                "BREAK", beforeStr, afterStr, tool, nbt);
        });

        // 3. Capture placements, bucket pours (lava/water), flint & steel, fire charge, AND Inspector Wand clicks!
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!(world instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            if (Boolean.TRUE.equals(INTERNAL_WRITE.get())) return InteractionResult.PASS;
            ItemStack held = sp.getItemInHand(hand);
            BlockPos clicked = hitResult.getBlockPos();

            // Admin Inspector Wand:
            //  - Shift + ПКМ по блоку -> история изменений на этой точке
            //  - ПКМ по блоку -> точка 2 (pos2) для 3D-чертежа антигрифа (как Litematica)
            if (isInspectorWand(held) && isAdmin(level.getServer(), sp)) {
                if (hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS;
                if (sp.isShiftKeyDown()) {
                    sendBlockHistoryToAdmin(sp, level, clicked);
                    BlockPos adj = clicked.relative(hitResult.getDirection());
                    if (!level.getBlockState(adj).isAir()) {
                        sendBlockHistoryToAdmin(sp, level, adj);
                    }
                } else {
                    setZonePoint(level.getServer(), sp, level, clicked.immutable(), false);
                }
                return InteractionResult.SUCCESS;
            }

            if (MUTATION.get() != null || held.isEmpty()) return InteractionResult.PASS;
            Item item = held.getItem();
            String action = null;
            if (item instanceof BlockItem) {
                action = "PLACE";
            } else if (item == Items.LAVA_BUCKET) {
                action = "LAVA_POUR";
            } else if (item == Items.WATER_BUCKET) {
                action = "WATER_POUR";
            } else if (item instanceof FlintAndSteelItem || item instanceof FireChargeItem) {
                action = "FIRE_IGNITE";
            } else if (item instanceof BucketItem) {
                action = "PLACE";
            }
            if (action == null) return InteractionResult.PASS;
            if (inProtectedRift(level, clicked)) return InteractionResult.PASS;

            BlockPos adj = clicked.relative(hitResult.getDirection());
            List<BlockPos> watch = new ArrayList<>(4);
            watch.add(clicked.immutable());
            watch.add(adj.immutable());
            // Multi-block placements (doors, tall plants, beds) may also touch adj.above()
            watch.add(adj.above().immutable());

            List<BlockSnap> snaps = new ArrayList<>(watch.size());
            for (BlockPos bp : watch) {
                if (!level.isLoaded(bp)) continue;
                BlockState bs = level.getBlockState(bp);
                String nbt = captureBlockEntitySnbt(level, level.getBlockEntity(bp));
                snaps.add(new BlockSnap(bp, serializeState(bs), nbt));
            }
            synchronized (LOCK) {
                if (PENDING_USES.size() < 4096) {
                    PENDING_USES.add(new PendingUse(
                        level, sp.getUUID(), sp.getGameProfile().name(),
                        action, itemName(held), level.getGameTime(), snaps
                    ));
                }
            }
            return InteractionResult.PASS;
        });

        // 4. Server tick: flush deferred use-block diffs & render active preview particles
        ServerTickEvents.END_SERVER_TICK.register(GriefRollbackEngine::onTick);

        // 5. Register /cmgrief command suite for admins
        CommandRegistrationCallback.EVENT.register((disp, ctx, sel) -> {
            var root = Commands.literal("cmgrief")
                .requires(Commands.hasPermission(ADMIN_CHECK))
                .then(Commands.literal("wand").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    giveInspectorWand(sp);
                    return 1;
                }))
                .then(Commands.literal("pos1").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    setZonePoint(c.getSource().getServer(), sp, sp.level(), sp.blockPosition(), true);
                    return 1;
                }))
                .then(Commands.literal("pos2").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    setZonePoint(c.getSource().getServer(), sp, sp.level(), sp.blockPosition(), false);
                    return 1;
                }))
                .then(Commands.literal("ui").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    pushZoneBlueprint(c.getSource().getServer(), sp, true);
                    return 1;
                }))
                .then(Commands.literal("clear").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    clearZone(sp);
                    c.getSource().sendSuccess(() -> Component.literal("§7Выделение и 3D-чертёж антигрифа сняты."), false);
                    return 1;
                }))
                .then(Commands.literal("rollbackzone").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    RollbackResult res = rollbackSelectedZone(c.getSource().getServer(), sp);
                    c.getSource().sendSuccess(() -> Component.literal((res.ok() ? "§a" : "§c") + res.summary()), false);
                    return res.ok() ? 1 : 0;
                }))
                .then(Commands.literal("undo").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    RollbackResult res = undoLast(c.getSource().getServer(), sp);
                    c.getSource().sendSuccess(() -> Component.literal((res.ok() ? "§a" : "§c") + res.summary()), false);
                    return res.ok() ? 1 : 0;
                }))
                .then(Commands.literal("inspect")
                    .then(Commands.argument("player", StringArgument.word())
                        .executes(c -> {
                            ServerPlayer sp = c.getSource().getPlayerOrException();
                            sendPlayerReportToAdmin(c.getSource().getServer(), sp,
                                StringArgumentType.getString(c, "player"), 1440, 0, Mode.ALL);
                            return 1;
                        })
                        .then(Commands.argument("minutes", IntegerArgument.integer(1, 43200))
                            .executes(c -> {
                                ServerPlayer sp = c.getSource().getPlayerOrException();
                                sendPlayerReportToAdmin(c.getSource().getServer(), sp,
                                    StringArgumentType.getString(c, "player"),
                                    IntegerArgumentType.getInteger(c, "minutes"), 0, Mode.ALL);
                                return 1;
                            }))))
                .then(Commands.literal("preview")
                    .then(Commands.argument("player", StringArgument.word())
                        .then(Commands.argument("minutes", IntegerArgument.integer(1, 43200))
                            .then(Commands.argument("radius", IntegerArgument.integer(0, 512))
                                .executes(c -> {
                                    ServerPlayer sp = c.getSource().getPlayerOrException();
                                    String msg = startPreview(c.getSource().getServer(), sp,
                                        StringArgumentType.getString(c, "player"),
                                        IntegerArgumentType.getInteger(c, "minutes"),
                                        IntegerArgumentType.getInteger(c, "radius"), Mode.ALL);
                                    c.getSource().sendSuccess(() -> Component.literal("§e" + msg), false);
                                    return 1;
                                })))))
                .then(Commands.literal("rollback")
                    .then(Commands.argument("player", StringArgument.word())
                        .then(Commands.argument("minutes", IntegerArgument.integer(1, 43200))
                            .then(Commands.argument("radius", IntegerArgument.integer(0, 512))
                                .executes(c -> {
                                    ServerPlayer sp = c.getSource().getPlayerOrException();
                                    RollbackResult res = executeRollback(c.getSource().getServer(), sp,
                                        sp.getGameProfile().name(),
                                        StringArgumentType.getString(c, "player"),
                                        IntegerArgumentType.getInteger(c, "minutes"),
                                        IntegerArgumentType.getInteger(c, "radius"), Mode.ALL);
                                    c.getSource().sendSuccess(() -> Component.literal((res.ok() ? "§a" : "§c") + res.summary()), false);
                                    return res.ok() ? 1 : 0;
                                })))));
            disp.register(root);
        });
    }

    // ==================== EXPLOSION CAPTURE HOOK (called from BlastTrace) ====================

    public static final class MutationBatch {
        private final MutationBatch parent;
        private final ServerLevel level;
        private final String actorUuid, actorName, action, tool;
        private final long timeMs;
        private final Map<BlockPos, BlockSnap> before = new LinkedHashMap<>();
        private boolean overflow;
        private MutationBatch(ServerLevel level, String actorUuid, String actorName, String action, String tool) {
            this.parent = MUTATION.get();
            this.level = level;
            this.actorUuid = actorUuid;
            this.actorName = actorName;
            this.action = action;
            this.tool = tool;
            this.timeMs = System.currentTimeMillis();
        }
    }

    /** Vanilla action wrappers call this before any world edits. The mutation mixin captures actual writes,
     * including neighbor-driven removal of doors, carpets, torches and chest type transitions. */
    public static MutationBatch beginPlayerMutation(ServerLevel level, ServerPlayer player, ItemStack held,
                                                    BlockPos direct, boolean breaking) {
        if (level == null || player == null || Boolean.TRUE.equals(INTERNAL_WRITE.get())) return null;
        if (direct != null && inProtectedRift(level, direct)) return null;
        var current = MUTATION.get();
        if (current != null && current.level == level && current.actorUuid.equals(player.getUUID().toString()))
            return null; // Nested useItemOn -> useItem belongs to its outer action, not a second journal row.
        Item item = held == null || held.isEmpty() ? Items.AIR : held.getItem();
        String action = breaking ? "BREAK" : item == Items.LAVA_BUCKET ? "LAVA_POUR"
            : item == Items.WATER_BUCKET ? "WATER_POUR"
            : item instanceof FlintAndSteelItem || item instanceof FireChargeItem ? "FIRE_IGNITE"
            : item instanceof BlockItem || item instanceof BucketItem ? "PLACE" : "TOUCH";
        var batch = new MutationBatch(level, player.getUUID().toString(),
            player.getGameProfile().name(), action, itemName(held));
        MUTATION.set(batch);
        if (direct != null) captureMutation(level, direct);
        return batch;
    }

    /** Captures the first old state BEFORE a setBlock call, never reads or force-loads unrelated blocks. */
    public static void captureMutation(ServerLevel level, BlockPos pos) {
        MutationBatch batch = MUTATION.get();
        if (batch == null || batch.level != level || pos == null || Boolean.TRUE.equals(INTERNAL_WRITE.get())) return;
        if (!level.isLoaded(pos) || inProtectedRift(level, pos) || batch.before.containsKey(pos)) return;
        if (batch.before.size() >= MAX_ACTION_MUTATIONS) { batch.overflow = true; return; }
        BlockPos at = pos.immutable();
        batch.before.put(at, new BlockSnap(at, serializeState(level.getBlockState(at)),
            captureBlockEntitySnbt(level, level.getBlockEntity(at))));
    }

    public static void finishMutation(MutationBatch batch) {
        if (batch == null) return;
        if (MUTATION.get() != batch) throw new IllegalStateException("Grief mutation scope mismatch");
        if (batch.parent == null) MUTATION.remove(); else MUTATION.set(batch.parent);
        if (batch.overflow) System.err.println("COPIMINE_GRIEF_CAPTURE_OVERFLOW action=" + batch.action);
        for (BlockSnap old : batch.before.values()) {
            if (!batch.level.isLoaded(old.pos)) continue;
            String after = serializeState(batch.level.getBlockState(old.pos));
            if (old.stateStr.equals(after)) continue;
            String action = batch.action;
            if ("PLACE".equals(action)) {
                if (isAirState(after)) action = "BREAK";
                else if (shortBlock(old.stateStr).equals(shortBlock(after))) action = "TOUCH";
            }
            recordAt(batch.level, old.pos, batch.timeMs, batch.actorUuid, batch.actorName, action,
                old.stateStr, after, batch.tool, old.nbtStr);
        }
    }

    public static record BlastCapture(
        ServerLevel level, BlockPos pos, String actorUuid, String actorName,
        String tool, String beforeState, String beforeNbt, MutationBatch batch
    ) {}

    public static BlastCapture beginBlastCapture(ServerLevel level, BlockPos pos, Explosion explosion) {
        if (level == null || pos == null || Boolean.TRUE.equals(INTERNAL_WRITE.get())) return null;
        if (!level.isLoaded(pos) || inProtectedRift(level, pos)) return null;
        BlockState before = level.getBlockState(pos);
        if (before.isAir()) return null;

        String actorUuid = "";
        String actorName = "";
        String tool = "explosion";
        if (explosion != null) {
            LivingEntity indirect = explosion.getIndirectSourceEntity();
            Entity direct = explosion.getDirectSourceEntity();
            if (indirect instanceof ServerPlayer sp) {
                actorUuid = sp.getUUID().toString();
                actorName = sp.getGameProfile().name();
            } else if (indirect != null) {
                actorName = "#" + entityCauseName(indirect);
            }
            if (direct instanceof PrimedTnt) tool = "tnt";
            else if (direct instanceof Creeper || indirect instanceof Creeper) tool = "creeper";
            else if (direct != null) tool = entityCauseName(direct);
            else if (indirect != null) tool = entityCauseName(indirect);
            if (actorName.isEmpty()) actorName = "#" + tool;
        }
        String nbt = captureBlockEntitySnbt(level, level.getBlockEntity(pos));
        var batch = new MutationBatch(level, actorUuid, actorName, "EXPLOSION", tool);
        MUTATION.set(batch);
        // Direct block entities may emit or clear contents before the first setBlock.
        BlockPos at = pos.immutable();
        batch.before.put(at, new BlockSnap(at, serializeState(before), nbt));
        return new BlastCapture(level, at, actorUuid, actorName, tool, serializeState(before), nbt, batch);
    }

    public static void finishBlastCapture(BlastCapture cap) {
        if (cap != null) finishMutation(cap.batch);
    }

    /** Direct helper for server trials and tests to record/simulate events cleanly. */
    public static void recordDirect(ServerLevel level, BlockPos pos, String actorUuid, String actorName,
                                    String action, BlockState before, BlockState after, String tool, String beforeNbt) {
        recordAt(level, pos, System.currentTimeMillis(), actorUuid, actorName, action, serializeState(before), serializeState(after),
            tool == null ? "" : tool, beforeNbt == null ? "" : beforeNbt);
    }

    /** Timestamp-aware direct helper for automated multi-burst spike detection trials. */
    public static void recordDirectAtTime(ServerLevel level, BlockPos pos, long timeMs, String actorUuid, String actorName,
                                          String action, BlockState before, BlockState after, String tool, String beforeNbt) {
        recordAt(level, pos, timeMs, actorUuid, actorName, action, serializeState(before), serializeState(after),
            tool == null ? "" : tool, beforeNbt == null ? "" : beforeNbt);
    }

    private static void onTick(MinecraftServer server) {
        // 1. Flush pending UseBlock diffs (check 1 tick later when placement/lava/fire settled)
        List<PendingUse> ready = null;
        synchronized (LOCK) {
            if (!PENDING_USES.isEmpty()) {
                ready = new ArrayList<>();
                var it = PENDING_USES.iterator();
                while (it.hasNext()) {
                    PendingUse pu = it.next();
                    if (pu.level.getGameTime() >= pu.createdTick) {
                        ready.add(pu);
                        it.remove();
                    }
                }
            }
        }
        if (ready != null) {
            for (PendingUse pu : ready) {
                for (BlockSnap snap : pu.snaps) {
                    if (!pu.level.isLoaded(snap.pos)) continue;
                    String afterStr = serializeState(pu.level.getBlockState(snap.pos));
                    if (!afterStr.equals(snap.stateStr)) {
                        record(pu.level, snap.pos, pu.actorUuid.toString(), pu.actorName,
                            pu.action, snap.stateStr, afterStr, pu.tool, snap.nbtStr);
                    }
                }
            }
        }

        // 2. Render particle previews every 10 ticks
        int tick = server.getTickCount();
        if (tick % 10 == 0 && !PREVIEWS.isEmpty()) {
            var it = PREVIEWS.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                PreviewHighlight ph = e.getValue();
                ServerPlayer admin = server.getPlayerList().getPlayer(e.getKey());
                if (admin == null || tick >= ph.expireTick || admin.level() != ph.level) {
                    it.remove();
                    continue;
                }
                int shown = 0;
                for (BlockPos bp : ph.restorePts) {
                    if (shown++ > 120) break;
                    ph.level.sendParticles(admin, ParticleTypes.HAPPY_VILLAGER, true, false,
                        bp.getX() + 0.5, bp.getY() + 0.6, bp.getZ() + 0.5, 2, 0.25, 0.25, 0.25, 0.0);
                }
                for (BlockPos bp : ph.removePts) {
                    if (shown++ > 220) break;
                    ph.level.sendParticles(admin, ParticleTypes.FLAME, true, false,
                        bp.getX() + 0.5, bp.getY() + 0.6, bp.getZ() + 0.5, 2, 0.25, 0.25, 0.25, 0.0);
                }
            }
        }
    }

    // ==================== STORAGE & INDEXING ====================

    private static void record(ServerLevel level, BlockPos pos, String actorUuid, String actorName,
                               String action, String beforeState, String afterState, String tool, String beforeNbt) {
        recordAt(level, pos, System.currentTimeMillis(), actorUuid, actorName, action, beforeState, afterState, tool, beforeNbt);
    }

    private static void recordAt(ServerLevel level, BlockPos pos, long timeMs, String actorUuid, String actorName,
                                 String action, String beforeState, String afterState, String tool, String beforeNbt) {
        if (level == null || pos == null) return;
        String dim = level.dimension().identifier().toString();
        String safeNbt = beforeNbt != null && beforeNbt.length() <= MAX_NBT_CHARS ? beforeNbt : "";
        GriefEvent ev = new GriefEvent(
            SEQ.getAndIncrement(),
            timeMs,
            dim,
            pos.getX(), pos.getY(), pos.getZ(),
            actorUuid == null ? "" : actorUuid,
            actorName == null ? "" : actorName,
            action,
            beforeState == null ? "minecraft:air" : beforeState,
            afterState == null ? "minecraft:air" : afterState,
            tool == null ? "" : tool,
            safeNbt
        );
        synchronized (LOCK) {
            indexEventLocked(ev);
            appendDiskLocked(ev);
        }
    }

    private static void indexEventLocked(GriefEvent ev) {
        TIMELINE.addLast(ev);
        while (TIMELINE.size() > MAX_MEMORY_EVENTS) {
            GriefEvent drop = TIMELINE.pollFirst();
            if (drop != null) {
                String pk = posKey(drop.dim, drop.x, drop.y, drop.z);
                var q = BY_POS.get(pk);
                if (q != null) {
                    q.remove(drop);
                    if (q.isEmpty()) BY_POS.remove(pk);
                }
            }
        }
        if (!ev.actorName.isEmpty()) {
            BY_ACTOR_LOW.computeIfAbsent(ev.actorName.toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(ev);
        }
        if (!ev.actorUuid.isEmpty()) {
            BY_ACTOR_LOW.computeIfAbsent(ev.actorUuid.toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(ev);
        }
        ArrayDeque<GriefEvent> posQ = BY_POS.computeIfAbsent(posKey(ev.dim, ev.x, ev.y, ev.z), k -> new ArrayDeque<>());
        posQ.addLast(ev);
        while (posQ.size() > 32) posQ.pollFirst();
    }

    private static void appendDiskLocked(GriefEvent ev) {
        Path f = logFile;
        if (f == null) return;
        try {
            if (Files.exists(f) && Files.size(f) > MAX_LOG_BYTES) {
                Path rotated = f.resolveSibling("grief-v2-prev.jsonl");
                Files.deleteIfExists(rotated);
                Files.move(f, rotated);
            }
            try (BufferedWriter bw = Files.newBufferedWriter(f, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                bw.write(GSON.toJson(ev));
                bw.newLine();
            }
        } catch (IOException ignored) {}
    }

    private static void loadFromDisk(Path f) {
        synchronized (LOCK) {
            TIMELINE.clear();
            BY_ACTOR_LOW.clear();
            BY_POS.clear();
            if (f == null || !Files.isRegularFile(f)) return;
            long maxSeq = 0;
            try (BufferedReader br = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.isBlank()) continue;
                    try {
                        GriefEvent ev = GSON.fromJson(line, GriefEvent.class);
                        if (ev != null && ev.dim != null && ev.action != null) {
                            indexEventLocked(ev);
                            if (ev.seq > maxSeq) maxSeq = ev.seq;
                        }
                    } catch (Throwable ignored) {}
                }
            } catch (IOException ignored) {}
            SEQ.set(maxSeq + 1);
        }
    }

    // ==================== SMART ROLLBACK PLANNING & EXECUTION ====================

    public static RollbackPlan buildPlan(MinecraftServer server, String actorQuery, int windowMinutes,
                                         ServerLevel filterLevel, BlockPos center, int radius, Mode mode) {
        long cutoffMs = windowMinutes > 0 ? (System.currentTimeMillis() - windowMinutes * 60_000L) : 0L;
        String filterDim = filterLevel != null ? filterLevel.dimension().identifier().toString() : "";
        String qLow = actorQuery == null ? "" : actorQuery.trim().toLowerCase(Locale.ROOT);
        long rSq = radius > 0 ? (long) radius * radius : Long.MAX_VALUE;

        List<GriefEvent> matched = new ArrayList<>();
        synchronized (LOCK) {
            List<GriefEvent> src = qLow.isEmpty() ? new ArrayList<>(TIMELINE) : BY_ACTOR_LOW.getOrDefault(qLow, List.of());
            for (GriefEvent ev : src) {
                if ("RESTORE".equals(ev.action) || "UNDO".equals(ev.action)) continue;
                if (cutoffMs > 0 && ev.timeMs < cutoffMs) continue;
                if (!filterDim.isEmpty() && !filterDim.equals(ev.dim)) continue;
                if (center != null && radius > 0) {
                    long dx = ev.x - center.getX(), dy = ev.y - center.getY(), dz = ev.z - center.getZ();
                    if (dx * dx + dy * dy + dz * dz > rSq) continue;
                }
                if (mode == Mode.DAMAGE && !ev.isDamage()) continue;
                if (mode == Mode.HAZARDS && !ev.isHazard() && !ev.isPlacement()) continue;
                matched.add(ev);
            }
        }

        // Collapse per block coordinate to the EARLIEST matching event's beforeState (restores pre-grief state!)
        // If multiple actors edited the same block, we revert back to right before THIS actor's first change in the window.
        Map<String, GriefEvent> earliestByPos = new LinkedHashMap<>();
        int broken = 0, placed = 0, explosions = 0, hazards = 0, containers = 0, skippedProt = 0;
        long sumX = 0, sumY = 0, sumZ = 0;
        String hotDim = "";
        int hotCount = 0;

        for (GriefEvent ev : matched) {
            if ("BREAK".equals(ev.action)) broken++;
            else if ("EXPLOSION".equals(ev.action)) explosions++;
            else if (ev.isHazard()) hazards++;
            else if ("PLACE".equals(ev.action)) placed++;

            String pk = posKey(ev.dim, ev.x, ev.y, ev.z);
            GriefEvent existing = earliestByPos.get(pk);
            if (existing == null || ev.seq < existing.seq) {
                earliestByPos.put(pk, ev);
            }
        }

        List<RollbackStep> steps = new ArrayList<>();
        for (GriefEvent ev : earliestByPos.values()) {
            if (steps.size() >= MAX_ROLLBACK_BLOCKS) break;
            if (isProtectedState(ev.beforeState) || isProtectedState(ev.afterState)) {
                skippedProt++;
                continue;
            }
            if (!ev.beforeNbt.isEmpty()) containers++;
            boolean clearHazard = isAirState(ev.beforeState) && !isAirState(ev.afterState);
            steps.add(new RollbackStep(ev, ev.beforeState, ev.beforeNbt, clearHazard));
            if (hotDim.isEmpty()) hotDim = ev.dim;
            if (hotDim.equals(ev.dim)) {
                sumX += ev.x; sumY += ev.y; sumZ += ev.z; hotCount++;
            }
        }

        BlockPos hotspot = hotCount > 0
            ? new BlockPos((int) Math.round(sumX / (double) hotCount), (int) Math.round(sumY / (double) hotCount), (int) Math.round(sumZ / (double) hotCount))
            : null;
        return new RollbackPlan(
            actorQuery == null ? "" : actorQuery, windowMinutes, radius, mode,
            steps, broken, placed, explosions, hazards, containers, skippedProt, hotDim, hotspot
        );
    }

    public static String startPreview(MinecraftServer server, ServerPlayer admin, String actorQuery,
                                      int windowMinutes, int radius, Mode mode) {
        ServerLevel lvl = radius > 0 ? admin.level() : null;
        BlockPos center = radius > 0 ? admin.blockPosition() : null;
        RollbackPlan plan = buildPlan(server, actorQuery, windowMinutes, lvl, center, radius, mode);
        if (plan.steps.isEmpty()) {
            return "За период (" + formatWindow(windowMinutes) + ") для «" + actorQuery + "» блоков к откату не найдено.";
        }
        List<BlockPos> restorePts = new ArrayList<>();
        List<BlockPos> removePts = new ArrayList<>();
        ServerLevel showLvl = resolveLevel(server, plan.hotspotDim);
        if (showLvl == null) showLvl = admin.level();
        String showDim = showLvl.dimension().identifier().toString();
        for (RollbackStep st : plan.steps) {
            if (!showDim.equals(st.source.dim)) continue;
            if (st.isClearHazard) removePts.add(st.source.pos());
            else restorePts.add(st.source.pos());
        }
        PREVIEWS.put(admin.getUUID(), new PreviewHighlight(showLvl, server.getTickCount() + 400L, restorePts, removePts));
        String hs = plan.hotspot != null ? (" · Очаг: " + plan.hotspot.getX() + " " + plan.hotspot.getY() + " " + plan.hotspot.getZ()) : "";
        return "Предпросмотр (" + actorQuery + ", " + formatWindow(windowMinutes) + "): "
            + plan.steps.size() + " блоков (сломано " + plan.brokenCount + ", взрывы " + plan.explosionCount
            + ", лава/огонь " + plan.hazardCount + ", поставлено " + plan.placedCount
            + ", сундуков/NBT " + plan.containerCount + ")" + hs + " · Подсветка 20с.";
    }

    public static RollbackResult executeRollback(MinecraftServer server, ServerPlayer admin, String adminLabel,
                                                 String actorQuery, int windowMinutes, int radius, Mode mode) {
        ServerLevel filterLvl = (admin != null && radius > 0) ? admin.level() : null;
        BlockPos center = (admin != null && radius > 0) ? admin.blockPosition() : null;
        RollbackPlan plan = buildPlan(server, actorQuery, windowMinutes, filterLvl, center, radius, mode);
        if (plan.steps.isEmpty()) {
            return new RollbackResult(false,
                "Нет блоков для отката («" + actorQuery + "», " + formatWindow(windowMinutes) + ").",
                0, 0, 0, 0, null);
        }

        // Two-pass dependency ordering:
        // Pass 1: Clear griefed lava/fire/water/placed blocks FIRST, then place solid/structural blocks (bottom-to-top).
        // Pass 2: Place attached/fragile blocks (doors, torches, signs, ladders, redstone, crops) & restore BlockEntity NBT!
        List<RollbackStep> pass1 = new ArrayList<>();
        List<RollbackStep> pass2 = new ArrayList<>();
        for (RollbackStep st : plan.steps) {
            BlockState target = parseState(st.targetState);
            if (target == null) continue;
            if (!st.isClearHazard && isAttachedOrFragile(target)) pass2.add(st);
            else pass1.add(st);
        }
        // Pass 1: clear hazards first, then bottom-to-top Y order
        pass1.sort(Comparator
            .comparing((RollbackStep s) -> !s.isClearHazard)
            .thenComparingInt(s -> s.source.y));
        // Pass 2: bottom-to-top Y order (so lower half of doors/beds goes before upper half!)
        pass2.sort(Comparator.comparingInt(s -> s.source.y));

        List<UndoBlock> undoBlocks = new ArrayList<>(plan.steps.size());
        int restored = 0, cleared = 0, restoredContainers = 0, skipped = plan.skippedProtected;

        INTERNAL_WRITE.set(Boolean.TRUE);
        try {
            for (List<RollbackStep> pass : List.of(pass1, pass2)) {
                for (RollbackStep st : pass) {
                    ServerLevel lvl = resolveLevel(server, st.source.dim);
                    if (lvl == null) { skipped++; continue; }
                    BlockPos bp = st.source.pos();
                    if (!lvl.isLoaded(bp) || inProtectedRift(lvl, bp)) { skipped++; continue; }
                    BlockState cur = lvl.getBlockState(bp);
                    if (isProtectedState(serializeState(cur))) { skipped++; continue; }
                    BlockState target = parseState(st.targetState);
                    if (target == null) { skipped++; continue; }

                    String curStr = serializeState(cur);
                    String curNbt = captureBlockEntitySnbt(lvl, lvl.getBlockEntity(bp));
                    if (curStr.equals(st.targetState) && (st.targetNbt.isEmpty() || st.targetNbt.equals(curNbt))) {
                        continue;
                    }
                    undoBlocks.add(new UndoBlock(st.source.dim, bp.getX(), bp.getY(), bp.getZ(), curStr, curNbt));

                    if (!cur.equals(target)) lvl.setBlock(bp, target, ROLLBACK_FLAGS);
                    if (!lvl.getBlockState(bp).equals(target)) {
                        undoBlocks.removeLast(); skipped++; continue;
                    }
                    if (!st.targetNbt.isEmpty() && restoreBlockEntitySnbt(lvl, bp, st.targetNbt)) {
                        restoredContainers++;
                    }
                    if (st.isClearHazard) cleared++;
                    else restored++;

                    record(lvl, bp, admin != null ? admin.getUUID().toString() : "web", adminLabel,
                        "RESTORE", curStr, st.targetState, "rollback:" + actorQuery, curNbt);
                }
            }
        } finally {
            INTERNAL_WRITE.set(Boolean.FALSE);
        }

        if (admin != null && !undoBlocks.isEmpty()) {
            UNDO_STACK.put(admin.getUUID(), new UndoBatch(System.currentTimeMillis(), actorQuery, undoBlocks));
            PREVIEWS.remove(admin.getUUID());
        }
        String hs = plan.hotspot != null ? (" · Очаг " + plan.hotspot.getX() + " " + plan.hotspot.getY() + " " + plan.hotspot.getZ()) : "";
        String msg = "Откат «" + actorQuery + "» выполнен: восстановлено " + restored
            + ", убрано " + cleared
            + (restoredContainers > 0 ? (", сундуков/NBT: " + restoredContainers) : "")
            + (skipped > 0 ? (", пропущено: " + skipped) : "") + hs;
        return new RollbackResult(true, msg, restored, cleared, restoredContainers, skipped, plan.hotspot);
    }

    public static RollbackResult undoLast(MinecraftServer server, ServerPlayer admin) {
        if (admin == null) return new RollbackResult(false, "Нет администратора.", 0, 0, 0, 0, null);
        UndoBatch batch = UNDO_STACK.remove(admin.getUUID());
        if (batch == null || batch.blocks.isEmpty()) {
            return new RollbackResult(false, "Нет последнего отката для отмены.", 0, 0, 0, 0, null);
        }
        int reverted = 0, nbtRestored = 0, skipped = 0;
        INTERNAL_WRITE.set(Boolean.TRUE);
        try {
            for (int i = batch.blocks.size() - 1; i >= 0; i--) {
                UndoBlock ub = batch.blocks.get(i);
                ServerLevel lvl = resolveLevel(server, ub.dim);
                if (lvl == null) { skipped++; continue; }
                BlockPos bp = new BlockPos(ub.x, ub.y, ub.z);
                if (!lvl.isLoaded(bp) || inProtectedRift(lvl,bp)) { skipped++; continue; }
                BlockState target = parseState(ub.stateStr);
                if (target == null || isProtectedState(ub.stateStr)) { skipped++; continue; }
                BlockState previous=lvl.getBlockState(bp);
                String prevStr=serializeState(previous);
                if (isProtectedState(prevStr)) { skipped++; continue; }
                String prevNbt=captureBlockEntitySnbt(lvl,lvl.getBlockEntity(bp));
                if (!previous.equals(target)) lvl.setBlock(bp, target, ROLLBACK_FLAGS);
                if (!lvl.getBlockState(bp).equals(target)) { skipped++; continue; }
                if (!ub.nbtStr.isEmpty() && restoreBlockEntitySnbt(lvl, bp, ub.nbtStr)) {
                    nbtRestored++;
                }
                reverted++;
                record(lvl, bp, admin.getUUID().toString(), admin.getGameProfile().name(),
                    "UNDO", prevStr, ub.stateStr, "undo:" + batch.targetName, prevNbt);
            }
        } finally {
            INTERNAL_WRITE.set(Boolean.FALSE);
        }
        return new RollbackResult(true,
            "Отмена отката «" + batch.targetName + "»: возвращено " + reverted + " блоков"
                + (nbtRestored > 0 ? (" (NBT: " + nbtRestored + ")") : "") + ".",
            reverted, 0, nbtRestored, skipped, null);
    }

    // ==================== REPORTING, CHAT INSPECTION & BRIDGE JSON ====================

    public static String shortSummaryForToast(MinecraftServer server, String actorQuery, int windowMinutes,
                                              ServerLevel lvl, BlockPos center, int radius, Mode mode) {
        RollbackPlan plan = buildPlan(server, actorQuery, windowMinutes, radius > 0 ? lvl : null, radius > 0 ? center : null, radius, mode);
        if (plan.steps.isEmpty()) {
            return actorQuery + " (" + formatWindow(windowMinutes) + "): нарушений/изменений блоков не найдено.";
        }
        String hs = plan.hotspot != null ? (" · Очаг " + plan.hotspot.getX() + "," + plan.hotspot.getY() + "," + plan.hotspot.getZ()) : "";
        return actorQuery + " (" + formatWindow(windowMinutes) + "): " + plan.steps.size() + " бл. "
            + "[слом:" + plan.brokenCount + " взр:" + plan.explosionCount + " лава/ог:" + plan.hazardCount
            + " пост:" + plan.placedCount + " сунд:" + plan.containerCount + "]" + hs;
    }

    public static boolean teleportToHotspot(MinecraftServer server, ServerPlayer admin, String actorQuery, int windowMinutes) {
        RollbackPlan plan = buildPlan(server, actorQuery, windowMinutes, null, null, 0, Mode.ALL);
        if (plan.hotspot == null) return false;
        ServerLevel lvl = resolveLevel(server, plan.hotspotDim);
        if (lvl == null) return false;
        admin.teleportTo(lvl, plan.hotspot.getX() + 0.5, plan.hotspot.getY() + 2.0, plan.hotspot.getZ() + 0.5,
            Set.of(), admin.getYRot(), admin.getXRot(), false);
        return true;
    }

    public static void sendPlayerReportToAdmin(MinecraftServer server, ServerPlayer admin, String actorQuery,
                                               int windowMinutes, int radius, Mode mode) {
        JsonObject rep = inspectPlayerJson(server, actorQuery, windowMinutes,
            radius > 0 ? admin.level() : null, radius > 0 ? admin.blockPosition() : null, radius, 14);
        int total = rep.get("totalEvents").getAsInt();
        admin.sendSystemMessage(Component.literal("§8§m----------------------------------------"));
        admin.sendSystemMessage(Component.literal("§6[Гриф·Аудит] §f" + actorQuery + " §7(" + formatWindow(windowMinutes)
            + (radius > 0 ? (", r=" + radius) : ", весь мир") + ")"));
        if (total == 0) {
            admin.sendSystemMessage(Component.literal("§7Записей об изменении блоков не найдено."));
            admin.sendSystemMessage(Component.literal("§8§m----------------------------------------"));
            return;
        }
        admin.sendSystemMessage(Component.literal(
            "§cСломано: §f" + rep.get("broken").getAsInt()
            + "  §4Взрывы: §f" + rep.get("explosions").getAsInt()
            + "  §6Лава/Огонь: §f" + rep.get("hazards").getAsInt()
            + "  §eПоставлено: §f" + rep.get("placed").getAsInt()
            + "  §bСундуки/NBT: §f" + rep.get("containers").getAsInt()
        ));
        String tools = rep.get("toolsSummary").getAsString();
        if (!tools.isEmpty()) {
            admin.sendSystemMessage(Component.literal("§7Чем: §f" + tools));
        }
        String topBlocks = rep.get("topBlocksSummary").getAsString();
        if (!topBlocks.isEmpty()) {
            admin.sendSystemMessage(Component.literal("§7Что затронуто: §f" + topBlocks));
        }
        if (rep.has("hotspot") && rep.get("hotspot").isJsonObject()) {
            JsonObject hs = rep.getAsJsonObject("hotspot");
            int hx = hs.get("x").getAsInt(), hy = hs.get("y").getAsInt(), hz = hs.get("z").getAsInt();
            String cmd = "/tp " + admin.getGameProfile().name() + " " + hx + " " + (hy + 2) + " " + hz;
            admin.sendSystemMessage(Component.literal("§aОчаг грифа: §f" + shortDim(hs.get("dim").getAsString())
                + " (" + hx + ", " + hy + ", " + hz + ") ")
                .append(Component.literal("§b[ТП туда]").setStyle(Style.EMPTY
                    .withClickEvent(new ClickEvent.RunCommand(cmd))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("Телепортироваться к очагу грифа"))))));
        }
        JsonArray entries = rep.getAsJsonArray("recent");
        for (int i = 0; i < Math.min(10, entries.size()); i++) {
            JsonObject e = entries.get(i).getAsJsonObject();
            String ts = TS_FMT.format(Instant.ofEpochMilli(e.get("timeMs").getAsLong()));
            String act = actionRu(e.get("action").getAsString());
            String blk = shortBlock(e.get("action").getAsString().equals("PLACE")
                ? e.get("afterBlock").getAsString() : e.get("beforeBlock").getAsString());
            String tool = shortBlock(e.get("tool").getAsString());
            int ex = e.get("x").getAsInt(), ey = e.get("y").getAsInt(), ez = e.get("z").getAsInt();
            boolean hasNbt = e.get("hasNbt").getAsBoolean();
            String tpCmd = "/tp " + admin.getGameProfile().name() + " " + ex + " " + (ey + 1) + " " + ez;
            admin.sendSystemMessage(Component.literal("§7" + ts + " §f" + act + " §e" + blk
                + (hasNbt ? " §b[лут]" : "")
                + (tool.isEmpty() ? "" : " §7(" + tool + ") ")
                + "§8[" + ex + "," + ey + "," + ez + "] ")
                .append(Component.literal("§a[ТП]").setStyle(Style.EMPTY
                    .withClickEvent(new ClickEvent.RunCommand(tpCmd))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("ТП к " + ex + " " + ey + " " + ez))))));
        }
        admin.sendSystemMessage(Component.literal("§8§m----------------------------------------"));
    }

    public static void sendBlockHistoryToAdmin(ServerPlayer admin, ServerLevel level, BlockPos pos) {
        String pk = posKey(level.dimension().identifier().toString(), pos.getX(), pos.getY(), pos.getZ());
        List<GriefEvent> rows;
        synchronized (LOCK) {
            ArrayDeque<GriefEvent> q = BY_POS.get(pk);
            rows = q == null ? List.of() : new ArrayList<>(q);
        }
        admin.sendSystemMessage(Component.literal("§6[Инспектор] §fБлок " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ()
            + " §7(" + shortBlock(serializeState(level.getBlockState(pos))) + ")"));
        if (rows.isEmpty()) {
            admin.sendSystemMessage(Component.literal("§7Изменений на этой точке в журнале R127 нет."));
            return;
        }
        int shown = 0;
        for (int i = rows.size() - 1; i >= 0 && shown < 8; i--, shown++) {
            GriefEvent ev = rows.get(i);
            String ts = TS_FMT.format(Instant.ofEpochMilli(ev.timeMs));
            admin.sendSystemMessage(Component.literal(
                "§7" + ts + " §a" + ev.actorName + " §f" + actionRu(ev.action)
                + " §e" + shortBlock(ev.beforeState) + " §7→ §e" + shortBlock(ev.afterState)
                + (ev.tool.isEmpty() ? "" : " §7[" + shortBlock(ev.tool) + "]")
                + (!ev.beforeNbt.isEmpty() ? " §b[NBT сохранён]" : "")
            ));
        }
    }

    public static JsonObject inspectPlayerJson(MinecraftServer server, String actorQuery, int windowMinutes,
                                               ServerLevel filterLevel, BlockPos center, int radius, int limit) {
        long cutoffMs = windowMinutes > 0 ? (System.currentTimeMillis() - windowMinutes * 60_000L) : 0L;
        String filterDim = filterLevel != null ? filterLevel.dimension().identifier().toString() : "";
        String qLow = actorQuery == null ? "" : actorQuery.trim().toLowerCase(Locale.ROOT);
        long rSq = radius > 0 ? (long) radius * radius : Long.MAX_VALUE;
        int cap = Math.clamp(limit <= 0 ? 60 : limit, 1, 250);

        List<GriefEvent> matched = new ArrayList<>();
        synchronized (LOCK) {
            List<GriefEvent> src = qLow.isEmpty() ? new ArrayList<>(TIMELINE) : BY_ACTOR_LOW.getOrDefault(qLow, List.of());
            for (GriefEvent ev : src) {
                if ("RESTORE".equals(ev.action) || "UNDO".equals(ev.action)) continue;
                if (cutoffMs > 0 && ev.timeMs < cutoffMs) continue;
                if (!filterDim.isEmpty() && !filterDim.equals(ev.dim)) continue;
                if (center != null && radius > 0) {
                    long dx = ev.x - center.getX(), dy = ev.y - center.getY(), dz = ev.z - center.getZ();
                    if (dx * dx + dy * dy + dz * dz > rSq) continue;
                }
                matched.add(ev);
            }
        }

        int broken = 0, placed = 0, explosions = 0, hazards = 0, containers = 0;
        Map<String, Integer> toolsMap = new HashMap<>();
        Map<String, Integer> blocksMap = new HashMap<>();
        long sumX = 0, sumY = 0, sumZ = 0;
        String hotDim = "";
        int hotCnt = 0;

        for (GriefEvent ev : matched) {
            if ("BREAK".equals(ev.action)) broken++;
            else if ("EXPLOSION".equals(ev.action)) explosions++;
            else if (ev.isHazard()) hazards++;
            else if ("PLACE".equals(ev.action)) placed++;
            if (!ev.beforeNbt.isEmpty()) containers++;
            if (!ev.tool.isEmpty()) toolsMap.merge(shortBlock(ev.tool), 1, Integer::sum);
            String blk = shortBlock("PLACE".equals(ev.action) ? ev.afterState : ev.beforeState);
            if (!blk.isEmpty() && !"air".equals(blk)) blocksMap.merge(blk, 1, Integer::sum);
            if (hotDim.isEmpty()) hotDim = ev.dim;
            if (hotDim.equals(ev.dim)) { sumX += ev.x; sumY += ev.y; sumZ += ev.z; hotCnt++; }
        }

        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.addProperty("query", actorQuery == null ? "" : actorQuery);
        out.addProperty("windowMinutes", windowMinutes);
        out.addProperty("totalEvents", matched.size());
        out.addProperty("broken", broken);
        out.addProperty("placed", placed);
        out.addProperty("explosions", explosions);
        out.addProperty("hazards", hazards);
        out.addProperty("containers", containers);
        out.addProperty("toolsSummary", topEntries(toolsMap, 5));
        out.addProperty("topBlocksSummary", topEntries(blocksMap, 6));
        if (hotCnt > 0) {
            JsonObject hs = new JsonObject();
            hs.addProperty("dim", hotDim);
            hs.addProperty("x", (int) Math.round(sumX / (double) hotCnt));
            hs.addProperty("y", (int) Math.round(sumY / (double) hotCnt));
            hs.addProperty("z", (int) Math.round(sumZ / (double) hotCnt));
            out.add("hotspot", hs);
        }
        JsonArray recent = new JsonArray();
        for (int i = matched.size() - 1; i >= Math.max(0, matched.size() - cap); i--) {
            GriefEvent ev = matched.get(i);
            JsonObject row = new JsonObject();
            row.addProperty("seq", ev.seq);
            row.addProperty("timeMs", ev.timeMs);
            row.addProperty("dim", shortDim(ev.dim));
            row.addProperty("x", ev.x);
            row.addProperty("y", ev.y);
            row.addProperty("z", ev.z);
            row.addProperty("actorUuid", ev.actorUuid);
            row.addProperty("actorName", ev.actorName);
            row.addProperty("action", ev.action);
            row.addProperty("beforeBlock", shortBlock(ev.beforeState));
            row.addProperty("afterBlock", shortBlock(ev.afterState));
            row.addProperty("tool", shortBlock(ev.tool));
            row.addProperty("hasNbt", !ev.beforeNbt.isEmpty());
            recent.add(row);
        }
        out.add("recent", recent);
        return out;
    }

    public static void giveInspectorWand(ServerPlayer admin) {
        ItemStack wand = new ItemStack(Items.BLAZE_ROD, 1);
        wand.set(DataComponents.CUSTOM_NAME, Component.literal("§6Жезл инспектора грифа"));
        if (!admin.getInventory().add(wand)) {
            admin.spawnAtLocation(admin.level(), wand);
        }
        admin.sendSystemMessage(Component.literal(
            "§aВыдан «Жезл инспектора грифа». §7ЛКМ=точка 1, ПКМ=точка 2 (3D-чертёж + авто-поиск грифа), "
            + "Shift+ПКМ по блоку=история, Shift+ПКМ в воздух или /cmgrief ui=шкала времени. /cmgrief clear — снять выделение."
        ));
    }

    // ==================== R128 3D ZONE BLUEPRINT, AUTO-SPIKE & TIMELINE ROLLBACK ====================

    public static void setZonePoint(MinecraftServer server, ServerPlayer admin, ServerLevel level, BlockPos pos, boolean isFirst) {
        if (admin == null || level == null || pos == null) return;
        String dim = level.dimension().identifier().toString();
        ZoneSelection z = ZONES.computeIfAbsent(admin.getUUID(), k -> new ZoneSelection());
        if (!dim.equals(z.dim)) {
            z.dim = dim;
            z.pos1 = null;
            z.pos2 = null;
            z.manualTime = false;
            z.targetTimeMs = 0L;
        }
        if (isFirst) z.pos1 = pos.immutable();
        else z.pos2 = pos.immutable();
        z.visible = true;
        z.manualTime = false; // Re-run auto-spike detection on new zone bounds

        admin.sendSystemMessage(Component.literal(
            (isFirst ? "§b[Антигриф] Точка 1: §f" : "§6[Антигриф] Точка 2: §f")
            + pos.getX() + ", " + pos.getY() + ", " + pos.getZ()
        ));
        pushZoneBlueprint(server, admin, false);
    }

    public static void clearZone(ServerPlayer admin) {
        if (admin == null) return;
        ZONES.remove(admin.getUUID());
        if (ServerPlayNetworking.canSend(admin, GriefBlueprintWire.BlueprintFrame.ID)) {
            ServerPlayNetworking.send(admin, GriefBlueprintWire.BlueprintFrame.clear());
        }
    }

    public static void handleZoneAction(ServerPlayer admin, GriefBlueprintWire.ZoneAction action) {
        if (admin == null || action == null) return;
        MinecraftServer server = admin.level().getServer();
        if (!isAdmin(server, admin)) return;
        ZoneSelection z = ZONES.computeIfAbsent(admin.getUUID(), k -> new ZoneSelection());
        switch (action.action()) {
            case "SET_TIME" -> {
                z.targetTimeMs = Math.max(0L, action.timeMs());
                z.manualTime = true;
                pushZoneBlueprint(server, admin, false);
            }
            case "AUTO_SPIKE" -> {
                z.manualTime = false;
                pushZoneBlueprint(server, admin, false);
            }
            case "SET_ACTOR" -> {
                z.actorFilter = action.value().trim();
                z.manualTime = false;
                pushZoneBlueprint(server, admin, false);
            }
            case "SET_MODE" -> {
                z.mode = Mode.parse(action.value());
                pushZoneBlueprint(server, admin, false);
            }
            case "ROLLBACK" -> {
                if (action.timeMs() > 0L) {
                    z.targetTimeMs = action.timeMs();
                    z.manualTime = true;
                }
                RollbackResult res = rollbackSelectedZone(server, admin);
                admin.sendSystemMessage(Component.literal((res.ok() ? "§a" : "§c") + res.summary()));
                pushZoneBlueprint(server, admin, false);
            }
            case "UNDO" -> {
                RollbackResult res = undoLast(server, admin);
                admin.sendSystemMessage(Component.literal((res.ok() ? "§a" : "§c") + res.summary()));
                pushZoneBlueprint(server, admin, false);
            }
            case "CLEAR" -> clearZone(admin);
            case "OPEN_UI" -> pushZoneBlueprint(server, admin, true);
            default -> pushZoneBlueprint(server, admin, false);
        }
    }

    public static void pushZoneBlueprint(MinecraftServer server, ServerPlayer admin, boolean openUi) {
        if (admin == null || server == null) return;
        ZoneSelection z = ZONES.get(admin.getUUID());
        boolean canUndo = UNDO_STACK.containsKey(admin.getUUID());
        if (z == null || (z.pos1 == null && z.pos2 == null)) {
            if (ServerPlayNetworking.canSend(admin, GriefBlueprintWire.BlueprintFrame.ID)) {
                ServerPlayNetworking.send(admin, new GriefBlueprintWire.BlueprintFrame(
                    false, openUi, admin.level().dimension().identifier().toString(),
                    false, BlockPos.ZERO, false, BlockPos.ZERO,
                    0L, 0L, "", "", "ALL", canUndo, 0, 0, 0, 0,
                    List.of(), List.of(), List.of()
                ));
            } else if (openUi) {
                admin.sendSystemMessage(Component.literal("§eВыделите 2 точки жезлом антигрифа (/cmgrief wand)."));
            }
            return;
        }
        if (z.pos1 == null || z.pos2 == null) {
            if (ServerPlayNetworking.canSend(admin, GriefBlueprintWire.BlueprintFrame.ID)) {
                ServerPlayNetworking.send(admin, new GriefBlueprintWire.BlueprintFrame(
                    true, openUi, z.dim,
                    z.pos1 != null, z.pos1 != null ? z.pos1 : BlockPos.ZERO,
                    z.pos2 != null, z.pos2 != null ? z.pos2 : BlockPos.ZERO,
                    0L, 0L, "Поставьте вторую точку жезлом для расчёта 3D-чертежа.", z.actorFilter, z.mode.name(), canUndo,
                    0, 0, 0, 0, List.of(), List.of(), List.of()
                ));
            }
            return;
        }

        ServerLevel lvl = resolveLevel(server, z.dim);
        if (lvl == null) lvl = admin.level();
        ZoneAnalysis analysis = analyzeZone(lvl, z.pos1, z.pos2, z.actorFilter, z.mode,
            z.manualTime ? z.targetTimeMs : -1L, admin.blockPosition());
        z.targetTimeMs = analysis.targetTimeMs;
        z.autoSpikeTimeMs = analysis.autoSpikeTimeMs;

        if (!openUi && !z.manualTime && analysis.ghosts.size() > 0) {
            admin.sendSystemMessage(Component.literal(
                "§b[Антигриф 3D] §f" + analysis.autoSpikeSummary
                + " §7(блоков к откату: §a" + analysis.steps.size() + "§7 · /cmgrief ui или Shift+ПКМ в воздух)"
            ));
        }

        if (ServerPlayNetworking.canSend(admin, GriefBlueprintWire.BlueprintFrame.ID)) {
            ServerPlayNetworking.send(admin, new GriefBlueprintWire.BlueprintFrame(
                z.visible, openUi, z.dim,
                true, z.pos1, true, z.pos2,
                analysis.targetTimeMs, analysis.autoSpikeTimeMs, analysis.autoSpikeSummary,
                z.actorFilter, z.mode.name(), canUndo,
                analysis.steps.size(), analysis.restoreCount, analysis.removeCount, analysis.containerCount,
                analysis.checkpoints, analysis.actors, analysis.ghosts
            ));
        }
    }

    /**
     * Core R128 Zone Forensics & Auto-Spike Grief Detector.
     *  1) Scans all non-restore events inside the 3D AABB.
     *  2) Clusters events into temporal bursts (2-minute gap splits bursts).
     *  3) Scores each burst by destructive severity (explosions/lava/breaks/containers).
     *  4) Auto-picks `autoSpikeTimeMs = bestBurst.startMs - 1000L` (1 second BEFORE grief began!),
     *     while also exposing every burst as a selectable checkpoint so admins can pick any time.
     *  5) Reconstructs exact block-by-block diff vs live world at `targetTimeMs`.
     */
    public static ZoneAnalysis analyzeZone(ServerLevel level, BlockPos p1, BlockPos p2,
                                           String actorFilter, Mode mode, long overrideTargetMs, BlockPos viewerPos) {
        String dim = level.dimension().identifier().toString();
        int minX = Math.min(p1.getX(), p2.getX()), maxX = Math.max(p1.getX(), p2.getX());
        int minY = Math.min(p1.getY(), p2.getY()), maxY = Math.max(p1.getY(), p2.getY());
        int minZ = Math.min(p1.getZ(), p2.getZ()), maxZ = Math.max(p1.getZ(), p2.getZ());
        String actorLow = actorFilter == null ? "" : actorFilter.trim().toLowerCase(Locale.ROOT);
        Mode safeMode = mode == null ? Mode.ALL : mode;

        List<GriefEvent> inZoneAllActors = new ArrayList<>();
        List<GriefEvent> inZone = new ArrayList<>();
        Set<String> actorsSet = new LinkedHashSet<>();

        synchronized (LOCK) {
            for (GriefEvent ev : TIMELINE) {
                if (!dim.equals(ev.dim)) continue;
                if (ev.x < minX || ev.x > maxX || ev.y < minY || ev.y > maxY || ev.z < minZ || ev.z > maxZ) continue;
                inZoneAllActors.add(ev);
                if ("RESTORE".equals(ev.action) || "UNDO".equals(ev.action)) continue;
                if (!ev.actorName.isEmpty()) actorsSet.add(ev.actorName);
                if (!actorLow.isEmpty() && !ev.actorName.equalsIgnoreCase(actorLow) && !ev.actorUuid.equalsIgnoreCase(actorLow)) {
                    continue;
                }
                inZone.add(ev);
            }
        }
        inZone.sort(Comparator.comparingLong(GriefEvent::timeMs).thenComparingLong(GriefEvent::seq));

        inZoneAllActors.sort(Comparator.comparingLong(GriefEvent::timeMs).thenComparingLong(GriefEvent::seq));

        // Display ordinary history as checkpoints, but choose the auto target from destructive
        // episodes only. Continuous building cannot glue a later TNT attack to construction.
        record Burst(long startMs, long endMs, List<GriefEvent> events, int score,
                     Map<String, Integer> actors, Map<String, Integer> tools) {}
        java.util.function.BiFunction<List<GriefEvent>,Long,List<Burst>> cluster = (events, gap) -> {
            List<Burst> result = new ArrayList<>();
            for (int i = 0; i < events.size();) {
                int end = i + 1;
                while (end < events.size() && events.get(end).timeMs - events.get(end-1).timeMs <= gap) end++;
                var group = List.copyOf(events.subList(i, end));
                Map<String,Integer> ba=new LinkedHashMap<>(), bt=new LinkedHashMap<>();
                int score=0;
                for (var ev : group) {
                    score += incidentWeight(ev);
                    if (!ev.actorName.isEmpty()) ba.merge(ev.actorName, 1, Integer::sum);
                    if (!ev.tool.isEmpty()) bt.merge(shortBlock(ev.tool), 1, Integer::sum);
                }
                result.add(new Burst(group.getFirst().timeMs, group.getLast().timeMs, group, score, ba, bt));
                i=end;
            }
            return result;
        };
        List<Burst> historyBursts = cluster.apply(inZone, 120_000L);
        List<Burst> destructiveBursts = cluster.apply(inZone.stream()
            .filter(ev -> ev.isDamage() || ev.isHazard()).toList(), 15_000L);
        Map<String,GriefEvent> latestOriginal = new HashMap<>();
        for (GriefEvent ev : inZone) latestOriginal.put(posKey(ev.dim,ev.x,ev.y,ev.z),ev);
        Burst bestBurst = null;
        int bestActiveScore = 0;
        // Prefer the latest meaningful incident (explosion, hazard or concentrated breaks).
        // If that incident is already repaired, do not resurrect an older unrelated building burst.
        Burst candidate = null;
        for (Burst b : destructiveBursts) {
            if (b.events.size() >= 3 || b.events.stream().anyMatch(ev ->
                "EXPLOSION".equals(ev.action) || ev.isHazard() || !ev.beforeNbt.isEmpty())) candidate=b;
        }
        if (candidate == null && !destructiveBursts.isEmpty()) candidate=destructiveBursts.getLast();
        for (Burst b : destructiveBursts) {
            if (b != candidate) continue;
            Map<String,GriefEvent> first = new LinkedHashMap<>();
            for (GriefEvent ev : b.events) first.putIfAbsent(posKey(ev.dim,ev.x,ev.y,ev.z),ev);
            int activeScore = 0;
            for (var entry : first.entrySet()) {
                GriefEvent ev=entry.getValue();
                GriefEvent latest=latestOriginal.get(entry.getKey());
                // A later original edit supersedes this historical damage; never choose an old
                // repaired burst merely because somebody rebuilt that block afterwards.
                if (latest != null && latest.timeMs > b.endMs) continue;
                if (differsFromBefore(level,ev)) activeScore += incidentWeight(ev);
            }
            if (activeScore > 0 && (activeScore > bestActiveScore ||
                (activeScore == bestActiveScore && (bestBurst == null || b.endMs > bestBurst.endMs)))) {
                bestBurst=b; bestActiveScore=activeScore;
            }
        }
        // Inclusive event timestamp is already the state *before* that event, and unlike -1s
        // cannot remove the user's legitimate placements in the second before the first TNT.
        long autoSpikeMs = bestBurst == null ? 0L : bestBurst.startMs;
        String spikeSummary = "";
        if (bestBurst != null) {
            String topActor=bestBurst.actors.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("?");
            String topTool=bestBurst.tools.entrySet().stream().max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("");
            spikeSummary="Авто-всплеск: " + TS_FMT.format(Instant.ofEpochMilli(bestBurst.startMs))
                + " · " + bestBurst.events.size() + " разрушительных событий · " + topActor
                + (topTool.isEmpty() ? "" : " [" + topTool + "]");
        }

        long targetTimeMs = overrideTargetMs >= 0L ? overrideTargetMs : autoSpikeMs;
        List<GriefBlueprintWire.Checkpoint> checkpoints = new ArrayList<>();
        TreeMap<Long,Burst> allBursts = new TreeMap<>(Comparator.reverseOrder());
        for (var b : historyBursts) allBursts.put(b.startMs,b);
        for (var b : destructiveBursts) allBursts.put(b.startMs,b);
        if (bestBurst != null) allBursts.put(bestBurst.startMs,bestBurst);
        // Never omit the automatic candidate, even if there are many newer candidates.
        if (bestBurst != null) checkpoints.add(new GriefBlueprintWire.Checkpoint(bestBurst.startMs,
            topEntries(bestBurst.tools,2),topEntries(bestBurst.actors,2),bestBurst.events.size(),true));
        for (Burst b : allBursts.values()) {
            if (checkpoints.size() >= GriefBlueprintWire.MAX_CHECKPOINTS) break;
            if (bestBurst != null && b.startMs == bestBurst.startMs) continue;
            checkpoints.add(new GriefBlueprintWire.Checkpoint(b.startMs,topEntries(b.tools,2),
                topEntries(b.actors,2),b.events.size(),false));
        }

        // All-actor ALL mode reconstructs the actual history, including RESTORE/UNDO rows;
        // actor/mode-filtered previews use only the selected source actions.
        List<GriefEvent> snapshotSource = actorLow.isEmpty() && safeMode==Mode.ALL ? inZoneAllActors : inZone;
        Map<String, GriefEvent> earliestAfter = new LinkedHashMap<>();
        if (overrideTargetMs >= 0L || bestBurst != null) for (GriefEvent ev : snapshotSource) {
            if (ev.timeMs < targetTimeMs) continue;
            if (safeMode == Mode.DAMAGE && !ev.isDamage()) continue;
            if (safeMode == Mode.HAZARDS && !ev.isHazard() && !ev.isPlacement()) continue;
            earliestAfter.putIfAbsent(posKey(ev.dim,ev.x,ev.y,ev.z),ev);
        }

        List<RollbackStep> steps = new ArrayList<>();
        List<GriefBlueprintWire.GhostBlock> ghosts = new ArrayList<>();
        int restoreCount = 0, removeCount = 0, containerCount = 0;

        for (GriefEvent ev : earliestAfter.values()) {
            if (steps.size() >= MAX_ROLLBACK_BLOCKS) break;
            if (isProtectedState(ev.beforeState) || isProtectedState(ev.afterState)) continue;
            BlockPos bp = ev.pos();
            String curStr = level.isLoaded(bp) ? serializeState(level.getBlockState(bp)) : ev.afterState;
            if (isProtectedState(curStr)) continue;
            boolean hasNbt = !ev.beforeNbt.isEmpty();
            if (!differsFromBefore(level,ev)) continue;

            boolean beforeAir = isAirState(ev.beforeState);
            boolean curAir = isAirState(curStr);
            boolean isClear = beforeAir && !curAir;
            steps.add(new RollbackStep(ev, ev.beforeState, ev.beforeNbt, isClear));

            byte kind;
            String ghostState;
            if (isClear) {
                kind = GriefBlueprintWire.KIND_REMOVE;
                ghostState = curStr;
                removeCount++;
            } else if (hasNbt) {
                kind = GriefBlueprintWire.KIND_CONTAINER;
                ghostState = ev.beforeState;
                restoreCount++;
                containerCount++;
            } else if (curAir) {
                kind = GriefBlueprintWire.KIND_RESTORE;
                ghostState = ev.beforeState;
                restoreCount++;
            } else {
                kind = GriefBlueprintWire.KIND_CHANGED;
                ghostState = ev.beforeState;
                restoreCount++;
            }
            ghosts.add(new GriefBlueprintWire.GhostBlock(
                bp, kind, ghostState, ev.actorName, shortBlock(ev.tool), ev.timeMs, hasNbt
            ));
        }

        // Prioritize closest ghost blocks to the admin if > MAX_GHOSTS
        if (viewerPos != null && ghosts.size() > 1) {
            ghosts.sort(Comparator.comparingDouble(g -> g.pos().distSqr(viewerPos)));
        }
        if (ghosts.size() > GriefBlueprintWire.MAX_GHOSTS) {
            ghosts = new ArrayList<>(ghosts.subList(0, GriefBlueprintWire.MAX_GHOSTS));
        }

        return new ZoneAnalysis(
            dim, new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ),
            targetTimeMs, autoSpikeMs, spikeSummary,
            checkpoints, new ArrayList<>(actorsSet), steps, ghosts,
            restoreCount, removeCount, containerCount
        );
    }

    private static int incidentWeight(GriefEvent ev) {
        return ("EXPLOSION".equals(ev.action) ? 5 : ev.isHazard() ? 4 : ev.isDamage() ? 3 : 1)
            + (!ev.beforeNbt.isEmpty() ? 6 : 0);
    }

    private static boolean differsFromBefore(ServerLevel level, GriefEvent ev) {
        BlockPos bp=ev.pos();
        if (!level.isLoaded(bp) || inProtectedRift(level,bp)) return false;
        String current=serializeState(level.getBlockState(bp));
        if (isProtectedState(current) || isProtectedState(ev.beforeState) || isProtectedState(ev.afterState)) return false;
        if (!current.equals(ev.beforeState)) return true;
        return !ev.beforeNbt.isEmpty() && !ev.beforeNbt.equals(captureBlockEntitySnbt(level,level.getBlockEntity(bp)));
    }

    public static RollbackResult rollbackSelectedZone(MinecraftServer server, ServerPlayer admin) {
        if (admin == null || server == null) {
            return new RollbackResult(false, "Нет администратора.", 0, 0, 0, 0, null);
        }
        ZoneSelection z = ZONES.get(admin.getUUID());
        if (z == null || z.pos1 == null || z.pos2 == null) {
            return new RollbackResult(false, "Сначала выделите 2 точки зоны жезлом (ЛКМ и ПКМ).", 0, 0, 0, 0, null);
        }
        ServerLevel lvl = resolveLevel(server, z.dim);
        if (lvl == null) lvl = admin.level();
        return rollbackZoneToTime(server, admin, admin.getGameProfile().name(), lvl,
            z.pos1, z.pos2, z.actorFilter, z.mode, z.manualTime ? z.targetTimeMs : -1L);
    }

    public static RollbackResult rollbackZoneToTime(MinecraftServer server, ServerPlayer admin, String adminLabel,
                                                    ServerLevel level, BlockPos p1, BlockPos p2,
                                                    String actorFilter, Mode mode, long overrideTargetMs) {
        ZoneAnalysis analysis = analyzeZone(level, p1, p2, actorFilter, mode, overrideTargetMs,
            admin != null ? admin.blockPosition() : p1);
        if (analysis.steps.isEmpty()) {
            return new RollbackResult(false, "В выделенной зоне нет блоков для отката к выбранному моменту.", 0, 0, 0, 0, null);
        }

        List<RollbackStep> pass1 = new ArrayList<>();
        List<RollbackStep> pass2 = new ArrayList<>();
        for (RollbackStep st : analysis.steps) {
            BlockState target = parseState(st.targetState);
            if (target == null) continue;
            if (!st.isClearHazard && isAttachedOrFragile(target)) pass2.add(st);
            else pass1.add(st);
        }
        pass1.sort(Comparator.comparing((RollbackStep s) -> !s.isClearHazard).thenComparingInt(s -> s.source.y));
        pass2.sort(Comparator.comparingInt(s -> s.source.y));

        List<UndoBlock> undoBlocks = new ArrayList<>(analysis.steps.size());
        int restored = 0, cleared = 0, restoredContainers = 0, skipped = 0;

        INTERNAL_WRITE.set(Boolean.TRUE);
        try {
            for (List<RollbackStep> pass : List.of(pass1, pass2)) {
                for (RollbackStep st : pass) {
                    BlockPos bp = st.source.pos();
                    if (!level.isLoaded(bp) || inProtectedRift(level, bp)) { skipped++; continue; }
                    BlockState cur = level.getBlockState(bp);
                    String curStr = serializeState(cur);
                    if (isProtectedState(curStr)) { skipped++; continue; }
                    BlockState target = parseState(st.targetState);
                    if (target == null) { skipped++; continue; }
                    String curNbt = captureBlockEntitySnbt(level, level.getBlockEntity(bp));
                    if (curStr.equals(st.targetState) && (st.targetNbt.isEmpty() || st.targetNbt.equals(curNbt))) continue;

                    undoBlocks.add(new UndoBlock(analysis.dim, bp.getX(), bp.getY(), bp.getZ(), curStr, curNbt));
                    if (!cur.equals(target)) level.setBlock(bp, target, ROLLBACK_FLAGS);
                    if (!level.getBlockState(bp).equals(target)) {
                        undoBlocks.removeLast(); skipped++; continue;
                    }
                    if (!st.targetNbt.isEmpty() && restoreBlockEntitySnbt(level, bp, st.targetNbt)) {
                        restoredContainers++;
                    }
                    if (st.isClearHazard) cleared++;
                    else restored++;

                    record(level, bp, admin != null ? admin.getUUID().toString() : "web", adminLabel,
                        "RESTORE", curStr, st.targetState, "zone_rollback", curNbt);
                }
            }
        } finally {
            INTERNAL_WRITE.set(Boolean.FALSE);
        }

        if (admin != null && !undoBlocks.isEmpty()) {
            UNDO_STACK.put(admin.getUUID(), new UndoBatch(System.currentTimeMillis(),
                "Зона " + TS_FMT.format(Instant.ofEpochMilli(analysis.targetTimeMs)), undoBlocks));
        }
        String msg = "Откат зоны до " + TS_FMT.format(Instant.ofEpochMilli(analysis.targetTimeMs))
            + ": восстановлено " + restored + ", убрано " + cleared
            + (restoredContainers > 0 ? ", сундуков/NBT: " + restoredContainers : "")
            + (skipped > 0 ? ", пропущено: " + skipped : "") + ".";
        return new RollbackResult(true, msg, restored, cleared, restoredContainers, skipped, analysis.min);
    }

    public static boolean isInspectorWand(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.is(Items.BLAZE_ROD)) return false;
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        return name != null && name.getString().contains("Жезл инспектора грифа");
    }

    // ==================== HELPERS ====================

    private static boolean isAdmin(MinecraftServer server, ServerPlayer p) {
        if (server == null || p == null) return false;
        if (SupremeAdmins.isSupreme(p)) return true;
        return server.getPlayerList().isOp(p.nameAndId());
    }

    private static boolean inProtectedRift(ServerLevel level, BlockPos pos) {
        try {
            RiftService r = RiftService.get();
            return r != null && r.eventBlock(level, pos);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String serializeState(BlockState state) {
        if (state == null) return "minecraft:air";
        try {
            return BlockStateParser.serialize(state);
        } catch (Throwable t) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            return id == null ? "minecraft:air" : id.toString();
        }
    }

    private static BlockState parseState(String raw) {
        if (raw == null || raw.isBlank()) return Blocks.AIR.defaultBlockState();
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, raw, false).blockState();
        } catch (Throwable ignored) {
            // Invalid or removed block states must be skipped, not silently rewritten as defaults.
            // A legacy bare registry ID still parses normally via BlockStateParser.
            return null;
        }
    }

    private static String captureBlockEntitySnbt(ServerLevel level, BlockEntity be) {
        if (be == null || level == null) return "";
        try {
            CompoundTag tag = be.saveWithoutMetadata(level.registryAccess());
            if (tag == null || tag.isEmpty()) return "";
            String snbt = tag.toString();
            return snbt.length() <= MAX_NBT_CHARS ? snbt : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static boolean restoreBlockEntitySnbt(ServerLevel level, BlockPos pos, String snbt) {
        if (snbt == null || snbt.isBlank()) return false;
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return false;
        try {
            CompoundTag tag = TagParser.parseCompoundFully(snbt);
            be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
            be.setChanged();
            level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), Block.UPDATE_ALL);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isProtectedState(String stateStr) {
        if (stateStr == null) return false;
        int br = stateStr.indexOf('[');
        String base = br >= 0 ? stateStr.substring(0, br) : stateStr;
        return PROTECTED_BLOCKS.contains(base);
    }

    private static boolean isAirState(String stateStr) {
        return stateStr == null || stateStr.equals("minecraft:air")
            || stateStr.equals("minecraft:cave_air") || stateStr.equals("minecraft:void_air");
    }

    private static boolean isAttachedOrFragile(BlockState state) {
        Block b = state.getBlock();
        return b instanceof BaseTorchBlock
            || b instanceof LadderBlock
            || b instanceof DoorBlock
            || b instanceof TrapDoorBlock
            || b instanceof BedBlock
            || b instanceof SignBlock
            || b instanceof BannerBlock
            || b instanceof ButtonBlock
            || b instanceof LeverBlock
            || b instanceof DiodeBlock
            || b instanceof BaseRailBlock
            || b instanceof PressurePlateBlock
            || b instanceof CarpetBlock
            || b instanceof CropBlock
            || b instanceof VegetationBlock
            || b instanceof FlowerPotBlock
            || b instanceof LanternBlock
            || b instanceof SnowLayerBlock
            || b instanceof LiquidBlock
            || state.is(Blocks.REDSTONE_WIRE)
            || state.hasBlockEntity();
    }

    private static ServerLevel resolveLevel(MinecraftServer server, String dimStr) {
        if (server == null || dimStr == null || dimStr.isBlank()) return null;
        for (ServerLevel lvl : server.getAllLevels()) {
            if (dimStr.equals(lvl.dimension().identifier().toString())) return lvl;
        }
        return null;
    }

    private static String posKey(String dim, int x, int y, int z) {
        return dim + ":" + x + "," + y + "," + z;
    }

    private static String itemName(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "hand";
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id == null ? "hand" : id.getPath();
    }

    private static String entityCauseName(Entity e) {
        if (e == null) return "explosion";
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        return id == null ? e.getClass().getSimpleName().toLowerCase(Locale.ROOT) : id.getPath();
    }

    private static String shortBlock(String stateStr) {
        if (stateStr == null || stateStr.isBlank()) return "";
        int br = stateStr.indexOf('[');
        String base = br >= 0 ? stateStr.substring(0, br) : stateStr;
        return base.startsWith("minecraft:") ? base.substring(10) : base;
    }

    private static String shortDim(String dim) {
        if (dim == null) return "";
        return switch (dim) {
            case "minecraft:overworld" -> "Обычный мир";
            case "minecraft:the_nether" -> "Незер";
            case "minecraft:the_end" -> "Энд";
            default -> dim.replace("minecraft:", "");
        };
    }

    private static String actionRu(String act) {
        return switch (act) {
            case "BREAK" -> "Сломал";
            case "PLACE" -> "Поставил";
            case "TOUCH" -> "Изменил состояние";
            case "EXPLOSION" -> "Взорвал";
            case "LAVA_POUR" -> "Разлил лаву";
            case "WATER_POUR" -> "Разлил воду";
            case "FIRE_IGNITE" -> "Поджёг";
            case "RESTORE" -> "Откат";
            case "UNDO" -> "Отмена";
            default -> act;
        };
    }

    public static String formatWindow(int mins) {
        if (mins <= 0) return "всё время";
        if (mins < 60) return mins + " мин";
        if (mins < 1440) return (mins / 60) + " ч";
        return (mins / 1440) + " дн";
    }

    /**
     * R130 O(N_recent) in-memory grief alert aggregator for the Website Live Alerts Center.
     * Surfaces recent hazards (EXPLOSION, LAVA_POUR, FIRE_IGNITE, TNT) and high-volume break bursts (>=8 blocks)
     * within the given window without any disk I/O.
     */
    public static JsonArray recentAlertsJson(int minutes, int limit) {
        int winMin = Math.clamp(minutes <= 0 ? 60 : minutes, 1, 1440);
        int cap = Math.clamp(limit <= 0 ? 20 : limit, 1, 50);
        long cutoff = System.currentTimeMillis() - winMin * 60_000L;

        final class ActorBurst {
            String actorName;
            String actorUuid;
            String dim;
            int x, y, z;
            long lastMs;
            int hazards;
            int explosions;
            int breaks;
            int containers;
            String topAction = "BREAK";
        }
        Map<String, ActorBurst> byActor = new LinkedHashMap<>();

        synchronized (LOCK) {
            var it = TIMELINE.descendingIterator();
            int scanned = 0;
            while (it.hasNext() && scanned < 20_000) {
                GriefEvent ev = it.next();
                scanned++;
                if (ev.timeMs < cutoff) break;
                if ("RESTORE".equals(ev.action) || "UNDO".equals(ev.action)) continue;
                boolean isExp = "EXPLOSION".equals(ev.action);
                boolean isHaz = ev.isHazard();
                boolean isBrk = "BREAK".equals(ev.action);
                if (!isExp && !isHaz && !isBrk) continue;

                String key = (ev.actorName == null || ev.actorName.isBlank() ? "unknown" : ev.actorName).toLowerCase(Locale.ROOT);
                ActorBurst b = byActor.computeIfAbsent(key, k -> {
                    ActorBurst nb = new ActorBurst();
                    nb.actorName = ev.actorName == null ? "?" : ev.actorName;
                    nb.actorUuid = ev.actorUuid == null ? "" : ev.actorUuid;
                    nb.dim = ev.dim == null ? "minecraft:overworld" : ev.dim;
                    nb.x = ev.x; nb.y = ev.y; nb.z = ev.z;
                    nb.lastMs = ev.timeMs;
                    return nb;
                });
                if (ev.timeMs > b.lastMs) {
                    b.lastMs = ev.timeMs;
                    b.x = ev.x; b.y = ev.y; b.z = ev.z;
                    b.dim = ev.dim == null ? b.dim : ev.dim;
                }
                if (isExp) { b.explosions++; b.topAction = "EXPLOSION"; }
                else if (isHaz) { b.hazards++; if (!"EXPLOSION".equals(b.topAction)) b.topAction = ev.action; }
                else if (isBrk) { b.breaks++; }
                if (ev.beforeNbt != null && !ev.beforeNbt.isEmpty()) b.containers++;
            }
        }

        List<ActorBurst> alerts = byActor.values().stream()
            .filter(b -> b.explosions > 0 || b.hazards > 0 || b.breaks >= 8 || b.containers > 0)
            .sorted((a, b) -> Long.compare(b.lastMs, a.lastMs))
            .limit(cap)
            .toList();

        JsonArray arr = new JsonArray();
        for (ActorBurst b : alerts) {
            JsonObject row = new JsonObject();
            row.addProperty("actorName", b.actorName);
            row.addProperty("actorUuid", b.actorUuid);
            row.addProperty("action", b.topAction);
            row.addProperty("actionRu", actionRu(b.topAction));
            row.addProperty("explosions", b.explosions);
            row.addProperty("hazards", b.hazards);
            row.addProperty("breaks", b.breaks);
            row.addProperty("containers", b.containers);
            row.addProperty("dim", shortDim(b.dim));
            row.addProperty("x", b.x);
            row.addProperty("y", b.y);
            row.addProperty("z", b.z);
            row.addProperty("lastMs", b.lastMs);
            row.addProperty("severity", (b.explosions > 0 || b.hazards >= 2 || b.containers > 0) ? "high" : "warn");
            arr.add(row);
        }
        return arr;
    }

    private static String topEntries(Map<String, Integer> map, int max) {
        return map.entrySet().stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .limit(max)
            .map(e -> e.getKey() + "×" + e.getValue())
            .reduce((a, b) -> a + ", " + b)
            .orElse("");
    }
}
