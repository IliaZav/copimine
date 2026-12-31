package me.copimine.fabric.admin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import me.copimine.fabric.anticheat.AppealDossier;
import me.copimine.fabric.anticheat.ServerCheatGuard;
import me.copimine.fabric.anticheat.SupremeAdmins;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.brew.BrewBlueprintModule;
import me.copimine.fabric.brew.BrewLabModule;
import me.copimine.fabric.election.ElectionModule;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.items.EventItems;
import me.copimine.fabric.moderation.GriefRollbackEngine;
import me.copimine.fabric.narcotics.NarcoticsAdminApi;
import me.copimine.fabric.narcotics.NarcoticsModule;
import me.copimine.fabric.world.WorldModule;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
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
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/**
 * Unified server-side engine for CopiMine's R111 In-Game Admin Hub (/cmadmin, /admin, /cmworld, /cmhub).
 * Enforces strict operator permissions, Supreme Admin unbannable guards, live Freeze/Mute/Vanish,
 * interactive live Inventory & Enderchest editors, custom artifact/item delivery into main hand,
 * authentic narcotic trip control & detox, 31 non-destructive multi-stage pranks, player physics,
 * safe entity purge, gamerule/world/border controls, End Rift event/boss/music triggers,
 * brewing plant controls, anti-cheat appeals & plugin dispatch.
 */
public final class AdminHubServer {
    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static final long STARTED_MS = System.currentTimeMillis();
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    public static final int TAB_OVERVIEW = 0;
    public static final int TAB_PLAYERS = 1;
    public static final int TAB_WORLD = 2;
    public static final int TAB_EVENT = 3;
    public static final int TAB_BREW = 4;
    public static final int TAB_MODERATION = 5;
    public static final int TAB_PLUGINS = 6;

    private static final Set<String> SUPREME_PEER_SAFE_ACTIONS = Set.of(
        "pm", "player_report", "route_player", "route_hint", "tp_to",
        "heal", "feed", "extinguish", "repair_hand", "xp_add",
        "give_artifact", "give_event_item", "give_kit", "give_named_item",
        "trip_clear", "trip_detox", "trip_give", "trip_item", "trip_status", "trip_all",
        "prank", "prank_stop"
    );

    private record FreezeAnchor(ServerLevel level, Vec3 pos) {}

    private static final Map<UUID, FreezeAnchor> FROZEN = new ConcurrentHashMap<>();
    private static final Set<UUID> MUTED = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> VANISHED = ConcurrentHashMap.newKeySet();
    private static final Deque<String> AUDIT_FEED = new ArrayDeque<>(24);
    private static volatile boolean globalChatMuted = false;

    private static final DimensionConfirmations DIMENSION_CONFIRM = new DimensionConfirmations();
    private AdminHubServer() {}

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;
        GriefRollbackEngine.init();

        CommandRegistrationCallback.EVENT.register((disp, ctx, sel) -> {
            disp.register(Commands.literal("cmroute")
                .executes(c -> me.copimine.fabric.event.RouteGuide.explain(c.getSource().getPlayerOrException(), ""))
                .then(Commands.literal("on").executes(c -> me.copimine.fabric.event.RouteGuide.explain(c.getSource().getPlayerOrException(), "on")))
                .then(Commands.literal("off").executes(c -> me.copimine.fabric.event.RouteGuide.explain(c.getSource().getPlayerOrException(), "off"))));
            for (String alias : List.of("cmhub", "admin")) {
                var root = Commands.literal(alias)
                    .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                    .executes(c -> openHub(c.getSource(), TAB_OVERVIEW) ? 1 : 0);
                for (var entry : Map.of(
                    "overview", TAB_OVERVIEW,
                    "players", TAB_PLAYERS,
                    "world", TAB_WORLD,
                    "event", TAB_EVENT,
                    "brew", TAB_BREW,
                    "ac", TAB_MODERATION,
                    "plugins", TAB_PLUGINS
                ).entrySet()) {
                    int tabId = entry.getValue();
                    root.then(Commands.literal(entry.getKey()).executes(c -> openHub(c.getSource(), tabId) ? 1 : 0));
                }
                root.then(Commands.literal("server").executes(c -> openHub(c.getSource(), 7) ? 1 : 0));
                root.then(Commands.literal("dungeon").executes(c -> {
                    var player = c.getSource().getPlayerOrException();
                    var server = c.getSource().getServer();
                    if (!isAdmin(server, player)) return 0;
                    server.getCommands().performPrefixedCommand(c.getSource(), "cmdungeon editor");
                    return 1;
                }));
                disp.register(root);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(AdminHubWire.RefreshRequest.ID, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            MinecraftServer server = ctx.server();
            server.execute(() -> {
                if (!isAdmin(server, player)) return;
                sendSnapshot(server, player, -1);
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(AdminHubWire.ActionRequest.ID, (payload, ctx) -> {
            ServerPlayer player = ctx.player();
            MinecraftServer server = ctx.server();
            server.execute(() -> {
                if (!isAdmin(server, player)) {
                    recordAudit("DENIED " + player.getGameProfile().name() + " -> " + payload.action());
                    return;
                }
                if (payload.action().equals("end_toggle") || payload.action().equals("nether_toggle")) {
                    boolean end = payload.action().equals("end_toggle"), before = end ? WorldModule.endOpen() : WorldModule.netherOpen();
                    if (payload.arg2().isEmpty()) {
                        if (!ServerPlayNetworking.canSend(player, AdminHubWire.ConfirmDimension.ID)) {
                            sendFeedback(player, false, "Для подтверждения обновите клиент через лаунчер.");
                            return;
                        }
                        String nonce = DIMENSION_CONFIRM.prepare(player.getUUID(), player.connection, payload.action(), before, server.getTickCount());
                        ServerPlayNetworking.send(player, new AdminHubWire.ConfirmDimension(payload.action(), nonce, (before ? "Закрыть" : "Открыть") + " доступ в " + (end ? "Энд" : "Незер") + " для всех? Нажмите ещё раз в течение 10 секунд."));
                        return;
                    }
                    if (!DIMENSION_CONFIRM.take(player.getUUID(), player.connection, payload.action(), before, payload.arg2(), server.getTickCount())) {
                        sendFeedback(player, false, "Подтверждение устарело или состояние мира изменилось.");
                        return;
                    }
                }
                Result res = executeAction(server, player, payload.action(), payload.target(), payload.arg1(), payload.arg2());
                sendFeedback(player, res.ok(), res.message());
                sendSnapshot(server, player, -1);
            });
        });

        ServerTickEvents.END_SERVER_TICK.register(AdminHubServer::onTick);

        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) -> {
            if (sender == null) return true;
            MinecraftServer srv = sender.level().getServer();
            if (SupremeAdmins.isSupreme(sender)) return true;
            if (MUTED.contains(sender.getUUID())) {
                sender.sendOverlayMessage(Component.literal("Вы замьючены администратором."));
                return false;
            }
            if (globalChatMuted && !isAdmin(srv, sender)) {
                sender.sendOverlayMessage(Component.literal("Общий чат временно отключён администрацией."));
                return false;
            }
            return true;
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer p = handler.getPlayer();
            if (p != null) {
                VANISHED.remove(p.getUUID());
                VISITS.remove(p.getUUID());
                AdminPrankEngine.onDisconnect(p);
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            AdminPrankEngine.clearAll(s);
            FROZEN.clear();
            MUTED.clear();
            VANISHED.clear();
            VISITS.clear();
            globalChatMuted = false;
        });
    }

    public static boolean isAdmin(MinecraftServer server, ServerPlayer player) {
        if (server == null || player == null) return false;
        try {
            if (!SupremeAdmins.hasVerifiedSession(player)) return false;
            if (SupremeAdmins.isSupreme(player)) return true;
            if (server.getPlayerList().isOp(player.nameAndId())) return true;
            return new PermissionCheck.Require(Permissions.COMMANDS_ADMIN).check(player.permissions());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Hooked from AdminModule.openConsole & WorldModule so /cmadmin, /admin, /cmworld open ONE unified AdminHubScreen! */
    public static boolean openHub(CommandSourceStack source, int tab) {
        if (source == null) return false;
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Throwable t) {
            return false;
        }
        MinecraftServer server = source.getServer();
        if (!isAdmin(server, player)) {
            source.sendFailure(Component.literal("Недостаточно прав администратора."));
            return false;
        }
        if (!ServerPlayNetworking.canSend(player, AdminHubWire.SyncFrame.ID)) {
            return false;
        }
        sendSnapshot(server, player, Math.clamp(tab, 0, 7));
        return true;
    }

    private record Visit(ServerLevel level, Vec3 pos, float yaw, float pitch, GameType mode) {}
    private static final java.util.Map<UUID, Visit> VISITS = new java.util.HashMap<>();

    public static int parseTab(String word) {
        if (word == null) return TAB_OVERVIEW;
        return switch (word.toLowerCase(Locale.ROOT)) {
            case "1", "players", "player" -> TAB_PLAYERS;
            case "2", "world" -> TAB_WORLD;
            case "server" -> 7;
            case "3", "event", "boss", "rift" -> TAB_EVENT;
            case "4", "brew", "lab" -> TAB_BREW;
            case "5", "mod", "moderation", "ac", "anticheat" -> TAB_MODERATION;
            case "6", "plugins", "eco", "console" -> TAB_PLUGINS;
            case "7", "access", "maintenance" -> 7;
            default -> TAB_OVERVIEW;
        };
    }

    private static void onTick(MinecraftServer server) {
        int tick = server.getTickCount();
        me.copimine.fabric.event.RouteGuide.tick(server);
        AdminPrankEngine.tick(server);
        if (tick % 100 == 0) DIMENSION_CONFIRM.clearExpired(tick);
        if (!FROZEN.isEmpty() && tick % 2 == 0) {
            for (var entry : FROZEN.entrySet()) {
                ServerPlayer target = server.getPlayerList().getPlayer(entry.getKey());
                if (target == null) continue;
                FreezeAnchor a = entry.getValue();
                if (target.level() == a.level() && target.position().distanceToSqr(a.pos()) > 0.16) {
                    target.teleportTo(a.level(), a.pos().x, a.pos().y, a.pos().z, Set.of(), target.getYRot(), target.getXRot(), false);
                }
                if (tick % 40 == 0) {
                    target.sendOverlayMessage(Component.literal("Вы заморожены администратором"));
                }
            }
        }
        if (!VANISHED.isEmpty() && tick % 20 == 0) {
            for (UUID id : VANISHED) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null) {
                    p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 60, 0, true, false, false));
                    p.setInvisible(true);
                }
            }
        }
    }

    static boolean chatPaused() { return globalChatMuted; }
    public static boolean isFrozen(UUID id) { return FROZEN.containsKey(id); }
    public static boolean isMuted(UUID id) { return MUTED.contains(id); }
    public static boolean isVanished(UUID id) { return VANISHED.contains(id); }
    public static boolean isGlobalChatMuted() { return globalChatMuted; }

    public record Result(boolean ok, String message) {}

    /** Authoritative, directly testable action dispatcher used by AdminHubScreen packets & AdminHubTrial107. */
    public static Result executeAction(MinecraftServer server, ServerPlayer actor,
                                       String action, String targetStr, String arg1, String arg2) {
        if (!isAdmin(server, actor)) {
            return new Result(false, "Нет прав администратора.");
        }
        // The panel binds its selection to the live profile, never to the row index.
        if (targetStr != null && targetStr.indexOf('#') >= 0) {
            String[] ref = targetStr.split("#", -1);
            var current = ref.length == 2 ? findOnline(server, ref[0]) : null;
            if (current == null || !current.getUUID().toString().equals(ref[1]) || !SupremeAdmins.hasVerifiedSession(current))
                return new Result(false, "Игрок вышел или сессия не подтверждена. Выберите его заново.");
            targetStr = current.getGameProfile().name();
        }
        var peer = targetStr == null || targetStr.isBlank() ? null : findOnline(server, targetStr.trim());
        String actLower = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        // Authenticated operators cannot act through the hub on peer owners or equal operators.
        // Co-owners (both Supreme Admins) may only use safe non-punitive helper/item/prank actions on each other.
        if (peer != null && peer != actor) {
            boolean actorSup = SupremeAdmins.isSupreme(actor);
            boolean peerSup = SupremeAdmins.isSupremeUuid(peer.getUUID());
            if (peerSup && !(actorSup && SUPREME_PEER_SAFE_ACTIONS.contains(actLower))) {
                return new Result(false, "Цель защищена уровнем доступа.");
            }
            if (!peerSup && server.getPlayerList().isOp(peer.nameAndId()) && !actorSup) {
                return new Result(false, "Цель защищена уровнем доступа.");
            }
        }
        return performApproved(server, actor, actor.getGameProfile().name(), action, targetStr, arg1, arg2);
    }

    // Package-private: only this in-game dispatcher and the separately authenticated, typed bridge call this.
    static Result performApproved(MinecraftServer server, ServerPlayer actor, String actorLabel, String action, String targetStr, String arg1, String arg2) {
        String act = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
        String targetName = targetStr == null ? "" : targetStr.trim();
        String a1 = arg1 == null ? "" : arg1.trim();
        String a2 = arg2 == null ? "" : arg2.trim();
        ServerLevel overworld = server.overworld();

        try {
            switch (act) {
                // ===== TAB 0: OVERVIEW =====
                case "whitelist_toggle" -> {
                    boolean next = !server.getPlayerList().isUsingWhitelist();
                    runCommand(server, actor, next ? "whitelist on" : "whitelist off");
                    return new Result(true, "Белый список: " + (next ? "ВКЛ" : "ВЫКЛ"));
                }
                case "allow_add", "allow_remove" -> {
                    if (actor == null || !a1.matches("[A-Za-z0-9_]{1,16}")) return new Result(false, "Укажи точный ник игрока.");
                    var list = server.getPlayerList().getWhiteList();
                    if (act.equals("allow_add")) {
                        var p = findOnline(server, a1);
                        if (p != null) {
                            if (!SupremeAdmins.hasVerifiedSession(p)) return new Result(false, "Сначала дождись входа игрока.");
                            if (list.get(p.nameAndId()) != null) return new Result(false, "Игрок уже в списке.");
                            list.add(new net.minecraft.server.players.UserWhiteListEntry(p.nameAndId()));
                        } else {
                            runCommand(server, actor, "whitelist add " + a1);
                        }
                        if (Arrays.stream(server.getPlayerList().getWhiteListNames()).noneMatch(a1::equalsIgnoreCase))
                            return new Result(false, "Профиль не найден. Проверь ник.");
                    } else {
                        var rows = list.getEntries().stream().map(e -> e.getUser()).filter(p -> p != null && p.name().equalsIgnoreCase(a1)).toList();
                        if (rows.size() != 1) return new Result(false, "Не найдено точное совпадение.");
                        var user = rows.getFirst();
                        if (!user.id().toString().equals(a2)) return new Result(false, "Список изменился. Обнови выбор.");
                        if (SupremeAdmins.isSupreme(user) || server.getPlayerList().isOp(user) || user.id().equals(actor.getUUID()))
                            return new Result(false, "Профиль администратора защищён.");
                        list.remove(user);
                    }
                    recordAudit(actor, act + " " + a1);
                    return new Result(true, (act.equals("allow_add") ? "Доступ добавлен · " : "Запись удалена · ") + a1);
                }
                case "save_all" -> {
                    server.saveEverything(false, true, false);
                    recordAudit(actor, "save-all");
                    return new Result(true, "Мир и данные сохранены.");
                }
                case "broadcast" -> {
                    if (a1.isEmpty()) return new Result(false, "Введите текст объявления.");
                    Component msg = Component.literal("§a[CopiMine] §f" + a1);
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) p.sendSystemMessage(msg);
                    recordAudit(actor, "broadcast: " + clip(a1, 40));
                    return new Result(true, "Объявление отправлено всем игрокам.");
                }
                case "title_all" -> {
                    if (a1.isEmpty()) return new Result(false, "Введите заголовок баннера.");
                    var tPkt = new ClientboundSetTitleTextPacket(Component.literal("§a" + a1));
                    var sPkt = new ClientboundSetSubtitleTextPacket(Component.literal("§7" + a2));
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                        p.connection.send(tPkt);
                        if (!a2.isEmpty()) p.connection.send(sPkt);
                    }
                    recordAudit(actor, "title: " + clip(a1, 40));
                    return new Result(true, "Заголовок показан всем игрокам.");
                }

                // ===== TAB 1: PLAYERS (HELP / TELEPORT / INVENTORY) =====
                case "pm", "route_player", "route_hint", "extinguish", "player_report" -> {
                    var target = findOnline(server, targetName);
                    if (actor == null || target == null || !SupremeAdmins.hasVerifiedSession(target))
                        return new Result(false, "Нужен игрок с подтверждённым входом.");
                    String name = target.getGameProfile().name();
                    String message;
                    if (act.equals("pm")) {
                        if (a1.isBlank() || a1.length() > 140 || a1.indexOf('§') >= 0 || a1.chars().anyMatch(Character::isISOControl))
                            return new Result(false, "Введите сообщение до 140 символов без форматирования.");
                        target.sendSystemMessage(Component.literal("§6Администратор " + actorLabel + " §8› §f" + a1));
                        message = "Личное сообщение отправлено игроку " + name;
                    } else if (act.equals("extinguish")) {
                        target.clearFire();
                        message = "Огонь потушен · " + name;
                    } else if (act.equals("player_report")) {
                        String hand = target.getMainHandItem().isEmpty() ? "пусто" : target.getMainHandItem().getHoverName().getString();
                        message = name + " · ур." + target.experienceLevel + " · броня " + target.getArmorValue()
                            + " · в руке: " + clip(hand, 24) + " · " + target.blockPosition().toShortString();
                    } else {
                        message = me.copimine.fabric.event.RouteGuide.next(target, true);
                        if (act.equals("route_hint")) target.sendSystemMessage(Component.literal("§6Маршрут §8› §f" + message));
                    }
                    recordAudit(actor, act + " " + name);
                    return new Result(true, message);
                }
                case "tp_to" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    actor.teleportTo(t.level(), t.getX(), t.getY(), t.getZ(), Set.of(), t.getYRot(), t.getXRot(), false);
                    recordAudit(actor, "tp_to " + t.getGameProfile().name());
                    return new Result(true, "Телепорт к " + t.getGameProfile().name());
                }
                case "tp_here" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    t.teleportTo(actor.level(), actor.getX(), actor.getY(), actor.getZ(), Set.of(), actor.getYRot(), actor.getXRot(), false);
                    recordAudit(actor, "tp_here " + t.getGameProfile().name());
                    return new Result(true, "Игрок " + t.getGameProfile().name() + " телепортирован к вам.");
                }
                case "tp_spawn" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    BlockPos sp = overworld.getRespawnData().pos();
                    t.teleportTo(overworld, sp.getX() + 0.5, sp.getY() + 0.5, sp.getZ() + 0.5, Set.of(), 0f, 0f, false);
                    recordAudit(actor, "tp_spawn " + t.getGameProfile().name());
                    return new Result(true, "Игрок отправлен на спавн: " + t.getGameProfile().name());
                }
                case "tp_arena" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    RiftService rift = RiftService.get();
                    if (rift == null || rift.arena() == null) return new Result(false, "Арена Разлома не задана.");
                    var ar = rift.arena();
                    t.teleportTo(overworld, ar.x() + 0.5, ar.y() + 2.0, ar.z() + 0.5, Set.of(), 0f, 0f, false);
                    recordAudit(actor, "tp_arena " + t.getGameProfile().name());
                    return new Result(true, "Игрок перенесён на арену Разлома: " + t.getGameProfile().name());
                }
                case "spectate" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    if (actor == null || actor == t) return new Result(false, "Выбери другого игрока.");
                    var visit = new Visit(actor.level(), actor.position(), actor.getYRot(), actor.getXRot(), actor.gameMode.getGameModeForPlayer());
                    if (!actor.isSpectator() && !actor.setGameMode(GameType.SPECTATOR)) return new Result(false, "Режим наблюдения недоступен.");
                    if (!actor.teleportTo(t.level(), t.getX(), t.getY(), t.getZ(), Set.of(), t.getYRot(), t.getXRot(), false)) {
                        actor.setGameMode(visit.mode());
                        return new Result(false, "Не удалось переместиться.");
                    }
                    VISITS.putIfAbsent(actor.getUUID(), visit);
                    actor.setCamera(t);
                    recordAudit(actor, "spectate " + t.getGameProfile().name());
                    return new Result(true, "Наблюдение за " + t.getGameProfile().name());
                }
                case "return_visit" -> {
                    var v = actor == null ? null : VISITS.get(actor.getUUID());
                    if (v == null || !actor.isSpectator()) return new Result(false, "Нет активного наблюдения.");
                    var p = v.pos();
                    var w = v.level();
                    var box = new net.minecraft.world.phys.AABB(p.x - .3, p.y, p.z - .3, p.x + .3, p.y + 1.8, p.z + .3);
                    if (server.getLevel(w.dimension()) != w || !w.hasChunkAt(BlockPos.containing(p))
                        || !w.getWorldBorder().isWithinBounds(box) || !w.noBlockCollision(actor, box))
                        return new Result(false, "Точка возврата занята или не загружена. Проверь место.");
                    actor.setCamera(actor);
                    if (!actor.teleportTo(w, p.x, p.y, p.z, Set.of(), v.yaw(), v.pitch(), false))
                        return new Result(false, "Точка возврата недоступна.");
                    actor.setGameMode(v.mode());
                    VISITS.remove(actor.getUUID());
                    recordAudit(actor, "return_visit");
                    return new Result(true, "Наблюдение завершено. Режим восстановлен.");
                }
                case "heal" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    t.setHealth(t.getMaxHealth());
                    t.getFoodData().setFoodLevel(20);
                    t.getFoodData().setSaturation(20.0f);
                    t.clearFire();
                    recordAudit(actor, "heal " + t.getGameProfile().name());
                    return new Result(true, "Вылечен и накормлен: " + t.getGameProfile().name());
                }
                case "feed" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    t.getFoodData().setFoodLevel(20);
                    t.getFoodData().setSaturation(20.0f);
                    recordAudit(actor, "feed " + t.getGameProfile().name());
                    return new Result(true, "Сытость восстановлена: " + t.getGameProfile().name());
                }
                case "clear_effects" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    t.removeAllEffects();
                    recordAudit(actor, "clear_effects " + t.getGameProfile().name());
                    return new Result(true, "Эффекты сняты: " + t.getGameProfile().name());
                }
                case "full_restore" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    t.setHealth(t.getMaxHealth());
                    t.getFoodData().setFoodLevel(20);
                    t.getFoodData().setSaturation(20.0f);
                    t.clearFire();
                    AdminPrankEngine.stop(t);
                    NarcoticsAdminApi.clearTrip(server, t, true);
                    resetPlayerAttributes(t);
                    recordAudit(actor, "full_restore " + t.getGameProfile().name());
                    return new Result(true, "Полный сброс состояния (HP, трип, приколы, физика): " + t.getGameProfile().name());
                }
                case "repair_hand" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    ItemStack hand = t.getMainHandItem();
                    if (hand.isEmpty()) return new Result(false, "У игрока пусто в руке.");
                    if (!hand.isDamageableItem()) return new Result(false, "Предмет в руке не требует починки.");
                    hand.setDamageValue(0);
                    t.inventoryMenu.broadcastChanges();
                    recordAudit(actor, "repair_hand " + t.getGameProfile().name());
                    return new Result(true, "Предмет в руке починен: " + hand.getHoverName().getString());
                }
                case "take_hand" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    ItemStack hand = t.getMainHandItem();
                    if (hand.isEmpty()) return new Result(false, "У игрока пусто в руке.");
                    ItemStack taken = hand.copy();
                    String itemName = taken.getHoverName().getString();
                    t.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    t.inventoryMenu.broadcastChanges();
                    if (actor != null && actor != t) give(actor, taken);
                    recordAudit(actor, "take_hand " + t.getGameProfile().name() + " " + clip(itemName, 24));
                    return new Result(true, "Изъято из руки " + t.getGameProfile().name() + ": " + itemName);
                }
                case "clear_inv" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    t.getInventory().clearContent();
                    t.inventoryMenu.broadcastChanges();
                    recordAudit(actor, "clear_inv " + t.getGameProfile().name());
                    return new Result(true, "Инвентарь очищен: " + t.getGameProfile().name());
                }
                case "xp_add" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    int levels = 10;
                    if (!a1.isEmpty()) {
                        try { levels = Math.clamp(Integer.parseInt(a1), -100, 100); } catch (NumberFormatException ignored) {}
                    }
                    t.giveExperienceLevels(levels);
                    recordAudit(actor, "xp_add " + t.getGameProfile().name() + " " + levels);
                    return new Result(true, "Опыт " + t.getGameProfile().name() + ": " + (levels >= 0 ? "+" : "") + levels + " ур. (сейчас " + t.experienceLevel + ")");
                }
                case "xp_clear" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    t.setExperienceLevels(0);
                    t.setExperiencePoints(0);
                    recordAudit(actor, "xp_clear " + t.getGameProfile().name());
                    return new Result(true, "Опыт сброшен: " + t.getGameProfile().name());
                }

                // ===== TAB 1: CUSTOM ITEMS INTO HAND ("В ЛАПКУ") OR INVENTORY =====
                case "give_artifact" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    Artifacts.ArtifactItem art = resolveArtifact(a1);
                    if (art == null) return new Result(false, "Артефакт не найден: " + a1);
                    boolean intoHand = !"inv".equalsIgnoreCase(a2);
                    if(!me.copimine.fabric.anticheat.PacketEventsBridgeBootstrap.canIssue(new ItemStack(art,1)))return new Result(false,"Выдача временно недоступна: нет точного реестра предмета античита.");
                    if(!NarcoticsAdminApi.grant(t,List.of(new ItemStack(art,1)),intoHand))return new Result(false,"Недостаточно места; ничего не изменено.");
                    t.level().playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 1.15f);
                    t.sendOverlayMessage(Component.literal("§aПолучен кастомный предмет: §f" + art.label()));
                    recordAudit(actor, "give_artifact " + art.id() + " -> " + t.getGameProfile().name() + (intoHand ? " [hand]" : " [inv]"));
                    return new Result(true, "Выдано " + (intoHand ? "в руку " : "") + t.getGameProfile().name() + ": " + art.label());
                }
                case "give_event_item" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    boolean intoHand = !"inv".equalsIgnoreCase(a2);
                    ItemStack stack = switch (a1.toLowerCase(Locale.ROOT)) {
                        case "charge" -> new ItemStack(EventItems.CHARGE, 1);
                        case "note" -> new ItemStack(EventItems.NOTE, 1);
                        case "seal" -> new ItemStack(EventItems.SEAL, 1);
                        case "blueprint_0" -> BrewBlueprintModule.createBlueprintItem(0);
                        case "blueprint_1" -> BrewBlueprintModule.createBlueprintItem(1);
                        case "blueprint_2" -> BrewBlueprintModule.createBlueprintItem(2);
                        case "blueprint_3" -> BrewBlueprintModule.createBlueprintItem(3);
                        default -> ItemStack.EMPTY;
                    };
                    if (stack.isEmpty()) return new Result(false, "Неизвестный предмет события/варки: " + a1);
                    String label = stack.getHoverName().getString();
                    if(!me.copimine.fabric.anticheat.PacketEventsBridgeBootstrap.canIssue(stack))return new Result(false,"Выдача временно недоступна: нет точного реестра предмета/блока античита.");
                    if(!NarcoticsAdminApi.grant(t,List.of(stack),intoHand))return new Result(false,"Недостаточно места; ничего не изменено.");
                    t.level().playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 1.1f);
                    recordAudit(actor, "give_event_item " + a1 + " -> " + t.getGameProfile().name());
                    return new Result(true, "Выдано " + (intoHand ? "в руку " : "") + t.getGameProfile().name() + ": " + label);
                }
                case "give_kit" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    String label;
                    switch (a1.toLowerCase(Locale.ROOT)) {
                        case "netherite" -> {
                            give(t, new ItemStack(Items.NETHERITE_HELMET, 1));
                            give(t, new ItemStack(Items.NETHERITE_CHESTPLATE, 1));
                            give(t, new ItemStack(Items.NETHERITE_LEGGINGS, 1));
                            give(t, new ItemStack(Items.NETHERITE_BOOTS, 1));
                            NarcoticsAdminApi.placeItem(t, new ItemStack(Items.NETHERITE_SWORD, 1), true);
                            give(t, new ItemStack(Items.NETHERITE_PICKAXE, 1));
                            give(t, new ItemStack(Items.SHIELD, 1));
                            label = "Незеритовый комплект";
                        }
                        case "elytra" -> {
                            give(t, new ItemStack(Items.ELYTRA, 1));
                            give(t, new ItemStack(Items.FIREWORK_ROCKET, 64));
                            label = "Элитры + 64 фейерверка";
                        }
                        case "totems" -> {
                            NarcoticsAdminApi.placeItem(t, new ItemStack(Items.TOTEM_OF_UNDYING, 1), true);
                            give(t, new ItemStack(Items.TOTEM_OF_UNDYING, 2));
                            give(t, new ItemStack(Items.GOLDEN_APPLE, 8));
                            label = "Тотемы ×3 + золотые яблоки";
                        }
                        case "food" -> {
                            give(t, new ItemStack(Items.GOLDEN_CARROT, 64));
                            give(t, new ItemStack(Items.GOLDEN_APPLE, 16));
                            label = "Набор еды (64 моркови + 16 яблок)";
                        }
                        case "tools" -> {
                            NarcoticsAdminApi.placeItem(t, new ItemStack(Items.DIAMOND_PICKAXE, 1), true);
                            give(t, new ItemStack(Items.DIAMOND_AXE, 1));
                            give(t, new ItemStack(Items.DIAMOND_SHOVEL, 1));
                            give(t, new ItemStack(Items.TORCH, 64));
                            give(t, new ItemStack(Items.WATER_BUCKET, 1));
                            label = "Алмазные инструменты";
                        }
                        case "brew" -> {
                            grantBrewKit(t);
                            label = "Набор завода варки";
                        }
                        default -> { return new Result(false, "Неизвестный набор: " + a1); }
                    }
                    recordAudit(actor, "give_kit " + a1 + " -> " + t.getGameProfile().name());
                    return new Result(true, "Выдан набор «" + label + "» игроку " + t.getGameProfile().name());
                }
                case "give_named_item" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    boolean intoHand = true;
                    String rawSpec = a1;
                    if (rawSpec.endsWith("|inv")) {
                        intoHand = false;
                        rawSpec = rawSpec.substring(0, rawSpec.length() - 4);
                    } else if (rawSpec.endsWith("|hand")) {
                        rawSpec = rawSpec.substring(0, rawSpec.length() - 5);
                    }
                    ItemStack stack = resolveAnyItem(rawSpec.isBlank() ? "netherite_sword" : rawSpec);
                    if (stack.isEmpty()) return new Result(false, "Предмет не найден: " + rawSpec);
                    if (!a2.isBlank()) {
                        if (a2.length() > 64 || a2.chars().anyMatch(Character::isISOControl))
                            return new Result(false, "Название должно быть до 64 символов.");
                        stack.set(DataComponents.CUSTOM_NAME, Component.literal(a2));
                    }
                    String shown = stack.getHoverName().getString();
                    if(!me.copimine.fabric.anticheat.PacketEventsBridgeBootstrap.canIssue(stack))return new Result(false,"Выдача временно недоступна: нет точного реестра предмета/блока античита.");
                    if(!NarcoticsAdminApi.grant(t,List.of(stack),intoHand))return new Result(false,"Недостаточно места; ничего не изменено.");
                    t.level().playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 1.15f);
                    t.sendOverlayMessage(Component.literal("§aАдминистратор выдал вам: §f" + shown));
                    recordAudit(actor, "give_named_item " + rawSpec + " -> " + t.getGameProfile().name());
                    return new Result(true, "Выдано " + (intoHand ? "в руку " : "") + t.getGameProfile().name() + ": " + shown);
                }

                // ===== TAB 1: NARCOTICS & TRIPS =====
                case "trip_clear" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    String msg = NarcoticsAdminApi.clearTrip(server, t, false);
                    recordAudit(actor, "trip_clear " + t.getGameProfile().name());
                    return new Result(true, msg);
                }
                case "trip_detox" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    String msg = NarcoticsAdminApi.clearTrip(server, t, true);
                    recordAudit(actor, "trip_detox " + t.getGameProfile().name());
                    return new Result(true, msg);
                }
                case "trip_clear_all" -> {
                    boolean full = "full".equalsIgnoreCase(a1) || "true".equalsIgnoreCase(a1) || "1".equals(a1);
                    var res = NarcoticsAdminApi.clearAllOnline(server, full);
                    String msg = res.has("message") ? res.get("message").getAsString() : "Детокс всем онлайн выполнен.";
                    recordAudit(actor, "trip_clear_all full=" + full + " cleared=" + (res.has("clearedCount") ? res.get("clearedCount").getAsInt() : 0));
                    return new Result(true, msg);
                }
                case "trip_status" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    return new Result(true, NarcoticsAdminApi.statusSummary(t));
                }
                case "trip_give" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    String msg = NarcoticsAdminApi.applyTrip(server, t, a1);
                    if (msg == null) return new Result(false, "Вещество не найдено: " + a1);
                    recordAudit(actor, "trip_give " + a1 + " -> " + t.getGameProfile().name());
                    return new Result(true, msg);
                }
                case "trip_all" -> {
                    ServerPlayer t=targetOrSelf(server,actor,targetName);
                    if(t==null)return new Result(false,"Игрок не в сети.");
                    int n=NarcoticsAdminApi.giveCatalog(t,"все",1);
                    if(n<=0)return new Result(false,"Недостаточно места; ничего не выдано.");
                    recordAudit(actor,"trip_all "+n+" -> "+t.getGameProfile().name());
                    return new Result(true,"Выдано по одному предмету каждого вида: "+n);
                }
                case "trip_item" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    boolean intoHand = !"inv".equalsIgnoreCase(a2);
                    String msg = NarcoticsAdminApi.giveDrug(t, a1, intoHand);
                    if (msg == null) return new Result(false, "Вещество не найдено: " + a1);
                    if(msg.startsWith("Недостаточно"))return new Result(false,msg);
                    recordAudit(actor, "trip_item " + a1 + " -> " + t.getGameProfile().name());
                    return new Result(true, msg);
                }

                // ===== TAB 1: COMPLEX & CLASSIC PRANKS =====
                case "prank" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    String msg = AdminPrankEngine.start(actor, t, a1);
                    if (msg == null) return new Result(false, "Неизвестный прикол: " + a1);
                    recordAudit(actor, "prank " + a1 + " -> " + t.getGameProfile().name());
                    return new Result(true, msg);
                }
                case "prank_stop" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    boolean stopped = AdminPrankEngine.stop(t);
                    recordAudit(actor, "prank_stop " + t.getGameProfile().name());
                    return new Result(true, stopped
                        ? "Приколы остановлены и атрибуты возвращены: " + t.getGameProfile().name()
                        : "Активных приколов не было: " + t.getGameProfile().name());
                }

                // ===== TAB 1: MODES & PHYSICS =====
                case "fly" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    boolean next = !t.getAbilities().mayfly;
                    t.getAbilities().mayfly = next;
                    if (!next) t.getAbilities().flying = false;
                    t.onUpdateAbilities();
                    recordAudit(actor, "fly " + t.getGameProfile().name() + "=" + next);
                    return new Result(true, "Полёт для " + t.getGameProfile().name() + ": " + (next ? "ВКЛ" : "ВЫКЛ"));
                }
                case "godmode" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    boolean next = !t.isPermanentlyInvulnerable();
                    t.setPermanentlyInvulnerable(next);
                    recordAudit(actor, "godmode " + t.getGameProfile().name() + "=" + next);
                    return new Result(true, "Бессмертие (" + t.getGameProfile().name() + "): " + (next ? "ВКЛ" : "ВЫКЛ"));
                }
                case "night_vision" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    boolean next;
                    if (t.hasEffect(MobEffects.NIGHT_VISION)) {
                        t.removeEffect(MobEffects.NIGHT_VISION);
                        next = false;
                    } else {
                        t.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 24000, 0, true, false, false));
                        next = true;
                    }
                    recordAudit(actor, "night_vision " + t.getGameProfile().name() + "=" + next);
                    return new Result(true, "Ночное зрение (" + t.getGameProfile().name() + "): " + (next ? "ВКЛ" : "ВЫКЛ"));
                }
                case "glowing" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    boolean next;
                    if (t.hasEffect(MobEffects.GLOWING)) {
                        t.removeEffect(MobEffects.GLOWING);
                        next = false;
                    } else {
                        t.addEffect(new MobEffectInstance(MobEffects.GLOWING, 6000, 0, true, false, false));
                        next = true;
                    }
                    recordAudit(actor, "glowing " + t.getGameProfile().name() + "=" + next);
                    return new Result(true, "Подсветка (" + t.getGameProfile().name() + "): " + (next ? "ВКЛ" : "ВЫКЛ"));
                }
                case "scale" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    double val = parseClamped(a1, 1.0, 0.35, 2.5);
                    AdminPrankEngine.setAttr(t, Attributes.SCALE, val);
                    recordAudit(actor, "scale " + t.getGameProfile().name() + "=" + val);
                    return new Result(true, "Рост " + t.getGameProfile().name() + ": " + val + "×");
                }
                case "speed" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    double val = parseClamped(a1, 0.10, 0.04, 0.35);
                    AdminPrankEngine.setAttr(t, Attributes.MOVEMENT_SPEED, val);
                    recordAudit(actor, "speed " + t.getGameProfile().name() + "=" + val);
                    return new Result(true, "Скорость " + t.getGameProfile().name() + ": " + String.format(Locale.ROOT, "%.2f", val));
                }
                case "gravity" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    double val = parseClamped(a1, 0.08, 0.015, 0.25);
                    AdminPrankEngine.setAttr(t, Attributes.GRAVITY, val);
                    recordAudit(actor, "gravity " + t.getGameProfile().name() + "=" + val);
                    return new Result(true, "Гравитация " + t.getGameProfile().name() + ": " + String.format(Locale.ROOT, "%.3f", val));
                }
                case "reset_attrs" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    AdminPrankEngine.stop(t);
                    resetPlayerAttributes(t);
                    recordAudit(actor, "reset_attrs " + t.getGameProfile().name());
                    return new Result(true, "Физика и бессмертие сброшены: " + t.getGameProfile().name());
                }
                case "vanish" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    boolean next;
                    if (VANISHED.remove(t.getUUID())) {
                        t.removeEffect(MobEffects.INVISIBILITY);
                        t.setInvisible(false);
                        next = false;
                    } else {
                        VANISHED.add(t.getUUID());
                        t.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 60, 0, true, false, false));
                        t.setInvisible(true);
                        next = true;
                    }
                    recordAudit(actor, "vanish " + t.getGameProfile().name() + "=" + next);
                    return new Result(true, "Невидимость (" + t.getGameProfile().name() + "): " + (next ? "ВКЛ" : "ВЫКЛ"));
                }
                case "gamemode" -> {
                    ServerPlayer t = targetOrSelf(server, actor, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    GameType mode = switch (a1.toLowerCase(Locale.ROOT)) {
                        case "c", "creative", "1" -> GameType.CREATIVE;
                        case "a", "adventure", "2" -> GameType.ADVENTURE;
                        case "sp", "spectator", "3" -> GameType.SPECTATOR;
                        default -> GameType.SURVIVAL;
                    };
                    t.setGameMode(mode);
                    VISITS.remove(t.getUUID());
                    recordAudit(actor, "gm " + t.getGameProfile().name() + "=" + mode.getName());
                    return new Result(true, "Режим " + t.getGameProfile().name() + ": " + mode.getName());
                }
                case "open_inv" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    openInventoryPanel(actor, t, false);
                    recordAudit(actor, "open_inv " + t.getGameProfile().name());
                    return new Result(true, "Открыт инвентарь: " + t.getGameProfile().name());
                }
                case "open_ec" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    openInventoryPanel(actor, t, true);
                    recordAudit(actor, "open_ec " + t.getGameProfile().name());
                    return new Result(true, "Открыт эндер-сундук: " + t.getGameProfile().name());
                }
                case "freeze" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    if (SupremeAdmins.isSupreme(t)) return new Result(false, "Высшего администратора нельзя заморозить.");
                    boolean next;
                    if (FROZEN.remove(t.getUUID()) != null) {
                        t.sendOverlayMessage(Component.literal("Заморозка снята."));
                        next = false;
                    } else {
                        FROZEN.put(t.getUUID(), new FreezeAnchor(t.level(), t.position()));
                        t.sendOverlayMessage(Component.literal("Вы заморожены администратором."));
                        next = true;
                    }
                    recordAudit(actor, "freeze " + t.getGameProfile().name() + "=" + next);
                    return new Result(true, (next ? "Заморожен: " : "Разморожен: ") + t.getGameProfile().name());
                }
                case "mute" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    if (SupremeAdmins.isSupreme(t)) return new Result(false, "Высшего администратора нельзя замьютить.");
                    boolean next;
                    if (MUTED.remove(t.getUUID())) {
                        t.sendSystemMessage(Component.literal("§aМут снят администратором."));
                        next = false;
                    } else {
                        MUTED.add(t.getUUID());
                        t.sendSystemMessage(Component.literal("§cВам выдан мут чата." + (a1.isEmpty() ? "" : " Причина: " + a1)));
                        next = true;
                    }
                    recordAudit(actor, "mute " + t.getGameProfile().name() + "=" + next);
                    return new Result(true, (next ? "Мут выдан: " : "Мут снят: ") + t.getGameProfile().name());
                }
                case "warn" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    String reason = a1.isEmpty() ? "Нарушение правил сервера" : a1;
                    t.sendSystemMessage(Component.literal("§e[Предупреждение] §f" + reason));
                    t.connection.send(new ClientboundSetTitleTextPacket(Component.literal("§eПРЕДУПРЕЖДЕНИЕ")));
                    t.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("§f" + reason)));
                    recordAudit(actor, "warn " + t.getGameProfile().name() + ": " + clip(reason, 36));
                    return new Result(true, "Предупреждение отправлено: " + t.getGameProfile().name());
                }
                case "kick" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    if (SupremeAdmins.isSupreme(t)) return new Result(false, "Высшего администратора нельзя кикнуть.");
                    String reason = a1.isEmpty() ? "Отключён администратором" : a1;
                    t.connection.disconnect(Component.literal("§cКик с CopiMine\n§7Причина: §f" + reason));
                    recordAudit(actor, "kick " + t.getGameProfile().name());
                    return new Result(true, "Игрок кикнут: " + t.getGameProfile().name());
                }
                case "ban", "tempban" -> {
                    if (targetName.isEmpty()) return new Result(false, "Укажите ник игрока.");
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null || !SupremeAdmins.hasVerifiedSession(t))
                        return new Result(false, "Личность игрока не подтверждена; используйте привязанную запись в модерации.");
                    if (SupremeAdmins.isSupreme(t)) return new Result(false, "Высшего администратора нельзя забанить.");
                    Date expires = null;
                    if ("tempban".equals(act)) {
                        int days = 1;
                        try { days = Math.clamp(Integer.parseInt(a2.isEmpty() ? "1" : a2), 1, 365); } catch (NumberFormatException ignored) {}
                        expires = Date.from(Instant.now().plusSeconds(days * 86400L));
                    }
                    String reason = a1.isEmpty() ? "Нарушение правил сервера" : a1;
                    NameAndId id = t.nameAndId();
                    server.getPlayerList().getBans().add(new UserBanListEntry(id, new Date(), actorLabel, expires, reason));
                    t.connection.disconnect(Component.literal("§cВы заблокированы на CopiMine\n§7Причина: §f" + reason));
                    recordAudit(actor, act + " " + targetName);
                    return new Result(true, ("tempban".equals(act) ? "Временный бан выдан: " : "Пермабан выдан: ") + targetName);
                }
                case "pardon", "ac_pardon" -> {
                    if (targetName.isEmpty()) return new Result(false, "Укажите ник для разбана.");
                    var bans = server.getPlayerList().getBans();
                    var matches = bans.getEntries().stream().filter(e -> e.getUser() != null && (e.getUser().id().toString().equalsIgnoreCase(targetName) || e.getUser().name().equalsIgnoreCase(targetName))).toList();
                    if (matches.size() != 1) return new Result(false, "Нет единственного совпадения. Выберите точную запись бана по UUID.");
                    var victim = matches.getFirst().getUser();
                    if (SupremeAdmins.isSupreme(victim) || (server.getPlayerList().isOp(victim) && !SupremeAdmins.isSupreme(actor)))
                        return new Result(false, "Цель защищена уровнем доступа.");
                    bans.remove(victim);
                    recordAudit(actor, "pardon " + victim.id());
                    return new Result(true, "Снят один бан: " + victim.name());
                }
                case "ac_reset" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    ServerCheatGuard.clearPlayer(t.getUUID());
                    recordAudit(actor, "ac_reset " + t.getGameProfile().name());
                    return new Result(true, "Счётчики античита сброшены: " + t.getGameProfile().name());
                }
                case "ac_recheck" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    boolean sent = me.copimine.fabric.anticheat.ServerAntiCheat.triggerLiveRecheck(server, t);
                    if (!sent) return new Result(false, "Перепроверка уже идёт или игрок ещё не прошёл аттестацию.");
                    recordAudit(actor, "ac_recheck " + t.getGameProfile().name());
                    return new Result(true, "Живая HMAC-перепроверка отправлена: " + t.getGameProfile().name());
                }
                case "ac_inspect" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    String info = me.copimine.fabric.anticheat.ServerAntiCheat.inspectPlayerSummary(server, t);
                    recordAudit(actor, "ac_inspect " + t.getGameProfile().name());
                    return new Result(true, info);
                }
                case "ac_exempt" -> {
                    ServerPlayer t = findOnline(server, targetName);
                    if (t == null) return new Result(false, "Игрок не в сети.");
                    int secs = 300;
                    if (!a1.isEmpty()) {
                        try { secs = Math.clamp(Integer.parseInt(a1), 10, 3600); } catch (NumberFormatException ignored) {}
                    }
                    ServerCheatGuard.grantManualExemption(t.getUUID(), server.getTickCount() + secs * 20);
                    recordAudit(actor, "ac_exempt " + t.getGameProfile().name() + " " + secs + "s");
                    return new Result(true, "Льгота полёта/движения для " + t.getGameProfile().name() + " на " + secs + " с.");
                }
                case "ac_recheck_all" -> {
                    int n = me.copimine.fabric.anticheat.ServerAntiCheat.recheckAllOnline(server);
                    recordAudit(actor, "ac_recheck_all count=" + n);
                    return new Result(true, n > 0 ? "Живая перепроверка отправлена игрокам: " + n : "Нет аттестованных игроков онлайн.");
                }
                case "ac_status", "ac_live", "ac_watchlist", "ac_reload", "ac_incidents", "ac_appeals_list" -> {
                    String sub = switch (act) {
                        case "ac_status" -> "status";
                        case "ac_live" -> "live";
                        case "ac_watchlist" -> "watchlist";
                        case "ac_reload" -> "reload";
                        case "ac_incidents" -> "list";
                        default -> "appeals";
                    };
                    String out = runCommand(server, actor, "cmac " + sub);
                    return new Result(true, out.isEmpty() ? "Выполнено: /cmac " + sub : clip(out, 210));
                }

                // ===== TAB 1 & TAB 6: R127 SMART GRIEF FORENSICS & TWO-PASS ROLLBACK =====
                case "grief_inspect" -> {
                    String who = targetName.isEmpty() ? a1 : targetName;
                    if (who.isEmpty()) return new Result(false, "Укажите ник игрока для проверки грифа.");
                    int mins = parseGriefMinutes(a1, 1440);
                    int rad = parseGriefRadius(a2, 0);
                    var mode = parseGriefMode(a2);
                    if (actor != null) {
                        GriefRollbackEngine.sendPlayerReportToAdmin(server, actor, who, mins, rad, mode);
                    }
                    String sum = GriefRollbackEngine.shortSummaryForToast(server, who, mins,
                        actor != null ? actor.level() : null, actor != null ? actor.blockPosition() : null, rad, mode);
                    recordAudit(actor, "grief_inspect " + who + " " + mins + "m r=" + rad);
                    return new Result(true, clip(sum, 210));
                }
                case "grief_tp_hotspot" -> {
                    if (actor == null) return new Result(false, "Телепорт доступен только в игре.");
                    String who = targetName.isEmpty() ? a1 : targetName;
                    if (who.isEmpty()) return new Result(false, "Укажите ник игрока.");
                    int mins = parseGriefMinutes(a1, 1440);
                    boolean ok = GriefRollbackEngine.teleportToHotspot(server, actor, who, mins);
                    if (!ok) return new Result(false, "Очаг грифа для «" + who + "» за выбранный период не найден.");
                    recordAudit(actor, "grief_tp_hotspot " + who);
                    return new Result(true, "Телепорт к очагу грифа игрока " + who + ".");
                }
                case "grief_preview" -> {
                    if (actor == null) return new Result(false, "Предпросмотр частицами доступен только в игре.");
                    String who = targetName.isEmpty() ? a1 : targetName;
                    if (who.isEmpty()) return new Result(false, "Укажите ник игрока.");
                    int mins = parseGriefMinutes(a1, 1440);
                    int rad = parseGriefRadius(a2, 0);
                    var mode = parseGriefMode(a2);
                    String msg = GriefRollbackEngine.startPreview(server, actor, who, mins, rad, mode);
                    recordAudit(actor, "grief_preview " + who + " " + mins + "m r=" + rad);
                    return new Result(true, clip(msg, 210));
                }
                case "grief_rollback", "grief_rollback_hazards" -> {
                    String who = targetName.isEmpty() ? a1 : targetName;
                    if (who.isEmpty()) return new Result(false, "Укажите ник игрока для отката.");
                    int mins = parseGriefMinutes(a1, 1440);
                    int rad = parseGriefRadius(a2, 0);
                    var mode = "grief_rollback_hazards".equals(act) ? GriefRollbackEngine.Mode.HAZARDS : parseGriefMode(a2);
                    var res = GriefRollbackEngine.executeRollback(server, actor, actorLabel, who, mins, rad, mode);
                    recordAudit(actor, act + " " + who + " " + mins + "m r=" + rad + " ok=" + res.ok());
                    return new Result(res.ok(), clip(res.summary(), 210));
                }
                case "grief_undo" -> {
                    if (actor == null) return new Result(false, "Отмена отката доступна только в игре.");
                    var res = GriefRollbackEngine.undoLast(server, actor);
                    recordAudit(actor, "grief_undo ok=" + res.ok());
                    return new Result(res.ok(), clip(res.summary(), 210));
                }
                case "grief_zone_ui" -> {
                    if (actor == null) return new Result(false, "3D-чертёж доступен только в игре.");
                    GriefRollbackEngine.pushZoneBlueprint(server, actor, true);
                    recordAudit(actor, "grief_zone_ui");
                    return new Result(true, "Открыта шкала времени и 3D-чертёж антигрифа.");
                }
                case "grief_wand" -> {
                    if (actor == null) return new Result(false, "Жезл инспектора выдаётся только в игре.");
                    GriefRollbackEngine.giveInspectorWand(actor);
                    recordAudit(actor, "grief_wand");
                    return new Result(true, "Выдан жезл антигрифа (ЛКМ=точка 1, ПКМ=точка 2, Shift+ПКМ=история/шкала).");
                }

                // ===== TAB 2: WORLD & SERVER =====
                case "time_set" -> {
                    String preset = switch (a1.toLowerCase(Locale.ROOT)) {
                        case "noon" -> "noon";
                        case "sunset" -> "12500";
                        case "night" -> "night";
                        default -> "day";
                    };
                    runCommand(server, actor, "time set " + preset);
                    return new Result(true, "Время установлено: " + preset);
                }
                case "weather_set" -> {
                    String preset = switch (a1.toLowerCase(Locale.ROOT)) {
                        case "rain" -> "rain";
                        case "thunder" -> "thunder";
                        default -> "clear";
                    };
                    runCommand(server, actor, "weather " + preset);
                    return new Result(true, "Погода изменена: " + preset);
                }
                case "difficulty" -> {
                    Difficulty d = switch (a1.toLowerCase(Locale.ROOT)) {
                        case "peaceful" -> Difficulty.PEACEFUL;
                        case "easy" -> Difficulty.EASY;
                        case "hard" -> Difficulty.HARD;
                        default -> Difficulty.NORMAL;
                    };
                    server.setDifficulty(d, true);
                    recordAudit(actor, "difficulty=" + d.getSerializedName());
                    return new Result(true, "Сложность: " + d.getSerializedName());
                }
                case "gamerule_toggle" -> {
                    var gr = overworld.getGameRules();
                    boolean next;
                    String label;
                    switch (a1.toLowerCase(Locale.ROOT)) {
                        case "keep_inv" -> { next = !gr.get(GameRules.KEEP_INVENTORY); gr.set(GameRules.KEEP_INVENTORY, next, server); label = "KeepInventory"; }
                        case "mob_grief" -> { next = !gr.get(GameRules.MOB_GRIEFING); gr.set(GameRules.MOB_GRIEFING, next, server); label = "MobGriefing"; }
                        case "mob_spawn" -> { next = !gr.get(GameRules.SPAWN_MOBS); gr.set(GameRules.SPAWN_MOBS, next, server); label = "MobSpawning"; }
                        case "pvp" -> { next = !gr.get(GameRules.PVP); gr.set(GameRules.PVP, next, server); label = "PvP"; }
                        case "daylight" -> { next = !gr.get(GameRules.ADVANCE_TIME); gr.set(GameRules.ADVANCE_TIME, next, server); label = "Цикл дня"; }
                        case "weather" -> { next = !gr.get(GameRules.ADVANCE_WEATHER); gr.set(GameRules.ADVANCE_WEATHER, next, server); label = "Смена погоды"; }
                        default -> { return new Result(false, "Неизвестное правило: " + a1); }
                    }
                    recordAudit(actor, "gamerule " + label + "=" + next);
                    return new Result(true, label + ": " + (next ? "ВКЛ" : "ВЫКЛ"));
                }
                case "nether_toggle" -> {
                    String cmd = WorldModule.netherOpen() ? "cmworld nether close confirm" : "cmworld nether open";
                    String out = runCommand(server, actor, cmd);
                    return new Result(true, out.isEmpty() ? "Статус Незера переключён." : out);
                }
                case "end_toggle" -> {
                    String cmd = WorldModule.endOpen() ? "cmworld end close confirm" : "cmworld end open";
                    String out = runCommand(server, actor, cmd);
                    return new Result(true, out.isEmpty() ? "Статус Энда переключён." : out);
                }
                case "border_set" -> {
                    int radius;
                    try { radius = Integer.parseInt(a1); if (radius < 1000 || radius > 100000) throw new NumberFormatException(); }
                    catch (NumberFormatException ex) { return new Result(false, "Укажите радиус (число от 1000 до 100000)."); }
                    String out = runCommand(server, actor, "cmworld border set " + radius + " confirm");
                    recordAudit(actor, "border=" + radius);
                    return new Result(true, out.isEmpty() ? "Граница мира: радиус " + radius + " блоков." : out);
                }
                case "purge_drops" -> {
                    int count = 0;
                    for (ServerLevel lvl : server.getAllLevels()) {
                        List<Entity> kill = new ArrayList<>();
                        for (Entity e : lvl.getAllEntities()) {
                            if (e instanceof ItemEntity) kill.add(e);
                        }
                        for (Entity e : kill) { e.discard(); count++; }
                    }
                    recordAudit(actor, "purge_drops=" + count);
                    return new Result(true, "Удалено лежащих предметов: " + count);
                }
                case "purge_hostiles" -> {
                    int count = 0;
                    RiftService rift = RiftService.get();
                    Entity boss = rift != null ? rift.bossMob() : null;
                    for (ServerLevel lvl : server.getAllLevels()) {
                        List<Entity> kill = new ArrayList<>();
                        for (Entity e : lvl.getAllEntities()) {
                            if (!(e instanceof Monster)) continue;
                            if (e == boss) continue;
                            if (e.hasCustomName()) continue;
                            if (e instanceof TamableAnimal || e instanceof Villager || e instanceof CopperGolem) continue;
                            if (e.getClass().getName().contains("me.copimine.")) continue;
                            kill.add(e);
                        }
                        for (Entity e : kill) { e.discard(); count++; }
                    }
                    recordAudit(actor, "purge_hostiles=" + count);
                    return new Result(true, "Безопасно очищено обычных враждебных мобов: " + count);
                }

                // ===== TAB 3: EVENT & BOSS =====
                case "ev_cmd" -> {
                    if (!(Set.of("core status", "core delete", "clearmobs", "status", "start", "resume", "stop", "despawn", "cinematic 3", "cinematic 4", "damage 150", "damage 1000", "music boss_awakening", "music boss_rift", "music boss_overload", "music boss_last_seal", "music victory", "music stop").contains(a1) || a1.matches("wave [1-7]|phase [1-4]|core set ([1-9]|[1-5][0-9]|6[0-4])")))
                        return new Result(false, "Выберите зарегистрированное действие ивента.");
                    if (a1.equals("status")) {
                        String cause = me.copimine.fabric.event.PracticeRestoreSafety.obstruction();
                        if (!cause.isEmpty()) return new Result(false, cause + " · Освободи место перед остановкой.");
                    }
                    String out = runCommand(server, actor, "cmend " + a1);
                    return new Result(true, out.isEmpty() ? "Выполнено: /cmend " + a1 : out);
                }
                case "ev_tp_arena" -> {
                    RiftService rift = RiftService.get();
                    if (rift != null && rift.arena() != null) {
                        var ar = rift.arena();
                        actor.teleportTo(overworld, ar.x() + 0.5, ar.y() + 2.0, ar.z() + 0.5, Set.of(), 0f, 0f, false);
                        return new Result(true, "Телепорт на арену Разлома.");
                    }
                    return new Result(false, "Арена Разлома не задана.");
                }

                // ===== TAB 4: BREWING =====
                case "brew_cmd" -> {
                    if (!(Set.of("status", "cool", "wash").contains(a1) || a1.matches("blueprint [0-3]")))
                        return new Result(false, "Выберите зарегистрированное действие варки.");
                    String out = runCommand(server, actor, "cmbrew " + a1);
                    return new Result(true, out.isEmpty() ? "Выполнено: /cmbrew " + a1 : out);
                }
                case "brew_tp_nearest" -> {
                    BrewLabModule lab = BrewLabModule.instance();
                    if (lab == null) return new Result(false, "Модуль варки не активен.");
                    BlockPos near = lab.nearestStillAnchor(actor.level(), actor.blockPosition());
                    if (near == null) return new Result(false, "В текущем мире нет активных заводов варки.");
                    actor.teleportTo(actor.level(), near.getX() + 0.5, near.getY() + 1.5, near.getZ() + 0.5, Set.of(), actor.getYRot(), actor.getXRot(), false);
                    return new Result(true, "Телепорт к заводу: " + near.getX() + ", " + near.getY() + ", " + near.getZ());
                }
                case "brew_kit" -> {
                    grantBrewKit(actor);
                    recordAudit(actor, "brew_kit");
                    return new Result(true, "Выдан полный комплект деталей для завода варки.");
                }

                // ===== TAB 5: MODERATION & CHAT =====
                case "chat_mute_toggle" -> {
                    globalChatMuted = !globalChatMuted;
                    Component notice = Component.literal(globalChatMuted
                        ? "§e[Чат] §7Общий чат временно приостановлен администрацией."
                        : "§a[Чат] §7Общий чат снова открыт.");
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) p.sendSystemMessage(notice);
                    recordAudit(actor, "global_chat_mute=" + globalChatMuted);
                    return new Result(true, "Общий чат: " + (globalChatMuted ? "ПРИОСТАНОВЛЕН" : "ОТКРЫТ"));
                }
                case "chat_clear" -> {
                    Component blank = Component.literal(" ");
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                        for (int i = 0; i < 40; i++) p.sendSystemMessage(blank);
                        p.sendSystemMessage(Component.literal("§7Чат очищен администратором."));
                    }
                    recordAudit(actor, "chat_clear");
                    return new Result(true, "Чат очищен у всех игроков.");
                }

                case "ac_approve", "ac_reject" -> {
                    String code = targetName.toUpperCase(Locale.ROOT);
                    if (!code.matches("CM-AC-[A-Z0-9]{6}")) return new Result(false, "Некорректный код обращения.");
                    Path dir = AppealDossier.appealsDir(server);
                    Path file = dir.resolve(code + ".json");
                    if (!Files.isRegularFile(file)) return new Result(false, "Досье " + code + " не найдено на сервере.");
                    JsonObject o = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                    String curStatus = o.has("status") ? o.get("status").getAsString() : "pending";
                    if (!"pending".equalsIgnoreCase(curStatus)) return new Result(false, "По обращению " + code + " уже вынесено решение (" + curStatus + ").");
                    boolean approve = "ac_approve".equals(act);
                    String note = a1.isEmpty() ? (approve ? "Одобрено администратором в игре" : "Отклонено администратором в игре") : clip(a1, 180);
                    String pUuid = o.has("playerUuid") ? o.get("playerUuid").getAsString() : "";
                    String pName = o.has("playerName") ? o.get("playerName").getAsString() : "";
                    if (approve) {
                        var bans = server.getPlayerList().getBans();
                        for (var entry : List.copyOf(bans.getEntries())) {
                            NameAndId u = entry.getUser();
                            if (u != null && !pUuid.isEmpty() && u.id().toString().equalsIgnoreCase(pUuid)) {
                                bans.remove(u);
                            }
                        }
                        try {
                            if (!pUuid.isEmpty()) me.copimine.fabric.anticheat.ServerAntiCheat.clearPlayerOnPardon(UUID.fromString(pUuid));
                        } catch (IllegalArgumentException ignored) {}
                    }
                    o.addProperty("status", approve ? "approved" : "rejected");
                    o.addProperty("adminActor", actor.getGameProfile().name());
                    o.addProperty("adminNote", note);
                    o.addProperty("decidedAt", Instant.now().toString());
                    Files.writeString(file, o.toString(), StandardCharsets.UTF_8);
                    recordAudit(actor, act + " " + code + " " + pName);
                    return new Result(true, approve ? "Обращение " + code + " одобрено, бан снят (" + pName + ")." : "Обращение " + code + " отклонено (" + pName + ").");
                }

                // ===== TAB 6: PLUGINS & UNIVERSAL SERVER COMMAND =====
                case "server_cmd" -> {
                    String cmd = a1.trim();
                    while (cmd.startsWith("/")) cmd = cmd.substring(1).trim();
                    if (cmd.isEmpty()) return new Result(false, "Введите команду.");
                    if (!Set.of("list", "whitelist reload", "spark tps", "spark health", "spark profiler start", "spark profiler stop", "cmelection status", "cmelection admin applications", "cmelection admin op", "bluemap", "cmmap list", "cmeco status", "cmshop", "cmadmin blocks", "cmadmin players", "cmbrew status", "cmend status", "cmroute", "cmgrief wand", "cmgrief undo", "grim alerts", "cmnarcotics reload", "lp editor", "lp sync").contains(cmd))
                        return new Result(false, "Через панель доступны только зарегистрированные действия модулей.");
                    String out = runCommand(server, actor, cmd);
                    return new Result(true, out.isEmpty() ? "Выполнено: /" + cmd : clip(out, 200));
                }

                default -> {
                    return new Result(false, "Неизвестное действие: " + act);
                }
            }
        } catch (Throwable t) {
            return new Result(false, "Ошибка: " + t.getMessage());
        }
    }

    private static ServerPlayer targetOrSelf(MinecraftServer server, ServerPlayer actor, String targetName) {
        if (targetName == null || targetName.isBlank()) return actor;
        return findOnline(server, targetName);
    }

    private static void resetPlayerAttributes(ServerPlayer t) {
        AdminPrankEngine.setAttr(t, Attributes.SCALE, 1.0);
        AdminPrankEngine.setAttr(t, Attributes.MOVEMENT_SPEED, 0.10);
        AdminPrankEngine.setAttr(t, Attributes.GRAVITY, 0.08);
        AdminPrankEngine.setAttr(t, Attributes.JUMP_STRENGTH, 0.42);
        t.setPermanentlyInvulnerable(false);
    }

    private static double parseClamped(String raw, double fallback, double min, double max) {
        try {
            double v = Double.parseDouble(raw.replace(',', '.'));
            return Double.isFinite(v) ? Math.clamp(v, min, max) : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int parseGriefMinutes(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try { return Math.clamp(Integer.parseInt(raw.trim()), 0, 43200); }
        catch (NumberFormatException ignored) { return fallback; }
    }

    private static int parseGriefRadius(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String head = raw.contains("|") ? raw.substring(0, raw.indexOf('|')).trim() : raw.trim();
        try { return Math.clamp(Integer.parseInt(head), 0, 512); }
        catch (NumberFormatException ignored) { return fallback; }
    }

    private static GriefRollbackEngine.Mode parseGriefMode(String raw) {
        if (raw == null || !raw.contains("|")) return GriefRollbackEngine.Mode.ALL;
        return GriefRollbackEngine.Mode.parse(raw.substring(raw.indexOf('|') + 1));
    }

    private static Artifacts.ArtifactItem resolveArtifact(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String key = raw.trim().toLowerCase(Locale.ROOT);
        var exact = Artifacts.ITEMS.get(key);
        if (exact != null) return exact;
        for (var e : Artifacts.ITEMS.entrySet()) {
            if (e.getKey().equalsIgnoreCase(key) || e.getValue().label().equalsIgnoreCase(key)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static ItemStack resolveAnyItem(String raw) {
        if (raw == null || raw.isBlank()) return ItemStack.EMPTY;
        String key = raw.trim().toLowerCase(Locale.ROOT);
        var art = resolveArtifact(key);
        if (art != null) return new ItemStack(art, 1);
        var drug = NarcoticsAdminApi.resolveDrug(key);
        if (drug != null) return new ItemStack(drug, 1);
        Identifier id = key.contains(":") ? Identifier.tryParse(key) : Identifier.withDefaultNamespace(key);
        if (id != null) {
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item != null && item != Items.AIR) return new ItemStack(item, 1);
        }
        return ItemStack.EMPTY;
    }

    private static void grantBrewKit(ServerPlayer p) {
        give(p, new ItemStack(Items.CAULDRON, 4));
        give(p, new ItemStack(Items.MAGMA_BLOCK, 4));
        giveId(p, "waxed_cut_copper", 64);
        giveId(p, "waxed_chiseled_copper", 8);
        giveId(p, "lightning_rod", 32);
        give(p, new ItemStack(Items.LEVER, 16));
        give(p, new ItemStack(Items.ITEM_FRAME, 8));
        give(p, new ItemStack(Items.CLOCK, 8));
        give(p, new ItemStack(Items.DEEPSLATE_BRICK_WALL, 16));
        giveId(p, "waxed_copper_grate", 4);
        give(p, new ItemStack(Items.BARREL, 4));
        give(p, new ItemStack(Items.IRON_INGOT, 8));
        give(p, new ItemStack(Items.WATER_BUCKET, 1));
    }

    private static void openInventoryPanel(ServerPlayer admin, ServerPlayer target, boolean ender) {
        Container backing = ender ? target.getEnderChestInventory() : target.getInventory();
        Container proxy = new SimpleContainer(ender ? 27 : 54) {
            private boolean allowed() {
                var mc = admin.level().getServer();
                if (!isAdmin(mc, admin) || !SupremeAdmins.hasVerifiedSession(target) || target.isRemoved()) return false;
                return target == admin || (!SupremeAdmins.isSupremeUuid(target.getUUID()) &&
                    (!mc.getPlayerList().isOp(target.nameAndId()) || SupremeAdmins.isSupreme(admin)));
            }
            private int index(int s) { if (ender) return s >= 0 && s < 27 ? s : -1; if (s >= 0 && s < 36) return s; return s >= 45 && s <= 49 ? 36 + s - 45 : -1; }
            @Override public ItemStack getItem(int s) { int i = index(s); return i >= 0 && allowed() ? backing.getItem(i) : ItemStack.EMPTY; }
            @Override public ItemStack removeItem(int s, int n) { int i = index(s); return i >= 0 && allowed() ? backing.removeItem(i, n) : ItemStack.EMPTY; }
            @Override public ItemStack removeItemNoUpdate(int s) { int i = index(s); return i >= 0 && allowed() ? backing.removeItemNoUpdate(i) : ItemStack.EMPTY; }
            @Override public void setItem(int s, ItemStack stack) { int i = index(s); if (i >= 0 && allowed()) { backing.setItem(i, stack); backing.setChanged(); } }
            @Override public void setChanged() { if (allowed()) backing.setChanged(); }
            @Override public boolean stillValid(Player p) { return p == admin && allowed(); }
            @Override public boolean canPlaceItem(int s, ItemStack value) { return index(s) >= 0 && allowed(); }
        };
        admin.openMenu(new SimpleMenuProvider((id, inv, p) -> new ChestMenu(ender ? net.minecraft.world.inventory.MenuType.GENERIC_9x3 : net.minecraft.world.inventory.MenuType.GENERIC_9x6, id, inv, proxy, ender ? 3 : 6) {
            @Override protected net.minecraft.world.inventory.Slot addSlot(net.minecraft.world.inventory.Slot original) {
                if (original.container != proxy) return super.addSlot(original);
                return super.addSlot(new net.minecraft.world.inventory.Slot(proxy, original.getContainerSlot(), original.x, original.y, original.getSection()) {
                    @Override public boolean mayPlace(ItemStack item) { return proxy.canPlaceItem(getContainerSlot(), item) && proxy.stillValid(admin); }
                    @Override public boolean mayPickup(Player viewer) { return proxy.stillValid(viewer) && super.mayPickup(viewer); }
                });
            }
        },
            Component.literal((ender ? "Эндер-сундук: " : "Инвентарь: ") + target.getGameProfile().name())));
    }

    private static String runCommand(MinecraftServer server, ServerPlayer actor, String cmd) {
        List<String> out = new ArrayList<>();
        CommandSource collector = new CommandSource() {
            @Override
            public void sendSystemMessage(Component msg) {
                if (msg != null && out.size() < 6) {
                    String s = msg.getString();
                    if (s != null && !s.isBlank()) out.add(s);
                }
            }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return true; }
        };
        CommandSourceStack stack = (actor != null ? actor.createCommandSourceStack() : server.createCommandSourceStack()).withSource(collector);
        recordAudit(actor, "/" + clip(cmd, 60));
        final boolean[] succeeded = {false};
        server.getCommands().performPrefixedCommand(stack.withCallback((success, result) -> {
            if (success && (!cmd.startsWith("cmend ") || result > 0)) succeeded[0] = true;
        }), cmd);
        if (!succeeded[0]) throw new IllegalStateException(out.isEmpty() ? "Действие не выполнено." : clip(String.join(" | ", out), 160));
        return String.join(" | ", out);
    }

    public static AdminHubWire.SyncFrame buildSnapshot(MinecraftServer server, int openTab) {
        double mspt = server.getAverageTickTimeNanos() / 1_000_000.0;
        if (!Double.isFinite(mspt) || mspt < 0.0) mspt = 0.0;
        float tps = (float) Math.clamp(mspt <= 50.0 ? 20.0 : 1000.0 / mspt, 0.0, 20.0);
        Runtime rt = Runtime.getRuntime();
        int heapUsed = (int) ((rt.totalMemory() - rt.freeMemory()) / (1024 * 1024));
        int heapMax = (int) (rt.maxMemory() / (1024 * 1024));

        var list = server.getPlayerList().getPlayers();
        int admins = 0;
        List<AdminHubWire.PlayerRow> rows = new ArrayList<>(list.size());
        for (ServerPlayer p : list) {
            boolean sup = SupremeAdmins.isSupreme(p);
            boolean op = isAdmin(server, p);
            if (op) admins++;
            boolean authOk = false;
            try { authOk = SupremeAdmins.hasVerifiedSession(p); } catch (Throwable ignored) {}
            int vl = 0;
            try { vl = ServerCheatGuard.playerTotalVl(p.getUUID()); } catch (Throwable ignored) {}
            rows.add(new AdminHubWire.PlayerRow(
                p.getGameProfile().name(),
                p.getUUID().toString(),
                p.getHealth(),
                p.getMaxHealth(),
                p.getFoodData().getFoodLevel(),
                p.connection == null ? 0 : p.connection.latency(),
                p.gameMode.getGameModeForPlayer().getName(),
                p.level().dimension().identifier().getPath(),
                p.getBlockX(), p.getBlockY(), p.getBlockZ(),
                FROZEN.containsKey(p.getUUID()),
                MUTED.contains(p.getUUID()),
                VANISHED.contains(p.getUUID()),
                op, sup, vl, authOk
            ));
        }

        ServerLevel ow = server.overworld();
        var gr = ow.getGameRules();
        String diff = server.getWorldData().getDifficulty().getSerializedName();

        String evPhase = "IDLE";
        int evWave = 0;
        float bossHp = 0f, bossMaxHp = 0f;
        try {
            RiftService rift = RiftService.get();
            if (rift != null) {
                evPhase = rift.phase() != null ? rift.phase().name() : "IDLE";
                evWave = rift.wave();
                var boss = rift.bossMob();
                if (boss != null && boss.isAlive()) {
                    bossHp = boss.getHealth();
                    bossMaxHp = boss.getMaxHealth();
                }
            }
        } catch (Throwable ignored) {}

        int stills = 0;
        try {
            BrewLabModule lab = BrewLabModule.instance();
            if (lab != null) stills = lab.activeStillCount();
        } catch (Throwable ignored) {}

        int bans = server.getPlayerList().getBans().getEntries().size();

        int modMask = 0;
        var fl = FabricLoader.getInstance();
        if (fl.isModLoaded("grimac")) modMask |= AdminHubWire.SyncFrame.MOD_GRIM;
        if (fl.isModLoaded("luckperms")) modMask |= AdminHubWire.SyncFrame.MOD_LUCKPERMS;
        if (fl.isModLoaded("bluemap")) modMask |= AdminHubWire.SyncFrame.MOD_BLUEMAP;
        if (fl.isModLoaded("spark")) modMask |= AdminHubWire.SyncFrame.MOD_SPARK;
        if (fl.isModLoaded("voicechat")) modMask |= AdminHubWire.SyncFrame.MOD_VOICECHAT;
        if (fl.isModLoaded("servercore")) modMask |= AdminHubWire.SyncFrame.MOD_SERVERCORE;
        if (fl.isModLoaded("antixray")) modMask |= AdminHubWire.SyncFrame.MOD_ANTIXRAY;
        if (fl.isModLoaded("copimine-photo-maps") || fl.isModLoaded("copimine_photo_maps")) modMask |= AdminHubWire.SyncFrame.MOD_PHOTOMAPS;

        String president = "";
        try {
            var reply = ElectionModule.publicBridge();
            if (reply != null && reply.data() instanceof Map<?, ?> map) {
                Object pres = map.get("presidentName");
                if (pres == null) pres = map.get("president_name");
                if (pres instanceof String s && !s.isBlank()) president = s.trim();
            }
        } catch (Throwable ignored) {}

        List<AdminHubWire.AppealRow> appeals = loadRecentAppeals(server);
        List<String> feed;
        synchronized (AUDIT_FEED) { feed = List.copyOf(AUDIT_FEED); }

        return new AdminHubWire.SyncFrame(
            openTab,
            tps,
            (float) mspt,
            heapUsed,
            heapMax,
            list.size(),
            server.getMaxPlayers(),
            admins,
            Math.max(0L, (System.currentTimeMillis() - STARTED_MS) / 1000L),
            diff,
            ow.getGameTime() % 24000L,
            ow.isRaining(),
            ow.isThundering(),
            WorldModule.netherOpen(),
            WorldModule.endOpen(),
            WorldModule.radius(),
            server.getPlayerList().isUsingWhitelist(),
            gr.get(GameRules.PVP),
            gr.get(GameRules.KEEP_INVENTORY),
            gr.get(GameRules.MOB_GRIEFING),
            gr.get(GameRules.SPAWN_MOBS),
            gr.get(GameRules.ADVANCE_TIME),
            gr.get(GameRules.ADVANCE_WEATHER),
            globalChatMuted,
            evPhase,
            evWave,
            bossHp,
            bossMaxHp,
            stills,
            bans,
            modMask,
            president,
            rows,
            appeals,
            feed,
            server.getPlayerList().getWhiteList().getEntries().stream().filter(e -> e.getUser() != null)
                .map(e -> e.getUser().name() + "|" + e.getUser().id()).sorted(String.CASE_INSENSITIVE_ORDER).limit(128).toList(),
            server.getPlayerList().getBans().getEntries().stream().filter(e -> e.getUser() != null)
                .map(e -> clip(e.getUser().name() + "|" + e.getUser().id() + "|" + e.getReason().replace('§', ' ').replace('\n', ' '), 156))
                .sorted(String.CASE_INSENSITIVE_ORDER).limit(128).toList()
        );
    }

    private static List<AdminHubWire.AppealRow> loadRecentAppeals(MinecraftServer server) {
        List<AdminHubWire.AppealRow> out = new ArrayList<>();
        try {
            Path dir = AppealDossier.appealsDir(server);
            if (!Files.isDirectory(dir)) return out;
            try (var stream = Files.list(dir)) {
                List<Path> files = stream
                    .filter(p -> p.getFileName().toString().endsWith(".json"))
                    .sorted((a, b) -> {
                        try { return Files.getLastModifiedTime(b).compareTo(Files.getLastModifiedTime(a)); }
                        catch (Throwable t) { return 0; }
                    })
                    .limit(16)
                    .toList();
                for (Path f : files) {
                    try {
                        JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
                        String st = o.has("status") ? o.get("status").getAsString() : "pending";
                        if (!"pending".equalsIgnoreCase(st)) continue;
                        String code = o.has("appealCode") ? o.get("appealCode").getAsString() : f.getFileName().toString();
                        String player = o.has("playerName") ? o.get("playerName").getAsString() : "?";
                        String rule = o.has("ruleCode") ? o.get("ruleCode").getAsString() : "";
                        String created = o.has("createdAt") ? o.get("createdAt").getAsString() : "";
                        if (created.length() > 16) created = created.substring(0, 16).replace('T', ' ');
                        out.add(new AdminHubWire.AppealRow(code, player, rule, created));
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static void sendSnapshot(MinecraftServer server, ServerPlayer player, int openTab) {
        try {
            if (ServerPlayNetworking.canSend(player, AdminHubWire.SyncFrame.ID)) {
                ServerPlayNetworking.send(player, buildSnapshot(server, openTab));
            }
        } catch (Throwable ignored) {}
    }

    private static void sendFeedback(ServerPlayer player, boolean ok, String msg) {
        try {
            if (ServerPlayNetworking.canSend(player, AdminHubWire.FeedbackFrame.ID)) {
                ServerPlayNetworking.send(player, new AdminHubWire.FeedbackFrame(ok, msg));
            }
        } catch (Throwable ignored) {}
    }

    private static ServerPlayer findOnline(MinecraftServer server, String name) {
        if (name == null || name.isBlank()) return null;
        ServerPlayer exact = server.getPlayerList().getPlayerByName(name);
        if (exact != null) return exact;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getGameProfile().name().equalsIgnoreCase(name)) return p;
        }
        return null;
    }

    private static void give(ServerPlayer p, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!p.getInventory().add(stack)) {
            p.level().addFreshEntity(new ItemEntity(p.level(), p.getX(), p.getY() + 0.5, p.getZ(), stack));
        }
    }

    private static void giveId(ServerPlayer p, String path, int count) {
        var item = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(path));
        if (item != null && item != Items.AIR) give(p, new ItemStack(item, count));
    }

    private static void recordAudit(ServerPlayer actor, String action) {
        recordAudit((actor == null ? "SERVER" : actor.getGameProfile().name()) + ": " + action);
    }

    private static void recordAudit(String entry) {
        String stamped = TIME_FMT.format(Instant.now()) + " " + clip(entry, 120);
        synchronized (AUDIT_FEED) {
            AUDIT_FEED.addFirst(stamped);
            while (AUDIT_FEED.size() > 16) AUDIT_FEED.removeLast();
        }
    }

    private static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
