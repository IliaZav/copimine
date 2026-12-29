package me.copimine.fabric.anticheat;

import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.LevelResource;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Server-side CopiMine anti-cheat:
 *  - Challenge/HMAC attestation on join (blocks stripped clients, renamed cheat JARs, X-Ray packs, JVM agents).
 *  - Auto-bans severe cheats into UserBanList with clear Russian messages and persistent JSONL audit log.
 *  - Kicks unfair utility mods (X-Ray, Freecam, Baritone, SeedCracker, Litematica-Printer) without permanent ban.
 *  - Runs ServerCheatGuard behavioral checks (Reach, KillAura/MultiAura/BackHit, Fly, Speed, NoFall).
 *  - Provides /cmac admin commands.
 *
 * Wired into RiftServer.onInitializeServer() via Bind105.
 */
public final class ServerAntiCheat {
    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static final SecureRandom RNG = new SecureRandom();
    private static final PermissionCheck ADMIN_CHECK = new PermissionCheck.Require(Permissions.COMMANDS_ADMIN);
    private static final int MAX_RECENT_INCIDENTS = 40;

    private static volatile AntiCheatConfig config = AntiCheatConfig.load();
    private static volatile MinecraftServer activeServer;
    private static volatile Path incidentLogPath;

    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();
    private static final ServerCheatGuard GUARD = new ServerCheatGuard();
    private static final Deque<String> RECENT_INCIDENTS = new ArrayDeque<>();
    private static final AtomicInteger TOTAL_KICKS = new AtomicInteger();
    private static final AtomicInteger TOTAL_BANS = new AtomicInteger();

    public interface PenaltySink {
        void onViolation(ServerPlayer player, String code, String detail);
        void onAutoBan(ServerPlayer player, String code, String reason);
    }

    static final class Session {
        final long nonce;
        final int joinTick;
        boolean challengeSent;
        boolean attested;
        String launcherVersion = "";
        String coreShaPrefix = "";
        int modCount;
        int violations;

        Session(long nonce, int joinTick) {
            this.nonce = nonce;
            this.joinTick = joinTick;
        }
    }

    private ServerAntiCheat() {}

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;
        config = AntiCheatConfig.load();

        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            activeServer = server;
            LaunchAccess.load();
            incidentLogPath = server.getWorldPath(LevelResource.ROOT)
                .resolve("copimine-anticheat").resolve("incidents.jsonl");
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SESSIONS.clear();
            GUARD.clearAll();
            activeServer = null;
        });

        ServerPlayNetworking.registerGlobalReceiver(AntiCheatWire.Attest.ID, (payload, ctx) ->
            handleAttest(ctx.server(), ctx.player(), payload));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
            onJoin(server, handler.getPlayer()));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer p = handler.getPlayer();
            if (p != null) {
                SESSIONS.remove(p.getUUID());
                GUARD.reset(p.getUUID());
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(ServerAntiCheat::onTick);

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, env) ->
            registerCommands(dispatcher));
    }

    /** Called from AuthPacketMixin @Inject(method="handleAttack", at=@At("HEAD"), cancellable=true). */
    public static void onAttackPacket(ServerPlayer player, ServerboundAttackPacket packet, CallbackInfo ci) {
        if (player == null || packet == null || !config.enabled || !config.behavioralGuardEnabled || isSyntheticPeer(player)) {
            return;
        }
        MinecraftServer srv = activeServer != null ? activeServer : player.level().getServer();
        if (srv == null || !srv.isSameThread()) {
            return;
        }
        if (!admitted(true,player)) { ci.cancel(); return; }
        Entity target = player.level().getEntityOrPart(packet.entityId());
        if (target != null && GUARD.onAttack(srv, player, target, config, sink(srv)) == InteractionResult.FAIL) {
            ci.cancel();
        }
    }

    public static boolean admitted(boolean authenticated, ServerPlayer player) {
        if (!authenticated || player == null) return false;
        if (isSyntheticPeer(player)) return true;
        var session = SESSIONS.get(player.getUUID());
        return session != null && session.attested;
    }

    public static boolean isSyntheticPeer(ServerPlayer p) {
        if (Boolean.getBoolean("copimine.ac.testMode")) return false;
        if (p == null || p.connection == null) return true;
        return !(p.connection.getRemoteAddress() instanceof InetSocketAddress);
    }

    public static boolean isOpExempt(MinecraftServer server, ServerPlayer p, AntiCheatConfig cfg) {
        if (!cfg.exemptOps || Boolean.getBoolean("copimine.ac.testMode")) return false;
        if (server == null || p == null) return false;
        try {
            return server.getPlayerList().isOp(p.nameAndId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Public test hook allowing headless integration trials to drive join challenge cleanly. */
    public static void onJoin(MinecraftServer server, ServerPlayer player) {
        if (player == null || isSyntheticPeer(player)) return;
        UUID id = player.getUUID();
        long nonce = RNG.nextLong();
        if (nonce == 0L) nonce = 1L;
        Session s = new Session(nonce, server.getTickCount());
        SESSIONS.put(id, s);
        GUARD.grantGrace(id, server.getTickCount() + 60);
        try {
            if (ServerPlayNetworking.canSend(player, AntiCheatWire.Challenge.ID)) {
                ServerPlayNetworking.send(player, new AntiCheatWire.Challenge(
                    nonce, AntiCheatWire.PROTOCOL_VERSION, config.requireAttestation));
                s.challengeSent = true;
            }
        } catch (Throwable ignored) {
            // Will be handled by attestation timeout if requireAttestation=true.
        }
    }

    private static void onTick(MinecraftServer server) {
        int tick = server.getTickCount();
        PenaltySink ps = sink(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (isSyntheticPeer(player) || player.hasDisconnected()) continue;
            Session s = SESSIONS.get(player.getUUID());
            if (s == null || !s.attested) {
                if (s == null || tick - s.joinTick >= config.attestTimeoutTicks)
                    kickPlayer(server,player,"ATTEST_TIMEOUT","Вход только через лаунчер CopiMine. Обновите игру и запустите её из лаунчера.");
                continue;
            }
            if (config.enabled) GUARD.onTick(server, player, config, ps);
        }
    }

    public static void handleAttest(MinecraftServer server, ServerPlayer player, AntiCheatWire.Attest payload) {
        if (player == null || payload == null || isSyntheticPeer(player)) return;
        UUID id = player.getUUID();
        Session s = SESSIONS.get(id);
        if (s == null) return;
        boolean recheck = (payload.flags() & AntiCheatWire.FLAG_RECHECK) != 0;
        if (s.attested && !recheck) return;

        // Unverified players on an offline-mode server cannot be allowed to ban someone else's name.
        if (server.getPlayerList().getPlayer(id) != player) return;
        if (s.attested != recheck || payload.nonce() != s.nonce || !LaunchAccess.accepts(
                player.getGameProfile().name(), id, payload, java.time.Instant.now().getEpochSecond(), s.attested)) {
            s.attested = false;
            kickPlayer(server, player, "LAUNCH_REQUIRED",
                "Вход только через официальный лаунчер CopiMine. Обновите сборку и перезапустите игру.");
            return;
        }
        if (!config.enabled) { s.attested=true; return; }
        s.launcherVersion = payload.launcherVersion() == null ? "" : payload.launcherVersion();
        s.coreShaPrefix = payload.coreShaPrefix() == null ? "" : payload.coreShaPrefix();
        s.modCount = payload.modSummary() == null ? 0 : payload.modSummary().size();

        Set<String> severeLabels = new LinkedHashSet<>();
        Set<String> blockedLabels = new LinkedHashSet<>();

        // 2. Evaluate client-reported findings
        if (payload.findings() != null) {
            for (String raw : payload.findings()) {
                BlacklistRules.Finding f = BlacklistRules.Finding.decode(raw);
                if (f == null) continue;
                String targetLow = f.target().toLowerCase(Locale.ROOT);
                String detailLow = f.detail().toLowerCase(Locale.ROOT);
                if (f.severity() == BlacklistRules.Severity.SEVERE_CHEAT) {
                    severeLabels.add(formatLabel(f));
                } else if (f.severity() == BlacklistRules.Severity.BLOCKED_MOD) {
                    if (!isExtraAllowed(targetLow, detailLow)) {
                        blockedLabels.add(formatLabel(f));
                    }
                }
            }
        }

        // 3. Server-side re-check of reported mod list against rules + extraBlockedMods
        if (payload.modSummary() != null) {
            for (String entry : payload.modSummary()) {
                if (entry == null || entry.isBlank()) continue;
                String modId = entry.split("@", 2)[0].trim().toLowerCase(Locale.ROOT);
                if (config.extraBlockedMods.contains(modId)) {
                    blockedLabels.add(modId + " (чёрный список сервера)");
                    continue;
                }
                if (config.extraAllowedMods.contains(modId)) continue;
                BlacklistRules.Finding f = BlacklistRules.matchText(modId, "MOD_ID", modId);
                if (f != null) {
                    if (f.severity() == BlacklistRules.Severity.SEVERE_CHEAT) {
                        severeLabels.add(formatLabel(f));
                    } else if (f.severity() == BlacklistRules.Severity.BLOCKED_MOD) {
                        blockedLabels.add(formatLabel(f));
                    }
                }
            }
        }

        // 4. Enforce
        if (!severeLabels.isEmpty()) {
            String summary = joinLimited(severeLabels, 4);
            banOrKickSevere(server, player, "CLIENT_SEVERE_CHEAT",
                "Обнаружены запрещённые читы: " + summary);
            return;
        }
        if (!blockedLabels.isEmpty() && config.kickUtilityMods) {
            String summary = joinLimited(blockedLabels, 4);
            if (isOpExempt(server, player, config)) {
                s.attested = true;
                alertOps(server, "[AC] У оператора " + player.getGameProfile().name() + " обнаружены запрещённые моды: " + summary);
                return;
            }
            kickPlayer(server, player, "CLIENT_BLOCKED_MOD",
                "Вход запрещён античитом CopiMine!\nОбнаружены запрещённые моды/ресурспаки: " + summary
                + "\nУдалите их из папки mods / resourcepacks и перезапустите игру.");
            return;
        }

        s.attested = true;
    }

    private static boolean isExtraAllowed(String targetLow, String detailLow) {
        for (String a : config.extraAllowedMods) {
            if (targetLow.contains(a) || detailLow.contains(a)) return true;
        }
        return false;
    }

    private static String formatLabel(BlacklistRules.Finding f) {
        if (f.detail() == null || f.detail().isBlank()) return f.target();
        if (f.target() == null || f.target().isBlank()) return f.detail();
        return f.target() + " (" + f.detail() + ")";
    }

    private static String joinLimited(Set<String> items, int max) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (String item : items) {
            if (i++ >= max) break;
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(item);
        }
        return sb.toString();
    }

    private static PenaltySink sink(MinecraftServer server) {
        return new PenaltySink() {
            @Override
            public void onViolation(ServerPlayer player, String code, String detail) {
                Session s = SESSIONS.get(player.getUUID());
                if (s != null) s.violations++;
                String msg = "[AC] " + player.getGameProfile().name() + " [" + code + "] " + detail;
                recordIncident("FLAG", player, code, detail);
                alertOps(server, msg);
            }

            @Override
            public void onAutoBan(ServerPlayer player, String code, String reason) {
                banOrKickSevere(server, player, code, reason);
            }
        };
    }

    private static void banOrKickSevere(MinecraftServer server, ServerPlayer player, String code, String reason) {
        if (isOpExempt(server, player, config)) {
            recordIncident("OP_EXEMPT", player, code, reason);
            alertOps(server, "[AC] Оператор " + player.getGameProfile().name() + " сработал на " + code + ": " + reason + " (exemptOps)");
            return;
        }
        if (!config.autoBanSevereCheats) {
            kickPlayer(server, player, code, "Вход запрещён античитом CopiMine!\nПричина: " + reason);
            return;
        }
        banPlayer(server, player, code, reason);
    }

    static void banPlayer(MinecraftServer server, ServerPlayer player, String code, String reason) {
        if (player == null || server == null) return;
        TOTAL_BANS.incrementAndGet();
        recordIncident("BAN", player, code, reason);
        Date expires = config.banDurationDays > 0
            ? new Date(System.currentTimeMillis() + config.banDurationDays * 86_400_000L)
            : null;
        try {
            UserBanListEntry entry = new UserBanListEntry(
                player.nameAndId(), new Date(), "CopiMine-AntiCheat", expires, reason);
            server.getPlayerList().getBans().add(entry);
        } catch (Throwable ex) {
            alertOps(server, "[AC] Ошибка записи бана для " + player.getGameProfile().name() + ": " + ex.getMessage());
        }
        alertOps(server, "§c[Античит] АВТОБАН " + player.getGameProfile().name() + " [" + code + "]: " + reason);
        SESSIONS.remove(player.getUUID());
        GUARD.reset(player.getUUID());
        String duration = config.banDurationDays > 0 ? ("Срок: " + config.banDurationDays + " дн.\n") : "Срок: навсегда.\n";
        player.connection.disconnect(Component.literal(
            "Вы автоматически заблокированы античитом CopiMine!\n" + duration + "Причина: " + reason));
    }

    static void kickPlayer(MinecraftServer server, ServerPlayer player, String code, String message) {
        if (player == null || server == null) return;
        TOTAL_KICKS.incrementAndGet();
        recordIncident("KICK", player, code, message.replace('\n', ' '));
        alertOps(server, "§e[Античит] КИК " + player.getGameProfile().name() + " [" + code + "]");
        SESSIONS.remove(player.getUUID());
        GUARD.reset(player.getUUID());
        player.connection.disconnect(Component.literal(message));
    }

    private static void alertOps(MinecraftServer server, String message) {
        if (server == null) return;
        Component comp = Component.literal(message);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            try {
                if (server.getPlayerList().isOp(p.nameAndId())) {
                    p.sendSystemMessage(comp);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void recordIncident(String action, ServerPlayer player, String code, String detail) {
        String name = player == null ? "?" : player.getGameProfile().name();
        String uuid = player == null ? "" : player.getUUID().toString();
        String line = Instant.now() + " " + action + " " + name + " [" + code + "] " + detail;
        synchronized (RECENT_INCIDENTS) {
            RECENT_INCIDENTS.addLast(line);
            while (RECENT_INCIDENTS.size() > MAX_RECENT_INCIDENTS) {
                RECENT_INCIDENTS.pollFirst();
            }
        }
        Path p = incidentLogPath;
        if (p == null) {
            MinecraftServer srv = activeServer;
            if (srv != null) {
                p = srv.getWorldPath(LevelResource.ROOT).resolve("copimine-anticheat").resolve("incidents.jsonl");
                incidentLogPath = p;
            }
        }
        if (p != null) {
            try {
                if (p.getParent() != null) Files.createDirectories(p.getParent());
                String json = "{\"ts\":\"" + esc(Instant.now().toString())
                    + "\",\"action\":\"" + esc(action)
                    + "\",\"player\":\"" + esc(name)
                    + "\",\"uuid\":\"" + esc(uuid)
                    + "\",\"code\":\"" + esc(code)
                    + "\",\"detail\":\"" + esc(detail) + "\"}\n";
                Files.writeString(p, json, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ignored) {
            }
        }
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }

    private static void registerCommands(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> d) {
        d.register(Commands.literal("cmac")
            .requires(Commands.hasPermission(ADMIN_CHECK))
            .then(Commands.literal("status").executes(ctx -> {
                long attested = SESSIONS.values().stream().filter(s -> s.attested).count();
                ctx.getSource().sendSuccess(() -> Component.literal(
                    "[AC] enabled=" + config.enabled
                    + " requireAttest=" + config.requireAttestation
                    + " autoBan=" + config.autoBanSevereCheats
                    + " behavioral=" + config.behavioralGuardEnabled
                    + " banDays=" + config.banDurationDays
                    + " attested=" + attested + "/" + SESSIONS.size()
                    + " kicks=" + TOTAL_KICKS.get() + " bans=" + TOTAL_BANS.get()), false);
                return 1;
            }))
            .then(Commands.literal("reload").executes(ctx -> {
                config = AntiCheatConfig.load();
                ctx.getSource().sendSuccess(() -> Component.literal("[AC] Конфигурация античита перезагружена."), false);
                return 1;
            }))
            .then(Commands.literal("list").executes(ctx -> {
                List<String> snap;
                synchronized (RECENT_INCIDENTS) {
                    snap = new ArrayList<>(RECENT_INCIDENTS);
                }
                if (snap.isEmpty()) {
                    ctx.getSource().sendSuccess(() -> Component.literal("[AC] Инцидентов нет."), false);
                    return 1;
                }
                int start = Math.max(0, snap.size() - 15);
                for (int i = start; i < snap.size(); i++) {
                    String line = snap.get(i);
                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                }
                return 1;
            }))
            .then(Commands.literal("inspect")
                .then(Commands.argument("player", StringArgument.word()).executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "player");
                    MinecraftServer srv = ctx.getSource().getServer();
                    ServerPlayer sp = srv.getPlayerList().getPlayerByName(name);
                    if (sp == null) {
                        ctx.getSource().sendFailure(Component.literal("[AC] Игрок не в сети: " + name));
                        return 0;
                    }
                    Session s = SESSIONS.get(sp.getUUID());
                    String info = s == null
                        ? "no-session (synthetic/exempt)"
                        : ("attested=" + s.attested + " launcher=" + s.launcherVersion + " mods=" + s.modCount + " flags=" + s.violations);
                    ctx.getSource().sendSuccess(() -> Component.literal(
                        "[AC] " + name + " | " + info + " | vl={" + GUARD.inspectVl(sp.getUUID()) + "}"), false);
                    return 1;
                })))
            .then(Commands.literal("unban")
                .then(Commands.argument("name", StringArgument.word()).executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "name");
                    MinecraftServer srv = ctx.getSource().getServer();
                    var bans = srv.getPlayerList().getBans();
                    NameAndId matched = null;
                    for (var entry : bans.getEntries()) {
                        NameAndId u = entry.getUser();
                        if (u != null && u.name().equalsIgnoreCase(name)) {
                            matched = u;
                            break;
                        }
                    }
                    if (matched == null) {
                        ctx.getSource().sendFailure(Component.literal("[AC] Бан не найден: " + name));
                        return 0;
                    }
                    bans.remove(matched);
                    String removed = matched.name();
                    ctx.getSource().sendSuccess(() -> Component.literal("[AC] Игрок разбанен: " + removed), false);
                    return 1;
                })))
        );
    }
}
