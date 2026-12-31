package me.copimine.fabric.anticheat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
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
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * R113 Server-side CopiMine Anti-Cheat Controller:
 *  - Challenge/HMAC attestation bound to Launcher 2.0.17 (blocks stripped clients, renamed cheat JARs,
 *    ghost clients, X-Ray packs/shaders, JVM agents, runtime cheat threads).
 *  - Full packet + behavioral + flight-exemption integration (Angel Wings, Creative/Spectator, Elytra,
 *    CopiMine artifacts, Admin Pranks, End Rift Boss fights -> ZERO false positives; real cheats -> auto-ban!).
 *  - Supreme Admins (SudoKillDash9, Alvarez_227):
 *      * Strictly UNBANNABLE by any mechanism (UserBanList/IpBanList guarded + never written to bans).
 *      * Permitted utility mods (Freecam, Litematica, Minimap) once owner-attested, while Anti-XRay stays active.
 *      * STILL actively checked for SEVERE_CHEAT and behavioral hacks -> KICKED with clear anti-cheat alert!
 */
public final class ServerAntiCheat {
    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static final SecureRandom RNG = new SecureRandom();
    private static final PermissionCheck ADMIN_CHECK = new PermissionCheck.Require(Permissions.COMMANDS_ADMIN);
    private static final int MAX_RECENT_INCIDENTS = 40;
    private static final int HEARTBEAT_INTERVAL_TICKS = 3600; // 3 minutes periodic live re-attestation

    private static volatile AntiCheatConfig config = AntiCheatConfig.load();
    private static volatile MinecraftServer activeServer;
    private static volatile Path incidentLogPath;
    private static volatile WatchlistStore watchlist;

    static WatchlistStore watchlist() { return watchlist; }

    private static boolean verifiedGameActor(MinecraftServer server, ServerPlayer player, Session s) {
        return s != null && s.attested && server != null && player != null
            && server.getPlayerList().getPlayer(player.getUUID()) == player
            && !isSyntheticPeer(player)
            && me.copimine.fabric.auth.AuthModule.isAuthenticated(player);
    }

    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();
    private static final ServerCheatGuard GUARD = new ServerCheatGuard();
    private static final Deque<String> RECENT_INCIDENTS = new ArrayDeque<>();
    private static final AtomicInteger TOTAL_KICKS = new AtomicInteger();
    private static final AtomicInteger TOTAL_BANS = new AtomicInteger();
    private static final AtomicInteger TOTAL_RECHECKS = new AtomicInteger();

    public interface PenaltySink {
        void onViolation(ServerPlayer player, String code, String detail);
        void onAutoBan(ServerPlayer player, String code, String reason);
    }

    static final class Session {
        long nonce;
        final int joinTick;
        boolean challengeSent;
        boolean attested;
        boolean ownerAttested;
        long pendingRecheckNonce;
        int pendingRecheckSentTick = -1;
        int nextHeartbeatTick;
        long lastAttestMs;
        int recheckCount;
        String launcherVersion = "";
        String coreShaPrefix = "";
        int modCount;
        int violations;
        List<String> reportedMods = List.of();
        List<String> reportedFindings = List.of();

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
            watchlist = new WatchlistStore(incidentLogPath.resolveSibling("watchlist.json"));
            purgeSupremeBans(server);
            GrimLiveFeed.start(null);
            AppealBridgeServer.start(server);
        });
        ServerLifecycleEvents.SERVER_STARTED.register(GrimCompatBridge::attach);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            GrimCompatBridge.detach();
            AppealBridgeServer.stop();
            GrimLiveFeed.stop();
            WatchlistStore w = watchlist; watchlist = null;
            if (w != null) w.close();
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
                GrimCompatBridge.clearPlayer(p.getUUID());
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(ServerAntiCheat::onTick);

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, env) ->
            registerCommands(dispatcher));
    }

    private static void purgeSupremeBans(MinecraftServer server) {
        if (server == null) return;
        try {
            var bans = server.getPlayerList().getBans();
            List<NameAndId> toRemove = new ArrayList<>();
            for (var entry : bans.getEntries()) {
                if (entry != null && SupremeAdmins.isSupreme(entry.getUser())) {
                    toRemove.add(entry.getUser());
                }
            }
            for (NameAndId u : toRemove) {
                bans.remove(u);
            }
        } catch (Throwable ignored) {
        }
    }

    // ==================== AUTHORITATIVE STATE HOOKS ====================

    public static void onGameModeChanged(ServerPlayer player, GameType oldMode, GameType newMode) {
        if (player == null) return;
        MinecraftServer srv = activeServer != null ? activeServer : player.level().getServer();
        if (srv == null) return;
        GUARD.onGameModeChanged(player, oldMode, newMode, srv.getTickCount());
    }

    public static void onAbilitiesUpdated(ServerPlayer player) {
        if (player == null) return;
        MinecraftServer srv = activeServer != null ? activeServer : player.level().getServer();
        if (srv == null) return;
        GUARD.onAbilitiesUpdated(player, srv.getTickCount());
    }

    public static void onServerTeleport(ServerPlayer player) {
        if (player == null || ServerCheatGuard.isInternalRubberband()) return;
        MinecraftServer srv = activeServer != null ? activeServer : player.level().getServer();
        if (srv == null) return;
        GUARD.onServerTeleport(player, srv.getTickCount());
    }

    // ==================== PACKET HOOKS ====================

    private static MinecraftServer checkPacketContext(ServerPlayer player, Object packet) {
        if (player == null || packet == null || !config.enabled || !config.behavioralGuardEnabled || isSyntheticPeer(player)) {
            return null;
        }
        MinecraftServer srv = activeServer != null ? activeServer : player.level().getServer();
        if (srv == null || !srv.isSameThread()) return null;
        return srv;
    }

    /** Called from AuthPacketMixin @Inject(method="handleAttack", at=@At("HEAD"), cancellable=true). */
    public static void onAttackPacket(ServerPlayer player, ServerboundAttackPacket packet, CallbackInfo ci) {
        MinecraftServer srv = checkPacketContext(player, packet);
        if (srv == null) return;
        if (!admitted(true, player)) { ci.cancel(); return; }
        Entity target = player.level().getEntityOrPart(packet.entityId());
        if (target != null && GUARD.onAttack(srv, player, target, config, sink(srv)) == InteractionResult.FAIL) {
            ci.cancel();
        }
    }

    public static void onPlayerAbilitiesPacket(ServerPlayer player, ServerboundPlayerAbilitiesPacket packet, CallbackInfo ci) {
        MinecraftServer srv = checkPacketContext(player, packet);
        if (srv == null || !admitted(true, player)) return;
        if (GUARD.onPlayerAbilities(srv, player, packet.isFlying(), config, sink(srv)) == InteractionResult.FAIL) {
            ci.cancel();
        }
    }

    public static void onMovePlayerPacket(ServerPlayer player, ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        MinecraftServer srv = checkPacketContext(player, packet);
        if (srv == null || !admitted(true, player)) return;
        double x = packet.getX(player.getX());
        double y = packet.getY(player.getY());
        double z = packet.getZ(player.getZ());
        float xRot = packet.getXRot(player.getXRot());
        if (GUARD.onMovePlayer(srv, player, x, y, z, xRot, packet.hasPosition(), packet.hasRotation(), config, sink(srv)) == InteractionResult.FAIL) {
            ci.cancel();
        }
    }

    public static void onMoveVehiclePacket(ServerPlayer player, ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
        MinecraftServer srv = checkPacketContext(player, packet);
        if (srv == null || !admitted(true, player)) return;
        if (GUARD.onMoveVehicle(srv, player, packet.movingTo().position(), config, sink(srv)) == InteractionResult.FAIL) {
            ci.cancel();
        }
    }

    public static void onUseItemOnPacket(ServerPlayer player, ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        MinecraftServer srv = checkPacketContext(player, packet);
        if (srv == null || !admitted(true, player)) return;
        var held = player.getItemInHand(packet.hand());
        if (GUARD.onUseItemOn(srv, player, held, packet.hitResult(), config, sink(srv)) == InteractionResult.FAIL) {
            ci.cancel();
        }
    }

    public static void onPlayerActionPacket(ServerPlayer player, ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        MinecraftServer srv = checkPacketContext(player, packet);
        if (srv == null || !admitted(true, player)) return;
        var act = packet.getAction();
        if (act == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
            if (GUARD.onReleaseUseItem(srv, player, config, sink(srv)) == InteractionResult.FAIL) {
                ci.cancel();
            }
            return;
        }
        boolean isBreak = act == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK
            || act == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK;
        if (GUARD.onPlayerAction(srv, player, packet.getPos(), isBreak, config, sink(srv)) == InteractionResult.FAIL) {
            ci.cancel();
        }
    }

    public static void onContainerClickPacket(ServerPlayer player, ServerboundContainerClickPacket packet, CallbackInfo ci) {
        MinecraftServer srv = checkPacketContext(player, packet);
        if (srv == null || !admitted(true, player)) return;
        if (GUARD.onContainerClick(srv, player, config, sink(srv)) == InteractionResult.FAIL) {
            ci.cancel();
        }
    }

    public static void onSetCarriedItemPacket(ServerPlayer player, ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        MinecraftServer srv = checkPacketContext(player, packet);
        if (srv == null || !admitted(true, player)) return;
        if (GUARD.onSetCarriedItem(srv, player, packet.getSlot(), config, sink(srv)) == InteractionResult.FAIL) {
            ci.cancel();
        }
    }

    // ==================== ATTESTATION & SESSION ====================

    public static boolean admitted(boolean authenticated, ServerPlayer player) {
        if (!authenticated || player == null) return false;
        if (isSyntheticPeer(player)) return true;
        var session = SESSIONS.get(player.getUUID());
        return session != null && session.attested;
    }

    static boolean ownerAttested(ServerPlayer p) {
        if (p == null || isSyntheticPeer(p) || p.level().getServer().getPlayerList().getPlayer(p.getUUID()) != p) return false;
        Session s = SESSIONS.get(p.getUUID());
        return s != null && s.attested && s.ownerAttested;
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
            return SupremeAdmins.hasVerifiedSession(p) && server.getPlayerList().isOp(p.nameAndId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Public test hook allowing headless integration trials to drive join challenge cleanly. */
    public static void onJoin(MinecraftServer server, ServerPlayer player) {
        if (player == null) return;
        if (isSyntheticPeer(player)) return;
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
        }
    }

    private static void onTick(MinecraftServer server) {
        int tick = server.getTickCount();
        PenaltySink ps = sink(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (isSyntheticPeer(player) || player.hasDisconnected()
                    || player.connection == null || !player.connection.isAcceptingMessages()) continue;
            Session s = SESSIONS.get(player.getUUID());
            if (s == null || !s.attested) {
                if (s == null || tick - s.joinTick >= config.attestTimeoutTicks) {
                    kickPlayer(server, player, "ATTEST_TIMEOUT",
                        "Вход только через лаунчер CopiMine. Обновите игру и запустите её из лаунчера.");
                }
                continue;
            }
            if (config.enabled) GUARD.onTick(server, player, config, ps);
            // R124 Server-initiated periodic live re-attestation heartbeat (defeats post-join client freeze/bypass)
            if (config.enabled && config.requireAttestation) {
                if (s.pendingRecheckNonce != 0L) {
                    if (tick - s.pendingRecheckSentTick >= config.attestTimeoutTicks) {
                        kickPlayer(server, player, "RECHECK_TIMEOUT",
                            "Античит CopiMine не получил ответ на живую проверку клиента. Перезапустите игру через лаунчер.");
                        continue;
                    }
                } else if (s.nextHeartbeatTick > 0 && tick >= s.nextHeartbeatTick) {
                    sendLiveRecheck(server, player, s, tick);
                }
            }
            WatchlistStore w = watchlist;
            if (tick % 100 == 0 && w != null && w.active(player.getUUID()) && verifiedGameActor(server, player, s)) {
                var history=GUARD.snapshotTimeline(player.getUUID());
                if (!history.isEmpty()) {
                    var a=history.getLast();
                    if (tick-a.tick()<=100) w.sample(player.getUUID(),System.currentTimeMillis(),
                        a.speedBps(),a.dyBps(),a.airTicks(),a.pingMs(),a.attacks20t(),a.onGround(),a.gameMode());
                }
            }
        }
    }

    public static void handleAttest(MinecraftServer server, ServerPlayer player, AntiCheatWire.Attest payload) {
        if (player == null || payload == null || isSyntheticPeer(player)) return;
        UUID id = player.getUUID();
        Session s = SESSIONS.get(id);
        if (s == null) return;
        boolean recheck = (payload.flags() & AntiCheatWire.FLAG_RECHECK) != 0;
        if (s.attested && !recheck) return;

        if (server.getPlayerList().getPlayer(id) != player) return;
        boolean matchesPendingRecheck = recheck && s.attested && s.pendingRecheckNonce != 0L && payload.nonce() == s.pendingRecheckNonce;
        boolean nonceOk = matchesPendingRecheck || (payload.nonce() == s.nonce);
        var proof = LaunchAccess.proof(player.getGameProfile().name(), id, payload, Instant.now().getEpochSecond(), s.attested);
        if (s.attested != recheck || !nonceOk || !proof.accepted() || (recheck && s.ownerAttested != proof.owner())) {
            s.attested = false;
            s.ownerAttested = false;
            s.pendingRecheckNonce = 0L;
            kickPlayer(server, player, "LAUNCH_REQUIRED",
                "Вход только через официальный лаунчер CopiMine. Обновите сборку и перезапустите игру.");
            return;
        }
        if (matchesPendingRecheck) {
            s.nonce = s.pendingRecheckNonce;
            s.pendingRecheckNonce = 0L;
            s.pendingRecheckSentTick = -1;
            s.recheckCount++;
            TOTAL_RECHECKS.incrementAndGet();
        } else if (recheck) {
            s.recheckCount++;
            TOTAL_RECHECKS.incrementAndGet();
        }
        s.lastAttestMs = System.currentTimeMillis();
        int stagger = Math.abs(id.hashCode() % 400);
        s.nextHeartbeatTick = server.getTickCount() + HEARTBEAT_INTERVAL_TICKS + stagger;
        s.ownerAttested = proof.owner();
        if (!config.enabled) { s.attested = true; return; }
        s.launcherVersion = payload.launcherVersion() == null ? "" : payload.launcherVersion();
        s.coreShaPrefix = payload.coreShaPrefix() == null ? "" : payload.coreShaPrefix();
        s.reportedMods = payload.modSummary() == null ? List.of() : List.copyOf(payload.modSummary());
        s.reportedFindings = payload.findings() == null ? List.of() : List.copyOf(payload.findings());
        s.modCount = s.reportedMods.size();

        Set<String> severeLabels = new LinkedHashSet<>();
        Set<String> blockedLabels = new LinkedHashSet<>();

        // Evaluate client-reported findings
        for (String raw : s.reportedFindings) {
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

        // Server-side re-check of reported mod list against rules + extraBlockedMods
        for (String entry : s.reportedMods) {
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

        // Enforce
        if (!severeLabels.isEmpty()) {
            String summary = joinLimited(severeLabels, 4);
            GUARD.recordExternalFlag(id, server.getTickCount(), "CLIENT_SEVERE_CHEAT", summary);
            banOrKickSevere(server, player, "CLIENT_SEVERE_CHEAT",
                "Обнаружены запрещённые читы: " + summary);
            return;
        }
        if (!blockedLabels.isEmpty() && config.kickUtilityMods) {
            String summary = joinLimited(blockedLabels, 4);
            // Verified owner-attested Supreme Admins are permitted utility mods (Freecam, Litematica, Minimap);
            // server-side anti-xray remains active for everyone.
            if (s.ownerAttested || isOpExempt(server, player, config)) {
                s.attested = true;
                recordIncident("SUPREME_UTILITY_ALLOW", player, "CLIENT_BLOCKED_MOD", summary);
                return;
            }
            kickPlayer(server, player, "CLIENT_BLOCKED_MOD",
                "Вход запрещён античитом CopiMine!\nОбнаружены запрещённые моды/ресурспаки: " + summary
                + "\nУдалите их из папки mods / resourcepacks и перезапустите игру.");
            return;
        }

        s.attested = true;
    }

    private static boolean sendLiveRecheck(MinecraftServer server, ServerPlayer player, Session s, int tick) {
        if (server == null || player == null || s == null || !s.attested) return false;
        if (s.pendingRecheckNonce != 0L) return false;
        try {
            if (!ServerPlayNetworking.canSend(player, AntiCheatWire.Challenge.ID)) return false;
            long nextNonce = RNG.nextLong();
            if (nextNonce == 0L || nextNonce == s.nonce) nextNonce = s.nonce ^ 0x5A5A5A5A1337L;
            if (nextNonce == 0L) nextNonce = 1L;
            s.pendingRecheckNonce = nextNonce;
            s.pendingRecheckSentTick = tick;
            ServerPlayNetworking.send(player, new AntiCheatWire.Challenge(
                nextNonce, AntiCheatWire.PROTOCOL_VERSION, config.requireAttestation));
            return true;
        } catch (Throwable ignored) {
            s.pendingRecheckNonce = 0L;
            s.pendingRecheckSentTick = -1;
            return false;
        }
    }

    /** Public hook for /cmac recheck and authenticated web admin bridge to force an immediate live scan. */
    public static boolean triggerLiveRecheck(MinecraftServer server, ServerPlayer player) {
        if (server == null || player == null || isSyntheticPeer(player)) return false;
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.attested) return false;
        return sendLiveRecheck(server, player, s, server.getTickCount());
    }

    /** R126 helper: triggers live re-attestation for every online attested player. */
    public static int recheckAllOnline(MinecraftServer server) {
        if (server == null) return 0;
        int sent = 0;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (triggerLiveRecheck(server, p)) sent++;
        }
        return sent;
    }

    /** R126 helper: concise Risk/Grim/VL/Launcher summary for /admin player cockpit toast. */
    public static String inspectPlayerSummary(MinecraftServer server, ServerPlayer sp) {
        if (server == null || sp == null) return "Игрок не в сети.";
        UUID id = sp.getUUID();
        Session s = SESSIONS.get(id);
        int g5 = GrimLiveFeed.recentCount(id);
        WatchlistStore w = watchlist;
        boolean onWl = w != null && w.active(id);
        int risk = GUARD.computeRiskScore(id, g5, onWl);
        String ver = (s != null && !s.launcherVersion.isEmpty()) ? ("v" + s.launcherVersion) : "нет";
        return sp.getGameProfile().name()
            + " · Риск " + risk + "/100 (" + ServerCheatGuard.riskTier(risk) + ")"
            + " · Grim5м=" + g5
            + (onWl ? " · WATCH" : "")
            + " · Лаунчер " + ver
            + " · VL {" + GUARD.inspectVl(id) + "}";
    }

    /** R126 helper: clears both behavioral VLs and Watchlist state upon appeal approval. */
    public static void clearPlayerOnPardon(UUID id) {
        if (id == null) return;
        GUARD.reset(id);
        WatchlistStore w = watchlist;
        if (w != null && w.available()) {
            try {
                JsonObject dos = w.dossier(id, System.currentTimeMillis());
                if (dos != null && dos.has("revision") && dos.get("revision").isJsonPrimitive()) {
                    long rev = dos.get("revision").getAsLong();
                    if (rev >= 1) w.clear(id, rev, System.currentTimeMillis());
                }
            } catch (Throwable ignored) {}
        }
    }

    /**
     * R126 Live Enforcement hook called by AppealBridgeServer when the Launcher Tray daemon
     * detects a confirmed severe runtime cheat (DLL injection, cheat injector, tampered mod, debugger, cheat overlay).
     *  - Supreme Admins (SudoKillDash9, Alvarez_227): NEVER banned; kicked immediately with alert if online.
     *  - Regular players: writes full AppealDossier (CM-AC-XXXXXX), bans by UUID (even if java.exe already closed),
     *    disconnects immediately if online, alerts online admins, and returns action + appealCode.
     */
    public static JsonObject enforceLauncherViolation(
            MinecraftServer server,
            UUID playerUuid,
            String playerName,
            String code,
            String reason,
            String detail,
            String launcherVersion) {
        JsonObject out = new JsonObject();
        if (server == null || playerUuid == null) {
            out.addProperty("ok", false);
            out.addProperty("action", "error");
            out.addProperty("message", "Invalid server or UUID");
            return out;
        }
        String safeName = (playerName == null || playerName.isBlank()) ? playerUuid.toString().substring(0, 8) : playerName.trim();
        String safeCode = (code == null || code.isBlank()) ? "LAUNCHER_SEVERE_CHEAT" : code.trim().toUpperCase(Locale.ROOT);
        String safeReason = (reason == null || reason.isBlank())
            ? "Античит лаунчера обнаружил запрещённое ПО (" + safeCode + ")"
            : reason.trim();
        ServerPlayer online = server.getPlayerList().getPlayer(playerUuid);
        if (online != null) safeName = online.getGameProfile().name();

        // Supreme Admin hard immunity: NEVER banned, ALWAYS kicked with alert!
        if (SupremeAdmins.isSupremeUuid(playerUuid) || (online != null && SupremeAdmins.isSupreme(online))) {
            recordIncident("SUPREME_LAUNCHER_KICK", online, safeCode, safeReason + " | " + detail);
            if (online != null) {
                kickPlayer(server, online, safeCode,
                    "Сработал античит лаунчера CopiMine!\n"
                    + "Причина: " + safeReason + "\n"
                    + "(Высший администратор: бан не применяется, выдан кик)");
            }
            out.addProperty("ok", true);
            out.addProperty("action", "supreme_kick");
            out.addProperty("appealCode", "");
            out.addProperty("reason", safeReason);
            return out;
        }

        if (!config.autoBanSevereCheats) {
            if (online != null) {
                kickPlayer(server, online, safeCode, "Сработал античит лаунчера CopiMine!\nПричина: " + safeReason);
            }
            out.addProperty("ok", true);
            out.addProperty("action", "kicked");
            out.addProperty("appealCode", "");
            out.addProperty("reason", safeReason);
            return out;
        }

        Session s = SESSIONS.get(playerUuid);
        GUARD.recordExternalFlag(playerUuid, server.getTickCount(), safeCode, detail == null ? safeReason : detail);
        String appealCode = AppealDossier.writeLauncherBanDossier(
            server,
            playerUuid,
            safeName,
            online,
            safeCode,
            safeReason,
            detail,
            config.banDurationDays,
            (launcherVersion != null && !launcherVersion.isBlank()) ? launcherVersion : (s == null ? "" : s.launcherVersion),
            s == null ? List.of() : s.reportedMods,
            GUARD.inspectVl(playerUuid),
            GUARD.snapshotTimeline(playerUuid),
            GUARD.snapshotFlags(playerUuid)
        );

        TOTAL_BANS.incrementAndGet();
        recordIncident("LAUNCHER_BAN", online, safeCode, safeName + " " + safeReason + " appeal=" + appealCode);
        Date expires = config.banDurationDays > 0
            ? new Date(System.currentTimeMillis() + config.banDurationDays * 86_400_000L)
            : null;
        try {
            NameAndId targetId = online != null ? online.nameAndId() : new NameAndId(playerUuid, safeName);
            UserBanListEntry entry = new UserBanListEntry(
                targetId, new Date(), "CopiMine-AntiCheat", expires,
                safeReason + " [Код апелляции: " + appealCode + "]");
            server.getPlayerList().getBans().add(entry);
        } catch (Throwable ex) {
            alertOps(server, "[AC] Ошибка записи бана лаунчера для " + safeName + ": " + ex.getMessage());
        }
        alertOps(server, "§c[Античит·Трей] АВТОБАН " + safeName
            + " [" + safeCode + "]: " + safeReason + " §7(Апелляция: " + appealCode + ")");
        SESSIONS.remove(playerUuid);
        GUARD.reset(playerUuid);
        if (online != null && online.connection != null) {
            String duration = config.banDurationDays > 0 ? ("Срок: " + config.banDurationDays + " дн.\n") : "Срок: навсегда.\n";
            online.connection.disconnect(Component.literal(
                "Вы автоматически заблокированы античитом CopiMine!\n"
                + duration
                + "Причина: " + safeReason + "\n\n"
                + "Код апелляции: " + appealCode + "\n"
                + "Подать апелляцию можно на сайте copimine.ru"));
        }

        out.addProperty("ok", true);
        out.addProperty("action", "banned");
        out.addProperty("appealCode", appealCode);
        out.addProperty("playerName", safeName);
        out.addProperty("reason", safeReason);
        return out;
    }

    /** Live 24/7 anti-cheat state JSON for AppealBridgeServer (/internal/admin/anticheat-live). */
    public static JsonObject liveStatusJson(MinecraftServer server) {
        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.addProperty("engineVersion", "R124");
        out.addProperty("tuningProfile", "R130-GrimCompat");
        out.addProperty("release", "R130");
        out.addProperty("enabled", config.enabled);
        out.addProperty("requireAttestation", config.requireAttestation);
        out.addProperty("behavioralGuardEnabled", config.behavioralGuardEnabled);
        out.addProperty("autoBanSevereCheats", config.autoBanSevereCheats);
        out.addProperty("heartbeatIntervalSec", HEARTBEAT_INTERVAL_TICKS / 20);
        out.addProperty("totalKicks", TOTAL_KICKS.get());
        out.addProperty("totalBans", TOTAL_BANS.get());
        out.addProperty("totalRechecks", TOTAL_RECHECKS.get());
        WatchlistStore w = watchlist;
        out.addProperty("watchlistActive", w == null ? 0 : w.activeCount());
        out.add("grim", GrimLiveFeed.toJson());
        out.add("grimCompat", GrimCompatBridge.statusJson());

        int online = 0;
        int attestedCount = 0;
        long nowMs = System.currentTimeMillis();
        int tick = server == null ? 0 : server.getTickCount();
        JsonArray playersArr = new JsonArray();
        if (server != null) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                online++;
                UUID id = p.getUUID();
                Session s = SESSIONS.get(id);
                boolean att = s != null && s.attested;
                if (att) attestedCount++;
                boolean onWatch = w != null && w.active(id);
                int grim5m = GrimLiveFeed.recentCount(id);
                int risk = GUARD.computeRiskScore(id, grim5m, onWatch);

                JsonObject row = new JsonObject();
                row.addProperty("name", p.getGameProfile().name());
                row.addProperty("uuid", id.toString());
                row.addProperty("attested", att);
                row.addProperty("supreme", SupremeAdmins.isSupreme(p));
                row.addProperty("launcherVersion", s == null ? "" : s.launcherVersion);
                row.addProperty("modCount", s == null ? 0 : s.modCount);
                row.addProperty("recheckCount", s == null ? 0 : s.recheckCount);
                row.addProperty("recheckPending", s != null && s.pendingRecheckNonce != 0L);
                row.addProperty("heartbeatAgeSec", (s != null && s.lastAttestMs > 0) ? Math.max(0L, (nowMs - s.lastAttestMs) / 1000L) : -1L);
                row.addProperty("pingMs", p.connection == null ? 0 : p.connection.latency());
                row.addProperty("mode", p.gameMode.getGameModeForPlayer().getName());
                row.addProperty("riskScore", risk);
                row.addProperty("riskTier", ServerCheatGuard.riskTier(risk));
                row.addProperty("watchlist", onWatch);
                row.addProperty("grimRecent5m", grim5m);
                row.addProperty("vl", GUARD.inspectVl(id));
                row.addProperty("exemptions", GUARD.inspectExemptions(p, tick));
                playersArr.add(row);
            }
        }
        out.addProperty("onlineCount", online);
        out.addProperty("attestedCount", attestedCount);
        out.add("players", playersArr);

        JsonArray incArr = new JsonArray();
        synchronized (RECENT_INCIDENTS) {
            for (String line : RECENT_INCIDENTS) incArr.add(line);
        }
        out.add("recentIncidents", incArr);
        return out;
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
                WatchlistStore w = watchlist;
                if (w != null && verifiedGameActor(server, player, s)) {
                    if (w.flag(player.getUUID(),player.getGameProfile().name(),code,GUARD.inspectVl(player.getUUID()),detail,System.currentTimeMillis()))
                        System.out.println("COPIMINE_WATCHLIST_OPENED check="+code);
                }
                alertOps(server, msg);
            }

            @Override
            public void onAutoBan(ServerPlayer player, String code, String reason) {
                banOrKickSevere(server, player, code, reason);
            }
        };
    }

    private static void banOrKickSevere(MinecraftServer server, ServerPlayer player, String code, String reason) {
        // Pre-login connection claiming a Supreme UUID never writes a ban against the owner.
        if (SupremeAdmins.isSupremeUuid(player.getUUID()) && !SupremeAdmins.hasVerifiedSession(player)) {
            kickPlayer(server, player, code,
                "Сработал античит CopiMine!\nПричина: " + reason);
            return;
        }
        // Verified Supreme Admins: NEVER banned, ALWAYS kicked with anti-cheat alert so cheats cannot enter & can be tested!
        if (SupremeAdmins.isSupreme(player) || SupremeAdmins.isSupremeUuid(player.getUUID())) {
            kickPlayer(server, player, code,
                "Сработал античит CopiMine!\n"
                + "Причина: " + reason + "\n"
                + "(Высший администратор: блокировка аккаунта запрещена, выдан кик)");
            return;
        }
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
        // Belt-and-suspenders guard: Supreme Admins can NEVER be banned under any circumstance.
        if (SupremeAdmins.isSupreme(player) || SupremeAdmins.isSupremeUuid(player.getUUID())) {
            kickPlayer(server, player, code,
                "Сработал античит CopiMine!\nПричина: " + reason + "\n(Высший администратор: бан не применяется)");
            return;
        }
        Session s = SESSIONS.get(player.getUUID());
        String appealCode = AppealDossier.writeBanDossier(
            server,
            player,
            code,
            reason,
            config.banDurationDays,
            s == null ? "" : s.launcherVersion,
            s == null ? "" : s.coreShaPrefix,
            s == null ? List.of() : s.reportedMods,
            s == null ? List.of() : s.reportedFindings,
            GUARD.inspectVl(player.getUUID()),
            GUARD.snapshotTimeline(player.getUUID()),
            GUARD.snapshotFlags(player.getUUID())
        );

        TOTAL_BANS.incrementAndGet();
        recordIncident("BAN", player, code, reason + " appeal=" + appealCode);
        Date expires = config.banDurationDays > 0
            ? new Date(System.currentTimeMillis() + config.banDurationDays * 86_400_000L)
            : null;
        try {
            UserBanListEntry entry = new UserBanListEntry(
                player.nameAndId(), new Date(), "CopiMine-AntiCheat", expires,
                reason + " [Код апелляции: " + appealCode + "]");
            server.getPlayerList().getBans().add(entry);
        } catch (Throwable ex) {
            alertOps(server, "[AC] Ошибка записи бана для " + player.getGameProfile().name() + ": " + ex.getMessage());
        }
        alertOps(server, "§c[Античит] АВТОБАН " + player.getGameProfile().name()
            + " [" + code + "]: " + reason + " §7(Апелляция: " + appealCode + ")");
        SESSIONS.remove(player.getUUID());
        GUARD.reset(player.getUUID());
        String duration = config.banDurationDays > 0 ? ("Срок: " + config.banDurationDays + " дн.\n") : "Срок: навсегда.\n";
        player.connection.disconnect(Component.literal(
            "Вы автоматически заблокированы античитом CopiMine!\n"
            + duration
            + "Причина: " + reason + "\n\n"
            + "Код апелляции: " + appealCode + "\n"
            + "Подать апелляцию можно на сайте copimine.ru\n"
            + "(при вашем согласии к заявке прикрепится серверный журнал проверки)"));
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
                if (SupremeAdmins.isSupreme(p) || server.getPlayerList().isOp(p.nameAndId())) {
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
                WatchlistStore w = watchlist;
                int wlCount = w == null ? 0 : w.activeCount();
                int grim5m = GrimLiveFeed.snapshot().totalRecent5m();
                ctx.getSource().sendSuccess(() -> Component.literal(
                    "[AC R130] enabled=" + config.enabled
                    + " requireAttest=" + config.requireAttestation
                    + " autoBan=" + config.autoBanSevereCheats
                    + " behavioral=" + config.behavioralGuardEnabled
                    + " attested=" + attested + "/" + SESSIONS.size()
                    + " rechecks=" + TOTAL_RECHECKS.get()
                    + " watchlist=" + wlCount
                    + " grim5m=" + grim5m
                    + " grimCompat=" + GrimCompatBridge.isHooked() + "(fp=" + GrimCompatBridge.suppressedCount() + ")"
                    + " kicks=" + TOTAL_KICKS.get() + " bans=" + TOTAL_BANS.get()), false);
                return 1;
            }))
            .then(Commands.literal("live").executes(ctx -> {
                MinecraftServer srv = ctx.getSource().getServer();
                var players = srv.getPlayerList().getPlayers();
                if (players.isEmpty()) {
                    ctx.getSource().sendSuccess(() -> Component.literal("[AC R124] В сети нет игроков. Grim 5м=" + GrimLiveFeed.snapshot().totalRecent5m()), false);
                    return 1;
                }
                WatchlistStore w = watchlist;
                for (ServerPlayer sp : players) {
                    int g5 = GrimLiveFeed.recentCount(sp.getUUID());
                    boolean onWl = w != null && w.active(sp.getUUID());
                    int risk = GUARD.computeRiskScore(sp.getUUID(), g5, onWl);
                    Session s = SESSIONS.get(sp.getUUID());
                    String line = "[AC] " + sp.getGameProfile().name()
                        + " risk=" + risk + "/100 (" + ServerCheatGuard.riskTier(risk) + ")"
                        + (onWl ? " [WATCH]" : "")
                        + " attest=" + (s != null && s.attested)
                        + " grim5m=" + g5
                        + " vl={" + GUARD.inspectVl(sp.getUUID()) + "}";
                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                }
                return 1;
            }))
            .then(Commands.literal("watchlist").executes(ctx -> {
                WatchlistStore w = watchlist;
                if (w == null || !w.available()) {
                    ctx.getSource().sendFailure(Component.literal("[AC] Watchlist недоступен."));
                    return 0;
                }
                JsonObject list = w.list(System.currentTimeMillis());
                JsonArray arr = list.getAsJsonArray("players");
                if (arr == null || arr.isEmpty()) {
                    ctx.getSource().sendSuccess(() -> Component.literal("[AC] Активных игроков под наблюдением нет."), false);
                    return 1;
                }
                ctx.getSource().sendSuccess(() -> Component.literal("[AC] Под наблюдением: " + arr.size()), false);
                for (int i = 0; i < Math.min(arr.size(), 10); i++) {
                    JsonObject o = arr.get(i).getAsJsonObject();
                    String msg = " - " + o.get("name").getAsString()
                        + " [" + o.get("lastCode").getAsString() + "] flags=" + o.get("flagCount").getAsInt();
                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                }
                return 1;
            }))
            .then(Commands.literal("recheck")
                .then(Commands.argument("player", StringArgument.word()).executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "player");
                    MinecraftServer srv = ctx.getSource().getServer();
                    ServerPlayer sp = srv.getPlayerList().getPlayerByName(name);
                    if (sp == null) {
                        ctx.getSource().sendFailure(Component.literal("[AC] Игрок не в сети: " + name));
                        return 0;
                    }
                    boolean ok = triggerLiveRecheck(srv, sp);
                    if (!ok) {
                        ctx.getSource().sendFailure(Component.literal("[AC] Не удалось отправить живую перепроверку (нет активной сессии или проверка уже идёт)."));
                        return 0;
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal("[AC] Запрос живой перепроверки отправлен игроку " + name + "."), false);
                    return 1;
                })))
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
            .then(Commands.literal("appeals").executes(ctx -> {
                Path dir = AppealDossier.appealsDir(ctx.getSource().getServer());
                if (!Files.isDirectory(dir)) {
                    ctx.getSource().sendSuccess(() -> Component.literal("[AC] Досье автобанов пока отсутствуют."), false);
                    return 1;
                }
                try (var stream = Files.list(dir)) {
                    var names = stream.filter(p -> p.toString().endsWith(".json"))
                        .map(p -> p.getFileName().toString().replace(".json", ""))
                        .sorted().toList();
                    if (names.isEmpty()) {
                        ctx.getSource().sendSuccess(() -> Component.literal("[AC] Досье автобанов отсутствуют."), false);
                        return 1;
                    }
                    int from = Math.max(0, names.size() - 15);
                    ctx.getSource().sendSuccess(() -> Component.literal(
                        "[AC] Последние досье (" + names.size() + "): " + String.join(", ", names.subList(from, names.size()))), false);
                } catch (IOException ex) {
                    ctx.getSource().sendFailure(Component.literal("[AC] Ошибка чтения досье: " + ex.getMessage()));
                    return 0;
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
                    long hbAge = (s != null && s.lastAttestMs > 0) ? Math.max(0L, (System.currentTimeMillis() - s.lastAttestMs) / 1000L) : -1L;
                    int grim5m = GrimLiveFeed.recentCount(sp.getUUID());
                    WatchlistStore w = watchlist;
                    int risk = GUARD.computeRiskScore(sp.getUUID(), grim5m, w != null && w.active(sp.getUUID()));
                    String info = s == null
                        ? "no-session (synthetic/exempt)"
                        : ("attested=" + s.attested + " owner=" + s.ownerAttested + " launcher=" + s.launcherVersion
                            + " mods=" + s.modCount + " rechecks=" + s.recheckCount + " hb=" + hbAge + "s flags=" + s.violations);
                    String ex = GUARD.inspectExemptions(sp, srv.getTickCount());
                    ctx.getSource().sendSuccess(() -> Component.literal(
                        "[AC] " + name + (SupremeAdmins.isSupreme(sp) ? " [SUPREME]" : "")
                        + " risk=" + risk + "/100(" + ServerCheatGuard.riskTier(risk) + ") grim5m=" + grim5m
                        + " | " + info + " | exempt={" + ex + "} | vl={" + GUARD.inspectVl(sp.getUUID()) + "}"), false);
                    return 1;
                })))
            .then(Commands.literal("reset")
                .then(Commands.argument("player", StringArgument.word()).executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "player");
                    MinecraftServer srv = ctx.getSource().getServer();
                    ServerPlayer sp = srv.getPlayerList().getPlayerByName(name);
                    if (sp == null) {
                        ctx.getSource().sendFailure(Component.literal("[AC] Игрок не в сети: " + name));
                        return 0;
                    }
                    GUARD.reset(sp.getUUID());
                    GUARD.grantGrace(sp.getUUID(), srv.getTickCount() + 60);
                    ctx.getSource().sendSuccess(() -> Component.literal("[AC] Счётчики античита сброшены: " + name), false);
                    return 1;
                })))
            .then(Commands.literal("exempt")
                .then(Commands.argument("player", StringArgument.word())
                    .then(Commands.argument("seconds", IntegerArgument.integer(5, 3600)).executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "player");
                        int secs = IntegerArgument.getInteger(ctx, "seconds");
                        MinecraftServer srv = ctx.getSource().getServer();
                        ServerPlayer sp = srv.getPlayerList().getPlayerByName(name);
                        if (sp == null) {
                            ctx.getSource().sendFailure(Component.literal("[AC] Игрок не в сети: " + name));
                            return 0;
                        }
                        GUARD.exemptions().grantManualExemption(sp.getUUID(), srv.getTickCount() + secs * 20);
                        ctx.getSource().sendSuccess(() -> Component.literal(
                            "[AC] Временное освобождение полёта/движения для " + name + " на " + secs + " с."), false);
                        return 1;
                    }))))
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
