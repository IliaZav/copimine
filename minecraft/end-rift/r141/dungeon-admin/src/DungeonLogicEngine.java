package me.copimine.fabric.dungeon;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import me.copimine.fabric.auth.AuthModule;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import me.copimine.dungeon.domain.Cuboid;
import me.copimine.fabric.admin.AdminHubServer;
import me.copimine.fabric.admin.AdminHubWire;
import me.copimine.fabric.dungeon.DungeonLogicModel.*;
import static me.copimine.fabric.dungeon.DungeonLogicModel.*;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * R131 Server-Side Dungeon Logic & Trigger Runtime Engine.
 *
 * Reads live DungeonLayout zones via DungeonModule without modifying DungeonModule bytecode
 * (preserving 100% compatibility with copimine-dungeon-workshop-d16.jar mixins),
 * persists rules to config/copimine/dungeon_logic.json, evaluates all 14 condition types
 * & 6 logic combinators (ALL, ANY, NOT_ALL, NONE, AT_LEAST_N, SEQUENCE) every 5 ticks,
 * executes all 16 action types with recursion guards, and syncs live runtime status to BuilderScreen.
 */
public final class DungeonLogicEngine implements DedicatedServerModInitializer {
    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static volatile DungeonLogicEngine INSTANCE;

    private static final class LiveSlot {
        boolean prevOverall = false;
        boolean latchOn = false;
        int firedCount = 0;
        int stayTicks = 0;
        int delayRemain = 0;
        int cooldownRemain = 0;
        int sequenceStep = 0;
        int lastMask = 0;
        int scheduledMask = 0;
        long lastInteractTick = -9999L;
        String lastInteractBlock = "";
        UUID lastInteractPlayer = null;
        String lastDetail = "";
        String actionError = "";
    }

    private StoreData store = new StoreData();
    private final Map<String, Integer> flags = new ConcurrentHashMap<>();
    private final Map<String, LiveSlot> live = new ConcurrentHashMap<>();
    private String storeError = "";
    private Path storePath;

    // Cached reflection handles into DungeonModule (package-same, zero bytecode coupling)
    private static Field fModuleCurrent;
    private static Field fModuleLayout;
    private static Method mModulePoint;
    private static Method mModuleGate;
    private static Field fModuleOccupied;

    public static DungeonLogicEngine get() { return INSTANCE; }

    @Override
    public void onInitializeServer() {
        init();
    }

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;
        DungeonLogicWire.register();
        DungeonLogicEngine engine = new DungeonLogicEngine();
        INSTANCE = engine;
        engine.bind();
    }

    private void bind() {
        storePath = FabricLoader.getInstance().getConfigDir().resolve("copimine").resolve("dungeon_logic.json");
        loadStore();

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)) {
                return InteractionResult.PASS;
            }
            onBlockInteract(sl, sp, hit.getBlockPos());
            return InteractionResult.PASS;
        });

        ServerPlayNetworking.registerGlobalReceiver(DungeonLogicWire.LogicOpRequest.ID, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            MinecraftServer server = ctx.server();
            server.execute(() -> {
                if (!AdminHubServer.isAdmin(server, player)) return;
                try {
                    handleOp(server, player, payload.op(), payload.arg1(), payload.arg2());
                } catch (RuntimeException e) {
                    sendFeedback(player, false, "Операция не выполнена: " + publicError(e));
                    sendSync(server, player);
                }
            });
        });

        ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);

        // Every definition change is saved before acknowledging; never overwrite a failed load.
        // Runtime counters and flags are transient by design.

        CommandRegistrationCallback.EVENT.register((disp, ctx, sel) -> {
            disp.register(Commands.literal("cmdlogic")
                .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .then(Commands.literal("status").executes(c -> {
                    var src = c.getSource();
                    src.sendSuccess(() -> Component.literal("§a[Данж-Логика R131] §fТриггеров: §e" + store.triggers.size()
                        + "§f · Флагов: §b" + flags.size() + "§f · Ошибок валидации: §c"
                        + countErrors(src.getServer())), false);
                    return 1;
                }))
                .then(Commands.literal("reset").executes(c -> {
                    resetAllRuntime();
                    c.getSource().sendSuccess(() -> Component.literal("§a[Данж-Логика] §fВсе триггеры, таймеры, последовательности и флаги сброшены."), false);
                    return 1;
                }))
                .then(Commands.literal("flags").executes(c -> {
                    c.getSource().sendSuccess(() -> Component.literal("§b[Флаги данжа] §f" + (flags.isEmpty() ? "пусто" : flags.toString())), false);
                    return 1;
                })));
        });
    }

    // ===== Public Direct API (also used by R131 automated server tests!) =====

    public synchronized StoreData store() { return store; }
    public Map<String, Integer> flags() { return flags; }

    public synchronized void upsertTrigger(TriggerSpec spec) {
        if (spec == null || spec.areaKey == null || spec.areaKey.isBlank()) return;
        writableStore();
        spec = spec.copy();
        spec.sanitize();
        TriggerSpec former = store.triggers.put(spec.areaKey, spec);
        try { saveStore(); } catch (RuntimeException e) {
            if (former == null) store.triggers.remove(spec.areaKey);
            else store.triggers.put(spec.areaKey, former);
            throw e;
        }
        // A pending action must never run under a replacement definition.
        live.put(spec.areaKey, new LiveSlot());
    }

    public synchronized void deleteTrigger(String areaKey) {
        if (areaKey == null) return;
        String k = areaKey.trim().toUpperCase(Locale.ROOT);
        writableStore();
        TriggerSpec former = store.triggers.remove(k);
        try { saveStore(); } catch (RuntimeException e) {
            if (former != null) store.triggers.put(k, former);
            throw e;
        }
        live.remove(k);
    }

    /** Called only after the native editor successfully saves a zone removal. */
    public static void afterAreaRemoved(DungeonLayout.Area area, ServerPlayer admin) {
        DungeonLogicEngine engine = get();
        if (engine == null || area == null || findAreaStillExists(area)) return;
        String key = area.key().toUpperCase(Locale.ROOT);
        if (!engine.store.triggers.containsKey(key)) return;
        try {
            engine.deleteTrigger(key);
        } catch (RuntimeException e) {
            engine.sendFeedback(admin, false, "Область удалена, логика сохранена отдельно: " + publicError(e));
        }
    }

    private static boolean findAreaStillExists(DungeonLayout.Area area) {
        DungeonLayout layout = getLayout();
        return layout == null || layout.find(area.kind(), area.name()) != null;
    }

    public synchronized void upsertMeta(ZoneMeta meta) {
        if (meta == null || meta.areaKey == null || meta.areaKey.isBlank()) return;
        writableStore();
        meta = meta.copy();
        meta.areaKey = meta.areaKey.trim().toUpperCase(Locale.ROOT);
        ZoneMeta former = store.meta.put(meta.areaKey, meta);
        try { saveStore(); } catch (RuntimeException e) {
            if (former == null) store.meta.remove(meta.areaKey);
            else store.meta.put(meta.areaKey, former);
            throw e;
        }
    }

    public void setFlag(String name, int val, boolean persistDefault) {
        if (name == null || name.isBlank()) return;
        String clean = name.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "");
        if (clean.isEmpty()) return;
        if (persistDefault) {
            writableStore();
            Integer former = store.defaultFlags.put(clean, val);
            try { saveStore(); } catch (RuntimeException e) {
                if (former == null) store.defaultFlags.remove(clean);
                else store.defaultFlags.put(clean, former);
                throw e;
            }
        }
        flags.put(clean, val);
    }

    public void deleteFlag(String name) {
        if (name == null) return;
        String clean = name.trim().toLowerCase(Locale.ROOT);
        if (store.defaultFlags.containsKey(clean)) {
            writableStore();
            Integer former = store.defaultFlags.remove(clean);
            try { saveStore(); } catch (RuntimeException e) {
                store.defaultFlags.put(clean, former);
                throw e;
            }
        }
        flags.remove(clean);
    }

    public void resetTriggerRuntime(String areaKey) {
        if (areaKey == null) return;
        live.put(areaKey.trim().toUpperCase(Locale.ROOT), new LiveSlot());
    }

    public void resetAllRuntime() {
        live.clear();
        flags.clear();
        flags.putAll(store.defaultFlags);
    }

    public RuntimeTriggerState runtimeStateOf(String areaKey) {
        String k = areaKey == null ? "" : areaKey.trim().toUpperCase(Locale.ROOT);
        TriggerSpec spec = store.triggers.get(k);
        LiveSlot slot = live.get(k);
        return buildRuntimeState(k, spec, slot);
    }

    public void recordBlockInteractForTest(String areaKey, UUID playerId, String blockId, long tick) {
        LiveSlot slot = live.computeIfAbsent(areaKey.toUpperCase(Locale.ROOT), k -> new LiveSlot());
        slot.lastInteractTick = tick;
        slot.lastInteractBlock = blockId == null ? "" : blockId;
        slot.lastInteractPlayer = playerId;
    }

    public void tickNow(MinecraftServer server) {
        evaluateAll(server);
    }

    public void fireTriggerNow(MinecraftServer server, String areaKey, ServerPlayer initiator) {
        TriggerSpec spec = store.triggers.get(areaKey.trim().toUpperCase(Locale.ROOT));
        if (spec == null || !canRun(spec)) return;
        LiveSlot slot = live.computeIfAbsent(spec.areaKey, k -> new LiveSlot());
        executeTriggerFire(server, spec, slot, initiator, 0);
    }

    // ===== Operation Dispatcher from BuilderScreen =====

    private void handleOp(MinecraftServer server, ServerPlayer admin, String op, String arg1, String arg2) {
        switch (op.toLowerCase(Locale.ROOT)) {
            case "sync" -> sendSync(server, admin);
            case "save_trigger" -> {
                try {
                    TriggerSpec spec = GSON.fromJson(arg2, TriggerSpec.class);
                    if (spec == null || spec.areaKey == null || spec.areaKey.isBlank()) {
                        sendFeedback(admin, false, "Некорректные данные триггера.");
                        return;
                    }
                    upsertTrigger(spec);
                    sendFeedback(admin, true, "Триггер " + spec.areaKey + " сохранён (" + spec.conditions.size() + " усл., " + spec.actions.size() + " действ.).");
                    sendSync(server, admin);
                } catch (Throwable t) {
                    sendFeedback(admin, false, "Ошибка сохранения триггера: " + t.getMessage());
                }
            }
            case "delete_trigger" -> {
                deleteTrigger(arg1);
                sendFeedback(admin, true, "Логика удалена для " + arg1);
                sendSync(server, admin);
            }
            case "save_meta" -> {
                try {
                    ZoneMeta meta = GSON.fromJson(arg2, ZoneMeta.class);
                    if (meta != null && meta.areaKey != null && !meta.areaKey.isBlank()) {
                        upsertMeta(meta);
                        sendFeedback(admin, true, "Настройки области " + meta.areaKey + " сохранены.");
                        sendSync(server, admin);
                    } else sendFeedback(admin, false, "Некорректные данные области.");
                } catch (Throwable t) {
                    sendFeedback(admin, false, "Ошибка настроек области: " + publicError(t));
                }
            }
            case "test_trigger" -> {
                String k = arg1.trim().toUpperCase(Locale.ROOT);
                TriggerSpec spec = store.triggers.get(k);
                if (spec == null) {
                    sendFeedback(admin, false, "У зоны " + k + " ещё нет сохранённой логики.");
                } else {
                    if (!canRun(spec)) {
                        sendFeedback(admin, false, "Триггер или его область выключены или отсутствуют.");
                    } else {
                        LiveSlot slot = live.computeIfAbsent(k, key -> new LiveSlot());
                        int before = slot.firedCount;
                        fireTriggerNow(server, k, admin);
                        boolean success = slot.firedCount > before && slot.actionError.isEmpty();
                        sendFeedback(admin, success, success
                            ? "Тест-запуск " + k + " выполнен (" + spec.actions.size() + " действ.)."
                            : "Тест не выполнен: " + (slot.actionError.isEmpty() ? "триггер недоступен" : slot.actionError));
                    }
                }
                sendSync(server, admin);
            }
            case "reset_trigger" -> {
                resetTriggerRuntime(arg1);
                sendFeedback(admin, true, "Состояние триггера " + arg1 + " сброшено.");
                sendSync(server, admin);
            }
            case "reset_all" -> {
                resetAllRuntime();
                sendFeedback(admin, true, "Вся логика данжа и флаги сброшены к начальному состоянию.");
                sendSync(server, admin);
            }
            case "set_flag" -> {
                int v;
                try { v = Integer.parseInt(arg2.trim()); }
                catch (NumberFormatException e) { sendFeedback(admin, false, "Укажите целое число."); return; }
                boolean persist = arg1.startsWith("*");
                String fname = persist ? arg1.substring(1) : arg1;
                if (!fname.trim().matches("[A-Za-z0-9_.-]{1,64}")) {
                    sendFeedback(admin, false, "Имя флага: 1–64 символа латиницы, цифр, _, . или -.");
                    return;
                }
                setFlag(fname, v, persist);
                sendFeedback(admin, true, "Флаг «" + fname + "» = " + v + (persist ? " (по умолчанию)" : ""));
                sendSync(server, admin);
            }
            case "delete_flag" -> {
                deleteFlag(arg1);
                sendFeedback(admin, true, "Флаг «" + arg1 + "» удалён.");
                sendSync(server, admin);
            }
            case "tp_zone" -> {
                DungeonLayout.Area area = findAreaByKey(arg1);
                if (area == null) {
                    sendFeedback(admin, false, "Зона " + arg1 + " не найдена в разметке.");
                    return;
                }
                ServerLevel targetLvl = levelByDimension(server, area.dimension());
                if (targetLvl == null) {
                    sendFeedback(admin, false, "Измерение " + area.dimension() + " не загружено.");
                    return;
                }
                int[] c = area.box().center();
                double ty = Math.max(area.box().minY() + 0.1, c[1]);
                admin.teleportTo(targetLvl, c[0] + 0.5, ty, c[2] + 0.5, Set.of(), admin.getYRot(), admin.getXRot(), false);
                sendFeedback(admin, true, "Телепорт в " + area.key() + " (" + c[0] + ", " + (int) ty + ", " + c[2] + ")");
            }
            case "pos_look" -> {
                boolean isFirst = !"b".equalsIgnoreCase(arg1);
                HitResult hit = admin.pick(64.0, 0.0f, false);
                if (!(hit instanceof BlockHitResult bhr) || hit.getType() == HitResult.Type.MISS) {
                    sendFeedback(admin, false, "Наведи прицел на блок (до 64 блоков).");
                    return;
                }
                BlockPos pos = bhr.getBlockPos();
                if (setModulePoint(admin, pos, isFirst)) {
                    sendFeedback(admin, true, "Точка " + (isFirst ? "A" : "B") + " по взгляду: " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
                    // Re-send EditorFrame so BuilderScreen immediately shows updated A/B!
                    server.getCommands().performPrefixedCommand(admin.createCommandSourceStack().withSuppressedOutput(), "cmdungeon editor");
                } else {
                    sendFeedback(admin, false, "Не удалось обновить точку выделения.");
                }
            }
            default -> sendFeedback(admin, false, "Неизвестная операция логики: " + op);
        }
    }

    public void sendSync(MinecraftServer server, ServerPlayer admin) {
        if (admin == null || !ServerPlayNetworking.canSend(admin, DungeonLogicWire.LogicSyncFrame.ID)) return;
        SyncPayload p = buildSyncPayload(server);
        ServerPlayNetworking.send(admin, new DungeonLogicWire.LogicSyncFrame(COMPACT_GSON.toJson(p)));
    }

    public SyncPayload buildSyncPayload(MinecraftServer server) {
        SyncPayload p = new SyncPayload();
        p.triggers.putAll(store.triggers);
        p.meta.putAll(store.meta);
        p.flags.putAll(flags);
        p.defaultFlags.putAll(store.defaultFlags);
        Set<String> areaKeys = new LinkedHashSet<>();
        DungeonLayout layout = getLayout();
        if (layout != null) {
            for (DungeonLayout.Area a : layout.all()) {
                String ak = a.key().toUpperCase(Locale.ROOT);
                areaKeys.add(ak);
                int[] c = a.box().center();
                p.areaCenters.put(ak, c[0] + "," + c[1] + "," + c[2]);
            }
        }
        for (String ak : store.triggers.keySet()) {
            p.runtime.put(ak, buildRuntimeState(ak, store.triggers.get(ak), live.get(ak)));
        }
        p.issues = new ArrayList<>(DungeonLogicModel.validate(areaKeys, store));
        if (!storeError.isEmpty()) p.issues.add(new ValidationIssue("ERROR", "STORE", storeError));
        return p;
    }

    private long countErrors(MinecraftServer server) {
        return buildSyncPayload(server).issues.stream().filter(i -> "ERROR".equals(i.severity)).count();
    }

    private void sendFeedback(ServerPlayer player, boolean ok, String msg) {
        if (player != null && ServerPlayNetworking.canSend(player, AdminHubWire.FeedbackFrame.ID)) {
            ServerPlayNetworking.send(player, new AdminHubWire.FeedbackFrame(ok, msg));
        } else if (player != null) {
            player.sendSystemMessage(Component.literal((ok ? "§a" : "§c") + "[Данж] " + msg));
        }
    }

    // ===== Block Interaction Listener for BLOCK_INTERACT =====

    private void onBlockInteract(ServerLevel level, ServerPlayer player, BlockPos pos) {
        if (!eligible(player)) return;
        DungeonLayout layout = getLayout();
        if (layout == null || store.triggers.isEmpty()) return;
        String dim = level.dimension().identifier().toString();
        String blockId = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
        long nowTick = level.getServer().getTickCount();
        for (TriggerSpec spec : store.triggers.values()) {
            if (!spec.enabled) continue;
            DungeonLayout.Area area = findAreaByKey(layout, spec.areaKey);
            if (!usableArea(area) || !area.contains(dim, pos.getX(), pos.getY(), pos.getZ())) continue;
            LiveSlot slot = live.computeIfAbsent(spec.areaKey, k -> new LiveSlot());
            slot.lastInteractTick = nowTick;
            slot.lastInteractBlock = blockId;
            slot.lastInteractPlayer = player.getUUID();
        }
    }

    // ===== Main 5-Tick Evaluation Loop =====

    private void onServerTick(MinecraftServer server) {
        int tick = server.getTickCount();
        if (tick % 5 != 0) return;
        evaluateAll(server);
    }

    private void evaluateAll(MinecraftServer server) {
        if (store.triggers.isEmpty()) return;
        DungeonLayout layout = getLayout();
        if (layout == null) return;
        long nowTick = server.getTickCount();

        for (TriggerSpec spec : new ArrayList<>(store.triggers.values())) {
            LiveSlot slot = live.computeIfAbsent(spec.areaKey, k -> new LiveSlot());
            // Earlier actions in this same evaluation may have replaced the immutable layout.
            layout = getLayout();
            DungeonLayout.Area area = findAreaByKey(layout, spec.areaKey);
            if (!spec.enabled || !usableArea(area)) {
                pauseSlot(slot, area == null ? "Область удалена" : "Выключен");
                continue;
            }
            if (slot.cooldownRemain > 0) {
                slot.cooldownRemain = Math.max(0, slot.cooldownRemain - 5);
            }
            ServerLevel level = levelByDimension(server, area.dimension());
            if (level == null) continue;

            List<ServerPlayer> inside = playersInside(level, area);
            if (!inside.isEmpty()) slot.stayTicks += 5;
            else slot.stayTicks = 0;

            if ("RESET_ON_EMPTY".equals(spec.mode) && inside.isEmpty()) {
                slot.prevOverall = false;
                slot.firedCount = 0;
                slot.sequenceStep = 0;
                slot.latchOn = false;
                slot.delayRemain = 0;
            }

            if (spec.conditions.isEmpty()) {
                slot.lastMask = 0;
                slot.lastDetail = "Нет условий (ждёт цепочки/теста)";
                continue;
            }

            // Evaluate each individual condition
            int mask = 0;
            int passedCount = 0;
            int total = spec.conditions.size();
            boolean[] results = new boolean[total];
            for (int i = 0; i < total; i++) {
                ConditionSpec c = spec.conditions.get(i);
                boolean raw = evalCondition(server, layout, level, area, inside, slot, c, nowTick);
                boolean effective = c.negated ? !raw : raw;
                results[i] = effective;
                if (effective) {
                    mask |= (1 << i);
                    passedCount++;
                }
            }
            slot.lastMask = mask;

            // Combine via 6 Logic Combinators
            boolean overall;
            switch (spec.logicOp) {
                case "ANY" -> overall = passedCount > 0;
                case "NOT_ALL" -> overall = passedCount < total;
                case "NONE" -> overall = passedCount == 0;
                case "AT_LEAST_N" -> overall = passedCount >= Math.min(total, Math.max(1, spec.minCount));
                case "SEQUENCE" -> {
                    int step = Math.clamp(slot.sequenceStep, 0, total);
                    if (step < total) {
                        if (results[step]) {
                            step++;
                            slot.sequenceStep = step;
                        } else if (spec.resetOnWrongOrder) {
                            // If a later condition fires out of order, reset the sequence!
                            for (int j = step + 1; j < total; j++) {
                                if (results[j]) {
                                    slot.sequenceStep = 0;
                                    step = 0;
                                    break;
                                }
                            }
                        }
                    }
                    overall = step >= total;
                }
                default -> overall = passedCount == total; // ALL
            }

            // Handle ONCE guard
            boolean blockedByOnce = "ONCE".equals(spec.mode) && slot.firedCount > 0;
            boolean risingEdge = overall && !slot.prevOverall;
            boolean fallingEdge = !overall && slot.prevOverall;
            slot.prevOverall = overall;

            // Pending delay countdown
            if (slot.delayRemain > 0) {
                if (!overall && "HOLD".equals(spec.mode)) {
                    slot.delayRemain = 0;
                    slot.lastDetail = "Условие прервано до окончания задержки";
                } else {
                    slot.delayRemain = Math.max(0, slot.delayRemain - 5);
                    if (slot.delayRemain == 0) {
                        completeTriggerActivation(server, spec, slot, inside);
                    } else {
                        slot.lastDetail = String.format(Locale.ROOT, "Задержка %.1fс", slot.delayRemain / 20.0);
                    }
                }
                continue;
            }

            if ("HOLD".equals(spec.mode)) {
                if (overall && !slot.latchOn && slot.cooldownRemain == 0) {
                    scheduleOrFire(server, spec, slot, inside);
                } else if (fallingEdge && slot.latchOn) {
                    slot.latchOn = false;
                    executeActions(server, spec, spec.deactivateActions, inside.isEmpty() ? null : inside.getFirst(), 0);
                    slot.lastDetail = "Деактивирован (условие снято)";
                }
            } else if ("TOGGLE".equals(spec.mode)) {
                if (risingEdge && slot.cooldownRemain == 0) {
                    if (!slot.latchOn) {
                        scheduleOrFire(server, spec, slot, inside);
                    } else {
                        slot.latchOn = false;
                        slot.cooldownRemain = spec.cooldownTicks;
                        executeActions(server, spec, spec.deactivateActions.isEmpty() ? spec.actions : spec.deactivateActions,
                            inside.isEmpty() ? null : inside.getFirst(), 0);
                        slot.lastDetail = "Переключён: ВЫКЛ";
                    }
                }
            } else {
                // ONCE, REPEAT, RESET_ON_EMPTY
                boolean shouldFire = !blockedByOnce && slot.cooldownRemain == 0
                    && ("SEQUENCE".equals(spec.logicOp) ? overall : (risingEdge || (overall && spec.cooldownTicks > 0 && "REPEAT".equals(spec.mode) && slot.firedCount == 0)));
                if (shouldFire) {
                    scheduleOrFire(server, spec, slot, inside);
                } else if (blockedByOnce) {
                    slot.lastDetail = "Сработал (одноразовый)";
                } else if (slot.cooldownRemain > 0) {
                    slot.lastDetail = String.format(Locale.ROOT, "Откат %.1fс", slot.cooldownRemain / 20.0);
                } else if ("SEQUENCE".equals(spec.logicOp)) {
                    slot.lastDetail = "Порядок: шаг " + slot.sequenceStep + "/" + total;
                } else {
                    slot.lastDetail = "Условий выполнено: " + passedCount + "/" + total;
                }
            }
        }
    }

    private void scheduleOrFire(MinecraftServer server, TriggerSpec spec, LiveSlot slot, List<ServerPlayer> inside) {
        slot.scheduledMask = slot.lastMask;
        if (spec.delayTicks > 0) {
            slot.delayRemain = spec.delayTicks;
            slot.lastDetail = String.format(Locale.ROOT, "Задержка %.1fс", slot.delayRemain / 20.0);
        } else {
            completeTriggerActivation(server, spec, slot, inside);
        }
    }

    private void completeTriggerActivation(MinecraftServer server, TriggerSpec spec, LiveSlot slot, List<ServerPlayer> inside) {
        // A known unsafe gate/zone must not take a key before the action is even accepted.
        // Do not refund after a partial sequence: some earlier actions may have succeeded.
        if (spec.conditions.stream().anyMatch(c -> "HAS_ITEM".equals(c.type) && c.consume && !c.negated)) {
            String error = paymentActionError(server, spec.actions);
            if (!error.isEmpty()) {
                slot.actionError = error;
                slot.cooldownRemain = spec.cooldownTicks;
                slot.lastDetail = "Ключ сохранён · " + error;
                return;
            }
        }
        if (!payKeys(spec, slot.scheduledMask, inside)) {
            slot.lastDetail = "Ключей уже нет в зоне · действие отменено";
            slot.prevOverall = false;
            slot.sequenceStep = 0;
            return;
        }
        ServerPlayer initiator = inside.isEmpty() ? null : inside.getFirst();
        executeTriggerFire(server, spec, slot, initiator, 0);
        if ("SEQUENCE".equals(spec.logicOp) && !"ONCE".equals(spec.mode)) {
            slot.sequenceStep = 0;
        }
    }

    private final Set<String> firing = new HashSet<>();

    private void executeTriggerFire(MinecraftServer server, TriggerSpec spec, LiveSlot slot, ServerPlayer initiator, int depth) {
        if (depth > 8 || !canRun(spec) || !firing.add(spec.areaKey)) return;
        try {
            fireActions(server, spec, slot, initiator, depth);
        } finally {
            firing.remove(spec.areaKey);
        }
    }

    private void fireActions(MinecraftServer server, TriggerSpec spec, LiveSlot slot, ServerPlayer initiator, int depth) {
        slot.firedCount++;
        slot.latchOn = true;
        slot.cooldownRemain = spec.cooldownTicks;
        slot.lastDetail = "Сработал (#" + slot.firedCount + ")";
        executeActions(server, spec, spec.actions, initiator, depth);
    }

    // ===== 14 Condition Evaluators =====

    private boolean evalCondition(MinecraftServer server, DungeonLayout layout, ServerLevel level,
                                  DungeonLayout.Area selfArea, List<ServerPlayer> inside,
                                  LiveSlot slot, ConditionSpec c, long nowTick) {
        return switch (c.type) {
            case "PLAYER_ENTER" -> inside.size() >= Math.max(1, c.paramInt);
            case "PLAYER_STAY" -> inside.size() >= Math.max(1, c.paramInt2 == 0 ? 1 : c.paramInt2)
                && slot.stayTicks >= Math.max(1, c.paramInt) * 20;
            case "PLAYER_LEAVE" -> inside.isEmpty();
            case "PLAYER_COUNT" -> {
                int min = Math.max(1, c.paramInt);
                int max = c.paramInt2 > 0 ? c.paramInt2 : Integer.MAX_VALUE;
                yield inside.size() >= min && inside.size() <= max;
            }
            case "HAS_ITEM" -> {
                if (c.paramText.isEmpty()) yield false;
                int need = Math.max(1, c.paramInt);
                for (ServerPlayer sp : inside) {
                    if (countMatchingItems(sp, c.paramText) >= need) yield true;
                }
                yield false;
            }
            case "BLOCK_INTERACT" -> {
                // Recent right-click within last 25 ticks (1.25s) inside this trigger area
                if (nowTick - slot.lastInteractTick > 25) yield false;
                if (c.paramText.isEmpty()) yield true;
                yield slot.lastInteractBlock.toLowerCase(Locale.ROOT).contains(c.paramText.toLowerCase(Locale.ROOT));
            }
            case "REDSTONE_POWER" -> {
                int minPower = Math.clamp(c.paramInt, 1, 15);
                Cuboid box = selfArea.box();
                int checked = 0;
                boolean found = false;
                outer:
                for (int bx = box.minX(); bx <= box.maxX(); bx++) {
                    for (int by = box.minY(); by <= box.maxY(); by++) {
                        for (int bz = box.minZ(); bz <= box.maxZ(); bz++) {
                            if (++checked > 256) break outer;
                            if (level.getBestNeighborSignal(new BlockPos(bx, by, bz)) >= minPower) {
                                found = true;
                                break outer;
                            }
                        }
                    }
                }
                yield found;
            }
            case "MOBS_CLEARED" -> {
                DungeonLayout.Area zone = c.targetKey.isEmpty() ? selfArea : findAreaByKey(layout, c.targetKey);
                if (zone == null) yield false;
                ServerLevel zl = levelByDimension(server, zone.dimension());
                if (zl == null) yield false;
                Cuboid b = zone.box();
                AABB aabb = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX() + 1.0, b.maxY() + 1.0, b.maxZ() + 1.0);
                int alive = zl.getEntitiesOfClass(Mob.class, aabb, m -> m.isAlive() && m instanceof Enemy).size();
                yield alive <= Math.max(0, c.paramInt);
            }
            case "TRIGGER_ACTIVE" -> {
                if (c.targetKey.isEmpty()) yield false;
                LiveSlot other = live.get(c.targetKey.toUpperCase(Locale.ROOT));
                yield other != null && (other.latchOn || other.firedCount > 0);
            }
            case "FLAG_EQUALS" -> {
                if (c.paramText.isEmpty()) yield false;
                int actual = flags.getOrDefault(c.paramText.toLowerCase(Locale.ROOT), 0);
                String op = c.targetKey.isEmpty() ? "==" : c.targetKey;
                yield switch (op) {
                    case "!=" -> actual != c.paramInt;
                    case ">=" -> actual >= c.paramInt;
                    case "<=" -> actual <= c.paramInt;
                    case ">" -> actual > c.paramInt;
                    case "<" -> actual < c.paramInt;
                    default -> actual == c.paramInt;
                };
            }
            case "GATE_STATE" -> {
                DungeonLayout.Area gate = findAreaByKey(layout, c.targetKey);
                if (gate == null) yield false;
                // enabled() == true means CLOSED in DungeonLayout
                yield c.paramInt == 0 ? !gate.enabled() : gate.enabled();
            }
            case "BOSS_PHASE" -> {
                try {
                    RiftService rs = RiftService.get();
                    if (rs == null) yield false;
                    String phaseName = rs.phase() == null ? "IDLE" : rs.phase().name();
                    String want = c.paramText.trim().toUpperCase(Locale.ROOT);
                    if (want.isEmpty() || "ANY_ACTIVE".equals(want)) yield rs.active();
                    if (want.startsWith("WAVE_")) yield ("WAVE_" + rs.wave()).equals(want) || phaseName.equals(want);
                    yield phaseName.contains(want);
                } catch (Throwable t) {
                    yield false;
                }
            }
            case "TIME_OF_DAY" -> {
                long tod = level.getGameTime() % 24000L;
                yield switch (c.paramText.toLowerCase(Locale.ROOT)) {
                    case "day" -> tod >= 1000 && tod < 12000;
                    case "dusk" -> tod >= 12000 && tod < 13500;
                    case "dawn" -> tod >= 22500 || tod < 1000;
                    default -> tod >= 13000 && tod < 23000; // night
                };
            }
            case "PLAYER_STATE" -> {
                String mode = c.paramText.toLowerCase(Locale.ROOT);
                for (ServerPlayer sp : inside) {
                    if ("sneaking".equals(mode) && sp.isShiftKeyDown()) yield true;
                    if ("hp_below".equals(mode) && sp.getHealth() <= Math.max(1, c.paramInt)) yield true;
                    if ("sprinting".equals(mode) && sp.isSprinting()) yield true;
                }
                yield false;
            }
            default -> false;
        };
    }

    // ===== 16 Action Executors =====

    private void executeActions(MinecraftServer server, TriggerSpec source, List<ActionSpec> list, ServerPlayer initiator, int depth) {
        LiveSlot slot = live.computeIfAbsent(source.areaKey, k -> new LiveSlot());
        slot.actionError = "";
        if (list == null || list.isEmpty()) return;
        DungeonLayout layout = getLayout();
        DungeonLayout.Area selfArea = layout == null ? null : findAreaByKey(layout, source.areaKey);
        ServerLevel selfLevel = selfArea == null ? server.overworld() : levelByDimension(server, selfArea.dimension());
        if (selfLevel == null) selfLevel = server.overworld();

        for (ActionSpec a : list) {
            try {
                switch (a.type) {
                    case "GATE_OPEN" -> dispatchZoneVerb(server, a.targetKey, "open");
                    case "GATE_CLOSE" -> dispatchZoneVerb(server, a.targetKey, "close");
                    case "GATE_TOGGLE" -> {
                        DungeonLayout.Area gArea = findAreaByKey(a.targetKey);
                        if (gArea == null || gArea.kind() != DungeonLayout.Kind.GATE)
                            throw new IllegalArgumentException("Ворота не найдены: " + a.targetKey);
                        dispatchZoneVerb(server, a.targetKey, gArea.enabled() ? "open" : "close");
                    }
                    case "ZONE_ENABLE" -> dispatchZoneVerb(server, a.targetKey, "enable");
                    case "ZONE_DISABLE" -> dispatchZoneVerb(server, a.targetKey, "disable");
                    case "TRIGGER_FIRE" -> {
                        String tk = a.targetKey.trim().toUpperCase(Locale.ROOT);
                        if (!tk.isEmpty() && !tk.equals(source.areaKey)) {
                            TriggerSpec targetSpec = store.triggers.get(tk);
                            if (targetSpec == null || !canRun(targetSpec))
                                throw new IllegalArgumentException("Целевой триггер выключен или не найден: " + tk);
                            LiveSlot tSlot = live.computeIfAbsent(tk, k -> new LiveSlot());
                            if (tSlot.cooldownRemain == 0 && tSlot.delayRemain == 0
                                    && !("ONCE".equals(targetSpec.mode) && tSlot.firedCount > 0)) {
                                executeTriggerFire(server, targetSpec, tSlot, initiator, depth + 1);
                                if (!tSlot.actionError.isEmpty())
                                    throw new IllegalArgumentException("Ошибка цепочки: " + tk + " · " + tSlot.actionError);
                            }
                        }
                    }
                    case "TRIGGER_RESET" -> resetTriggerRuntime(a.targetKey);
                    case "FLAG_SET" -> setFlag(a.paramText, a.paramInt, false);
                    case "FLAG_ADD" -> {
                        if (!a.paramText.isBlank()) {
                            String fn = a.paramText.trim().toLowerCase(Locale.ROOT);
                            flags.put(fn, flags.getOrDefault(fn, 0) + a.paramInt);
                        }
                    }
                    case "MESSAGE_TITLE" -> {
                        if (a.paramText.isBlank()) break;
                        List<ServerPlayer> audience = resolveAudience(server, selfLevel, selfArea, a.paramInt);
                        String style = a.targetKey.isEmpty() ? "title" : a.targetKey.toLowerCase(Locale.ROOT);
                        Component comp = Component.literal("§6" + a.paramText);
                        for (ServerPlayer sp : audience) {
                            if ("actionbar".equals(style)) sp.sendOverlayMessage(comp);
                            else if ("chat".equals(style)) sp.sendSystemMessage(Component.literal("§6[Данж] §f" + a.paramText));
                            else {
                                sp.connection.send(new ClientboundSetTitleTextPacket(comp));
                                sp.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("")));
                            }
                        }
                    }
                    case "PLAY_SOUND" -> {
                        SoundEvent sound = resolveSound(a.paramText);
                        if (selfArea != null) {
                            int[] c = selfArea.box().center();
                            selfLevel.playSound(null, c[0] + 0.5, c[1] + 0.5, c[2] + 0.5, sound, SoundSource.AMBIENT, 1.3f, 1.0f);
                        }
                    }
                    case "PARTICLES" -> {
                        DungeonLayout.Area targetArea = a.targetKey.isEmpty() ? selfArea : findAreaByKey(layout, a.targetKey);
                        if (targetArea != null) {
                            ServerLevel tl = levelByDimension(server, targetArea.dimension());
                            if (tl != null) {
                                int[] c = targetArea.box().center();
                                Cuboid b = targetArea.box();
                                ParticleOptions po = resolveParticle(a.paramText);
                                tl.sendParticles(po, c[0] + 0.5, c[1] + 0.5, c[2] + 0.5, 48,
                                    Math.max(0.5, b.sizeX() * 0.35), Math.max(0.4, b.sizeY() * 0.35), Math.max(0.5, b.sizeZ() * 0.35), 0.04);
                            }
                        }
                    }
                    case "TELEPORT_ZONE" -> {
                        DungeonLayout.Area dest = findAreaByKey(layout, a.targetKey);
                        if (dest != null && selfArea != null) {
                            ServerLevel dl = levelByDimension(server, dest.dimension());
                            if (dl != null) {
                                int[] c = dest.box().center();
                                for (ServerPlayer sp : playersInside(selfLevel, selfArea)) {
                                    sp.teleportTo(dl, c[0] + 0.5, dest.box().minY() + 0.1, c[2] + 0.5, Set.of(), sp.getYRot(), sp.getXRot(), false);
                                }
                            }
                        }
                    }
                    case "SPAWN_MOBS" -> {
                        DungeonLayout.Area dest = a.targetKey.isEmpty() ? selfArea : findAreaByKey(layout, a.targetKey);
                        if (dest != null) {
                            ServerLevel dl = levelByDimension(server, dest.dimension());
                            Identifier eid = Identifier.tryParse(a.paramText.isEmpty() ? "minecraft:zombie" : a.paramText);
                            Optional<EntityType<?>> opt = eid == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(eid);
                            if (dl != null && opt.isPresent()) {
                                int count = Math.clamp(a.paramInt <= 0 ? 1 : a.paramInt, 1, 16);
                                int[] c = dest.box().center();
                                for (int i = 0; i < count; i++) {
                                    Entity ent = opt.get().create(dl, EntitySpawnReason.TRIGGERED);
                                    if (ent != null) {
                                        double ox = (dl.getRandom().nextDouble() - 0.5) * Math.min(4.0, Math.max(1.0, dest.box().sizeX() - 1));
                                        double oz = (dl.getRandom().nextDouble() - 0.5) * Math.min(4.0, Math.max(1.0, dest.box().sizeZ() - 1));
                                        ent.setPos(c[0] + 0.5 + ox, dest.box().minY() + 0.2, c[2] + 0.5 + oz);
                                        dl.addFreshEntity(ent);
                                    }
                                }
                            }
                        }
                    }
                    case "GIVE_EFFECT" -> {
                        Holder<MobEffect> eff = resolveEffect(a.paramText);
                        int secs = Math.clamp(a.paramInt <= 0 ? 10 : a.paramInt, 1, 300);
                        int amp = Math.clamp(a.paramInt2, 0, 4);
                        for (ServerPlayer sp : resolveAudience(server, selfLevel, selfArea, 0)) {
                            sp.addEffect(new MobEffectInstance(eff, secs * 20, amp));
                        }
                    }
                    case "EVENT_COMMAND" -> {
                        String cmd = a.paramText.trim();
                        if (cmd.equals("route_hint")) {
                            for (ServerPlayer sp : resolveAudience(server, selfLevel, selfArea, 0)) {
                                String hint = me.copimine.fabric.event.RouteGuide.next(sp, true);
                                sp.sendSystemMessage(Component.literal("§6Маршрут §8› §f" + hint));
                            }
                        } else {
                            // A generic dungeon trigger is not an event administrator. Use the actual
                            // signed admin initiator for preparation commands, never console privilege.
                            RiftService rs = RiftService.get();
                            if (!"status".equals(cmd)) {
                                if (initiator == null || !AdminHubServer.isAdmin(server, initiator))
                                    throw new IllegalArgumentException("Для управления ивентом нужен авторизованный администратор.");
                                if (rs != null && rs.state().official)
                                    throw new IllegalArgumentException("Официальный ивент защищён; используйте админку ивента.");
                                if (!cmd.matches("wave [1-6]|phase [1-4]|resume|music (wave_[1-6]|phase[1-4]|awakening|rift|overload|last_seal|cinematic|victory|stop)"))
                                    throw new IllegalArgumentException("Недоступная команда ивента.");
                            }
                            var cmdSource = initiator != null ? initiator.createCommandSourceStack()
                                : server.createCommandSourceStack();
                            boolean[] success = {false};
                            server.getCommands().performPrefixedCommand(cmdSource.withSuppressedOutput()
                                .withCallback((ok, n) -> success[0] = ok && n > 0), "cmend " + cmd);
                            if (!success[0]) throw new IllegalArgumentException("Команда ивента отклонена: " + cmd);
                        }
                    }
                    default -> throw new IllegalArgumentException("Неизвестный тип действия.");
                }
            } catch (Exception e) {
                if (slot.actionError.isEmpty()) slot.actionError = a.type + ": " + publicError(e);
            }
        }
    }

    private String paymentActionError(MinecraftServer server, List<ActionSpec> actions) {
        for (ActionSpec a : actions) {
            try {
                String verb = switch (a.type) {
                    case "GATE_OPEN" -> "open"; case "GATE_CLOSE" -> "close";
                    case "GATE_TOGGLE" -> {
                        DungeonLayout.Area gate = findAreaByKey(a.targetKey);
                        if (gate == null || gate.kind() != DungeonLayout.Kind.GATE)
                            throw new IllegalArgumentException("Ворота не найдены: " + a.targetKey);
                        yield gate.enabled() ? "open" : "close";
                    }
                    case "ZONE_ENABLE" -> "enable"; case "ZONE_DISABLE" -> "disable";
                    default -> "";
                };
                if (!verb.isEmpty()) {
                    DungeonLayout.Area area = requireZoneAction(server, a.targetKey, verb);
                    if (area.kind() == DungeonLayout.Kind.GATE &&
                        !new GateMotion(area.toggle("close".equals(verb))).safe(levelByDimension(server, area.dimension())))
                        throw new IllegalArgumentException("Проём занят или не загружен.");
                }
            } catch (RuntimeException e) {
                return a.type + ": " + publicError(e) + " · ключ не потрачен";
            }
        }
        return "";
    }

    private DungeonLayout.Area requireZoneAction(MinecraftServer server, String areaKey, String verb) {
        DungeonLayout.Area area = findAreaByKey(areaKey);
        if (area == null || !area.name().matches("[a-z0-9_-]{1,40}"))
            throw new IllegalArgumentException("Область не найдена: " + areaKey);
        // Match the native editor's claim and polygon reservation checks. Never
        // turn a trigger into a bypass of a published encounter's reservations.
        if (DungeonProgression.claims(area.kind(), area.name()) || DungeonProgression.polygonReserved(area.name()))
            throw new IllegalArgumentException("Область принадлежит опубликованному данжу: " + area.key());
        if (getModule() == null) throw new IllegalArgumentException("Схема данжа недоступна.");
        if (levelByDimension(server, area.dimension()) == null)
            throw new IllegalArgumentException("Мир области не загружен.");
        boolean gate = area.kind() == DungeonLayout.Kind.GATE;
        if (gate ? !("open".equals(verb) || "close".equals(verb))
                 : !("enable".equals(verb) || "disable".equals(verb)))
            throw new IllegalArgumentException("Неверное действие для типа области: " + area.key());
        return area;
    }

    private void dispatchZoneVerb(MinecraftServer server, String areaKey, String verb) throws ReflectiveOperationException {
        DungeonLayout.Area area = requireZoneAction(server, areaKey, verb);
        DungeonModule module = getModule();
        ServerLevel level = levelByDimension(server, area.dimension());
        if (area.kind() == DungeonLayout.Kind.GATE) {
            if (mModuleGate == null) {
                mModuleGate = DungeonModule.class.getDeclaredMethod("gate", ServerLevel.class, DungeonLayout.Area.class, boolean.class);
                mModuleGate.setAccessible(true);
            }
            // Native GateMotion.safe checks real geometry, held chunks and occupancy.
            mModuleGate.invoke(module, level, area, "close".equals(verb));
        } else {
            if (!"enable".equals(verb) && !"disable".equals(verb))
                throw new IllegalArgumentException("Неизвестная операция области.");
            boolean enable = "enable".equals(verb);
            if (area.enabled() != enable) {
                // Use the same native save method as the signed interactive editor.
                ((DungeonLayoutAccess)(Object)module).copimineStudioSave(getLayout().put(area.toggle(enable)));
            }
            if (!enable) {
                LiveSlot target = live.get(area.key().toUpperCase(Locale.ROOT));
                if (target != null) pauseSlot(target, "Выключен");
                if (area.kind() == DungeonLayout.Kind.ENTRY) {
                    if (fModuleOccupied == null) {
                        fModuleOccupied = DungeonModule.class.getDeclaredField("occupied");
                        fModuleOccupied.setAccessible(true);
                    }
                    ((Set<?>) fModuleOccupied.get(module)).remove(area.name());
                }
            }
        }
    }

    private static String publicError(Throwable e) {
        if (e instanceof InvocationTargetException ite && ite.getCause() != null) e = ite.getCause();
        if (e instanceof IllegalArgumentException && e.getMessage() != null)
            return e.getMessage().substring(0, Math.min(250, e.getMessage().length()));
        return "внутренняя ошибка (" + e.getClass().getSimpleName() + ")";
    }

    private boolean canRun(TriggerSpec spec) {
        return spec.enabled && usableArea(findAreaByKey(spec.areaKey));
    }

    private static boolean usableArea(DungeonLayout.Area area) {
        return area != null && (area.kind() == DungeonLayout.Kind.GATE || area.enabled());
    }

    private static void pauseSlot(LiveSlot slot, String detail) {
        slot.prevOverall = false; slot.latchOn = false; slot.stayTicks = 0;
        slot.delayRemain = 0; slot.sequenceStep = 0; slot.lastMask = 0; slot.scheduledMask = 0;
        slot.lastInteractTick = -9999L; slot.lastInteractPlayer = null; slot.lastInteractBlock = "";
        slot.lastDetail = detail;
    }

    private static boolean eligible(ServerPlayer p) {
        return p != null && !p.hasDisconnected() && !p.isSpectator() && p.isAlive() && AuthModule.isAuthenticated(p);
    }

    // ===== Helpers =====

    private RuntimeTriggerState buildRuntimeState(String areaKey, TriggerSpec spec, LiveSlot slot) {
        RuntimeTriggerState st = new RuntimeTriggerState(areaKey);
        if (spec == null || !spec.enabled) {
            st.status = "DISABLED";
            st.detail = "Выключен";
            return st;
        }
        if (slot == null) {
            st.status = usableArea(findAreaByKey(areaKey)) ? "IDLE" : "DISABLED";
            st.detail = "IDLE".equals(st.status) ? "Готов" : "Область выключена или отсутствует";
            return st;
        }
        st.activeNow = slot.latchOn || slot.prevOverall;
        st.firedCount = slot.firedCount;
        st.delayRemainTicks = slot.delayRemain;
        st.cooldownRemainTicks = slot.cooldownRemain;
        st.sequenceStep = slot.sequenceStep;
        st.conditionMask = slot.lastMask;
        st.detail = slot.lastDetail;
        if (!usableArea(findAreaByKey(areaKey))) {
            st.status = "DISABLED";
            st.activeNow = false;
            st.detail = "Область выключена или отсутствует";
        } else if (!slot.actionError.isEmpty()) {
            st.status = "ERROR";
            st.detail = slot.actionError;
        } else if (slot.delayRemain > 0) st.status = "DELAY";
        else if (slot.cooldownRemain > 0) st.status = "COOLDOWN";
        else if (slot.latchOn) st.status = "ACTIVE";
        else if (slot.firedCount > 0 && "ONCE".equals(spec.mode)) st.status = "FIRED";
        else st.status = "ARMED";
        return st;
    }

    private List<ServerPlayer> playersInside(ServerLevel level, DungeonLayout.Area area) {
        List<ServerPlayer> out = new ArrayList<>();
        String dim = level.dimension().identifier().toString();
        for (ServerPlayer sp : level.players()) {
            if (!eligible(sp)) continue;
            BlockPos p = sp.blockPosition();
            if (area.contains(dim, p.getX(), p.getY(), p.getZ())) out.add(sp);
        }
        return out;
    }

    private List<ServerPlayer> resolveAudience(MinecraftServer server, ServerLevel level, DungeonLayout.Area area, int radius) {
        if (radius >= 900) return server.getPlayerList().getPlayers().stream().filter(DungeonLogicEngine::eligible).toList();
        if (area == null) return List.of();
        if (radius <= 0) return playersInside(level, area);
        int[] c = area.box().center();
        double r2 = (double) radius * radius;
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer sp : level.players()) {
            if (eligible(sp) && sp.distanceToSqr(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5) <= r2) out.add(sp);
        }
        return out;
    }

    private int countMatchingItems(ServerPlayer sp, String itemQuery) {
        String q = itemQuery.trim().toLowerCase(Locale.ROOT);
        int total = 0;
        var inv = sp.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty()) continue;
            if (matchesItem(st, q)) total += st.getCount();
        }
        return total;
    }

    // Reserve counts on actual stacks. Mutate only after the entire payment succeeds.
    private boolean payKeys(TriggerSpec spec, int mask, List<ServerPlayer> inside) {
        if ("NONE".equals(spec.logicOp) || "NOT_ALL".equals(spec.logicOp)) return true;
        boolean sequence = "SEQUENCE".equals(spec.logicOp);
        int needed = switch (spec.logicOp) {
            case "ANY" -> 1;
            case "AT_LEAST_N" -> Math.min(spec.conditions.size(), Math.max(1, spec.minCount));
            default -> spec.conditions.size();
        };
        List<ConditionSpec> costs = new ArrayList<>();
        for (int i = 0; i < spec.conditions.size(); i++) {
            if (!sequence && (mask & (1 << i)) == 0) continue;
            ConditionSpec c = spec.conditions.get(i);
            if ("HAS_ITEM".equals(c.type) && c.consume && !c.negated) costs.add(c);
            else needed--;
        }
        if (needed <= 0) return true;
        Map<ItemStack, Integer> reserved = new IdentityHashMap<>();
        Set<ServerPlayer> payers = new HashSet<>();
        for (ConditionSpec cost : costs) {
            String query = cost.paramText.trim().toLowerCase(Locale.ROOT);
            if (query.isEmpty()) continue;
            for (ServerPlayer sp : inside) {
                var inv = sp.getInventory();
                int left = Math.max(1, cost.paramInt);
                Map<ItemStack, Integer> parts = new IdentityHashMap<>();
                for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
                    ItemStack stack = inv.getItem(i);
                    if (stack.isEmpty() || !matchesItem(stack, query)) continue;
                    int take = Math.min(left, stack.getCount() - reserved.getOrDefault(stack, 0));
                    if (take > 0) parts.put(stack, take);
                    left -= take;
                }
                if (left > 0) continue;
                parts.forEach((stack, n) -> reserved.merge(stack, n, Integer::sum));
                payers.add(sp);
                needed--;
                break;
            }
            if (needed == 0) break;
        }
        if (needed > 0) return false;
        reserved.forEach(ItemStack::shrink);
        for (ServerPlayer payer : payers) {
            payer.getInventory().setChanged();
            payer.containerMenu.broadcastChanges();
        }
        return true;
    }

    private boolean matchesItem(ItemStack st, String q) {
        String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return false;
        if (q.contains(":")) return id.equals(q);
        if (id.endsWith(":" + q)) return true;
        String name = st.getHoverName().getString().toLowerCase(Locale.ROOT);
        return name.contains(q);
    }

    private SoundEvent resolveSound(String key) {
        return switch (DungeonLogicModel.safe(key, "gate_open").toLowerCase(Locale.ROOT)) {
            case "gate_close" -> SoundEvents.IRON_DOOR_CLOSE;
            case "bell" -> SoundEvents.BELL_BLOCK;
            case "warden_pulse" -> SoundEvents.WARDEN_HEARTBEAT;
            case "portal" -> SoundEvents.PORTAL_TRIGGER;
            case "anvil" -> SoundEvents.ANVIL_LAND;
            case "levelup" -> SoundEvents.PLAYER_LEVELUP;
            case "amethyst" -> SoundEvents.AMETHYST_BLOCK_CHIME;
            case "alarm" -> SoundEvents.RAID_HORN.value();
            case "thunder" -> SoundEvents.LIGHTNING_BOLT_THUNDER;
            default -> SoundEvents.IRON_DOOR_OPEN;
        };
    }

    private ParticleOptions resolveParticle(String key) {
        return switch (DungeonLogicModel.safe(key, "portal").toLowerCase(Locale.ROOT)) {
            case "flame" -> ParticleTypes.FLAME;
            case "soul_flame" -> ParticleTypes.SOUL_FIRE_FLAME;
            case "redstone" -> ParticleTypes.ELECTRIC_SPARK;
            case "enchant" -> ParticleTypes.ENCHANT;
            case "smoke" -> ParticleTypes.LARGE_SMOKE;
            case "flash" -> ParticleTypes.END_ROD;
            default -> ParticleTypes.PORTAL;
        };
    }

    private Holder<MobEffect> resolveEffect(String key) {
        return switch (DungeonLogicModel.safe(key, "speed").toLowerCase(Locale.ROOT)) {
            case "strength" -> MobEffects.STRENGTH;
            case "regeneration" -> MobEffects.REGENERATION;
            case "resistance" -> MobEffects.RESISTANCE;
            case "night_vision" -> MobEffects.NIGHT_VISION;
            case "darkness" -> MobEffects.DARKNESS;
            case "slowness" -> MobEffects.SLOWNESS;
            case "glowing" -> MobEffects.GLOWING;
            case "levitation" -> MobEffects.LEVITATION;
            default -> MobEffects.SPEED;
        };
    }

    private ServerLevel levelByDimension(MinecraftServer server, String dim) {
        for (ServerLevel sl : server.getAllLevels()) {
            if (sl.dimension().identifier().toString().equals(dim)) return sl;
        }
        return null;
    }

    private DungeonLayout.Area findAreaByKey(String areaKey) {
        return findAreaByKey(getLayout(), areaKey);
    }

    private DungeonLayout.Area findAreaByKey(DungeonLayout layout, String areaKey) {
        if (layout == null || areaKey == null || areaKey.isBlank()) return null;
        String target = areaKey.trim().toUpperCase(Locale.ROOT);
        for (DungeonLayout.Area a : layout.all()) {
            if (a.key().equalsIgnoreCase(target)) return a;
        }
        return null;
    }

    // ===== Reflection bridge to DungeonModule (zero bytecode modification) =====

    private static DungeonModule getModule() {
        try {
            if (fModuleCurrent == null) {
                fModuleCurrent = DungeonModule.class.getDeclaredField("current");
                fModuleCurrent.setAccessible(true);
            }
            return (DungeonModule) fModuleCurrent.get(null);
        } catch (Throwable t) {
            return null;
        }
    }

    public static DungeonLayout getLayout() {
        try {
            DungeonModule m = getModule();
            if (m == null) return null;
            if (fModuleLayout == null) {
                fModuleLayout = DungeonModule.class.getDeclaredField("layout");
                fModuleLayout.setAccessible(true);
            }
            return (DungeonLayout) fModuleLayout.get(m);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean setModulePoint(ServerPlayer player, BlockPos pos, boolean first) {
        try {
            DungeonModule m = getModule();
            if (m == null) return false;
            if (mModulePoint == null) {
                mModulePoint = DungeonModule.class.getDeclaredMethod("point", ServerPlayer.class, BlockPos.class, boolean.class);
                mModulePoint.setAccessible(true);
            }
            mModulePoint.invoke(m, player, pos, first);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ===== Atomic JSON Persistence =====

    private synchronized void loadStore() {
        try {
            if (Files.exists(storePath)) {
                String raw = Files.readString(storePath, StandardCharsets.UTF_8);
                StoreData parsed = GSON.fromJson(raw, StoreData.class);
                if (parsed == null || parsed.schema != 1)
                    throw new IllegalArgumentException("Неверная версия или пустое хранилище.");
                if (parsed.triggers == null || parsed.meta == null || parsed.defaultFlags == null)
                    throw new IllegalArgumentException("Неполная структура хранилища.");
                for (var entry : parsed.triggers.entrySet()) {
                    if (entry.getValue() == null) throw new IllegalArgumentException("Пустой триггер.");
                    entry.getValue().sanitize();
                    if (!entry.getKey().equals(entry.getValue().areaKey)) throw new IllegalArgumentException("Некорректный ключ триггера.");
                }
                if (parsed.meta.containsValue(null) || parsed.defaultFlags.containsValue(null))
                    throw new IllegalArgumentException("Пустая запись хранилища.");
                store = parsed;
                flags.clear();
                flags.putAll(store.defaultFlags);
            }
        } catch (Exception e) {
            store = new StoreData();
            flags.clear();
            storeError = "Не удалось открыть dungeon_logic.json; оригинал сохранён. Исправьте файл и перезапустите сервер.";
            System.err.println("[CopiMine Dungeon] " + storeError);
        }
    }

    private void writableStore() {
        if (!storeError.isEmpty()) throw new IllegalArgumentException(storeError);
    }

    private synchronized void saveStore() {
        writableStore();
        Path tmp = null;
        try {
            Files.createDirectories(storePath.getParent());
            tmp = Files.createTempFile(storePath.getParent(), "dungeon_logic-", ".tmp");
            Files.writeString(tmp, GSON.toJson(store), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, storePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, storePath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Не удалось сохранить логику данжа. Предыдущие настройки сохранены.");
        } finally {
            if (tmp != null) try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
        }
    }
}
