package me.copimine.fabric.anticheat;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import me.copimine.fabric.brew.BrewLabModule;
import me.copimine.fabric.event.RiftService;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;

/**
 * Loopback-only authenticated HTTP bridge (127.0.0.1:25849) enabling copimine.ru to:
 *  1) Fetch a player's local anti-cheat appeal dossier ONLY with explicit opt-in consent.
 *  2) Pardon (unban) a player live on the running Minecraft server.
 *  3) Read live 24/7 server telemetry (TPS, MSPT, heap, chunks, entities, roster, event, brewing)
 *     even when 0 admins or 0 players are online.
 *  4) Execute authenticated admin commands directly inside the Fabric server tick thread
 *     (no fake bot entity needed, zero TAB clutter, Supreme Admin unbannable guard enforced).
 */
public final class AppealBridgeServer {
    private static final Pattern CODE_RE = Pattern.compile("^CM-AC-[A-Z0-9]{6}$");
    private static final Pattern NAME_RE = Pattern.compile("^[A-Za-z0-9_]{1,16}$");
    private static final Set<String> FORBIDDEN_ROOTS = Set.of("stop", "restart", "shutdown");
    private static final Set<String> PUNISH_ROOTS = Set.of(
        "ban", "ban-ip", "kick", "mute", "tempban", "freeze", "kill", "clear",
        "cmadmin", "cmod", "cmac", "cmguard", "cmgroup"
    );
    private static final Gson GSON = new Gson();
    private static final int DEFAULT_PORT = 25849;
    private static final int MAX_BODY_BYTES = 16 * 1024;
    private static final long STARTED_MS = System.currentTimeMillis();

    private static volatile HttpServer server;
    private static volatile MinecraftServer mcServer;
    private static volatile byte[] tokenBytes;

    private AppealBridgeServer() {}

    public static synchronized void start(MinecraftServer mc) {
        stop();
        mcServer = mc;
        String token = System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
        if (token == null || token.trim().length() < 32) {
            return;
        }
        tokenBytes = ("Bearer " + token.trim()).getBytes(StandardCharsets.UTF_8);
        int port = DEFAULT_PORT;
        String portEnv = System.getenv("COPIMINE_AC_APPEAL_PORT");
        if (portEnv != null && !portEnv.isBlank()) {
            try {
                int p = Integer.parseInt(portEnv.trim());
                if (p >= 1 && p <= 65535) port = p;
            } catch (NumberFormatException ignored) {
            }
        }
        try {
            HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 12);
            http.setExecutor(Executors.newFixedThreadPool(3, r -> {
                Thread t = new Thread(r, "copimine-site-bridge");
                t.setDaemon(true);
                return t;
            }));
            http.createContext("/api/v1/ac/appeal/fetch-scoped", AppealBridgeServer::handleFetch);
            http.createContext("/api/v1/ac/appeal/pardon", AppealBridgeServer::handlePardon);
            http.createContext("/internal/admin/telemetry", AppealBridgeServer::handleTelemetry);
            http.createContext("/internal/admin/anticheat-watchlist", AppealBridgeServer::handleWatchlist);
            http.createContext("/internal/admin/anticheat-live", AppealBridgeServer::handleAntiCheatLive);
            http.createContext("/internal/admin/anticheat-recheck", AppealBridgeServer::handleAntiCheatRecheck);
            http.createContext("/internal/admin/anticheat-live-enforce", AppealBridgeServer::handleAntiCheatLiveEnforce);
            http.createContext("/internal/admin/grief/inspect", AppealBridgeServer::handleGriefInspect);
            http.createContext("/internal/admin/grief/rollback", AppealBridgeServer::handleGriefRollback);
            http.createContext("/internal/admin/live-world", AppealBridgeServer::handleLiveWorld);
            http.createContext("/internal/admin/inventory/slot", AppealBridgeServer::handleInventorySlotEdit);
            http.createContext("/internal/admin/items/grant", AppealBridgeServer::handleAdminItemGrant);
            http.createContext("/internal/admin/items/catalog", AppealBridgeServer::handleAdminItemCatalog);
            http.createContext("/internal/admin/narcotics/status", AppealBridgeServer::handleNarcoticsStatus);
            http.createContext("/internal/admin/narcotics/active", AppealBridgeServer::handleNarcoticsActive);
            http.createContext("/internal/admin/narcotics/apply", AppealBridgeServer::handleNarcoticsApply);
            http.createContext("/internal/admin/narcotics/clear", AppealBridgeServer::handleNarcoticsClear);
            http.createContext("/internal/admin/narcotics/clear-all", AppealBridgeServer::handleNarcoticsClearAll);
            http.createContext("/internal/admin/alerts/live", AppealBridgeServer::handleAlertsLive);
            http.createContext("/internal/admin/actions",AppealBridgeServer::handleTyped);
            http.createContext("/internal/admin/command", AppealBridgeServer::handleCommand);
            http.start();
            server = http;
            System.out.println("COPIMINE_AC_APPEAL_BRIDGE_READY host=127.0.0.1 port=" + port + " console24x7=true");
        } catch (IOException ex) {
            System.err.println("COPIMINE_AC_APPEAL_BRIDGE_ERR " + ex.getMessage());
        }
    }

    public static synchronized void stop() {
        HttpServer s = server;
        server = null;
        mcServer = null;
        if (s != null) {
            try {
                s.stop(0);
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean authorized(HttpExchange ex) {
        byte[] expected = tokenBytes;
        if (expected == null || expected.length < 32) return false;
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        if (auth == null) return false;
        return MessageDigest.isEqual(expected, auth.getBytes(StandardCharsets.UTF_8));
    }

    private static JsonObject readJson(HttpExchange ex) throws IOException {
        byte[] raw = ex.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
        if (raw.length == 0 || raw.length > MAX_BODY_BYTES) return null;
        try {
            var el = JsonParser.parseString(new String(raw, StandardCharsets.UTF_8));
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void sendJson(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (var out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String errJson(String code, String msg) {
        JsonObject o = new JsonObject();
        o.addProperty("ok", false);
        o.addProperty("code", code);
        o.addProperty("message", msg);
        return GSON.toJson(o);
    }

    private static void handleGriefInspect(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "GET required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            String rawQ = ex.getRequestURI().getRawQuery();
            String player = "";
            int minutes = 1440;
            int limit = 80;
            if (rawQ != null) {
                for (String part : rawQ.split("&")) {
                    int eq = part.indexOf('=');
                    if (eq <= 0) continue;
                    String k = part.substring(0, eq);
                    String v = java.net.URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8);
                    if ("player".equals(k)) player = v.trim();
                    else if ("minutes".equals(k)) {
                        try { minutes = Math.clamp(Integer.parseInt(v.trim()), 0, 43200); } catch (NumberFormatException ignored) {}
                    } else if ("limit".equals(k)) {
                        try { limit = Math.clamp(Integer.parseInt(v.trim()), 1, 250); } catch (NumberFormatException ignored) {}
                    }
                }
            }
            final String fPlayer = player;
            final int fMinutes = minutes, fLimit = limit;
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    fut.complete(me.copimine.fabric.moderation.GriefRollbackEngine.inspectPlayerJson(
                        mc, fPlayer, fMinutes, null, null, 0, fLimit));
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            sendJson(ex, 200, GSON.toJson(fut.get(3, TimeUnit.SECONDS)));
        } catch (Throwable ex2) {
            sendJson(ex, 500, errJson("grief_inspect_failed", "Не удалось загрузить журнал грифа."));
        } finally {
            ex.close();
        }
    }

    private static void handleGriefRollback(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "POST required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            JsonObject req = readJson(ex);
            if (req == null || !req.has("player") || !req.get("player").isJsonPrimitive()) {
                sendJson(ex, 400, errJson("invalid_player", "player required"));
                return;
            }
            String player = req.get("player").getAsString().trim();
            if (player.isEmpty() || player.length() > 64) {
                sendJson(ex, 400, errJson("invalid_player", "Invalid player identifier"));
                return;
            }
            int minutes = req.has("minutes") && req.get("minutes").isJsonPrimitive()
                ? Math.clamp(req.get("minutes").getAsInt(), 1, 43200) : 1440;
            String modeRaw = req.has("mode") && req.get("mode").isJsonPrimitive()
                ? req.get("mode").getAsString() : "all";
            String actorName = req.has("actorName") && req.get("actorName").isJsonPrimitive()
                ? req.get("actorName").getAsString().trim() : "web-admin";
            var mode = me.copimine.fabric.moderation.GriefRollbackEngine.Mode.parse(modeRaw);
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    var res = me.copimine.fabric.moderation.GriefRollbackEngine.executeRollback(
                        mc, null, "web:" + actorName, player, minutes, 0, mode);
                    JsonObject out = new JsonObject();
                    out.addProperty("ok", res.ok());
                    out.addProperty("message", res.summary());
                    out.addProperty("restoredBlocks", res.restoredBlocks());
                    out.addProperty("clearedBlocks", res.clearedBlocks());
                    out.addProperty("restoredContainers", res.restoredContainers());
                    out.addProperty("skipped", res.skipped());
                    fut.complete(out);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            JsonObject res = fut.get(6, TimeUnit.SECONDS);
            sendJson(ex, res.get("ok").getAsBoolean() ? 200 : 409, GSON.toJson(res));
        } catch (Throwable ex2) {
            sendJson(ex, 500, errJson("grief_rollback_failed", "Не удалось выполнить откат грифа."));
        } finally {
            ex.close();
        }
    }

    private static void handleAntiCheatLive(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "GET required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    fut.complete(ServerAntiCheat.liveStatusJson(mc));
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            JsonObject payload = fut.get(3, TimeUnit.SECONDS);
            sendJson(ex, 200, GSON.toJson(payload));
        } catch (Throwable ex2) {
            sendJson(ex, 500, errJson("live_ac_failed", "Не удалось получить живое состояние античита."));
        } finally {
            ex.close();
        }
    }

    private static void handleAntiCheatRecheck(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "POST required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            JsonObject req = readJson(ex);
            if (req == null || !req.has("uuid") || !req.get("uuid").isJsonPrimitive()) {
                sendJson(ex, 400, errJson("invalid_uuid", "UUID required"));
                return;
            }
            final UUID targetUuid;
            try {
                targetUuid = UUID.fromString(req.get("uuid").getAsString().trim());
            } catch (IllegalArgumentException e) {
                sendJson(ex, 400, errJson("invalid_uuid", "Invalid UUID"));
                return;
            }
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    JsonObject out = new JsonObject();
                    ServerPlayer sp = mc.getPlayerList().getPlayer(targetUuid);
                    if (sp == null) {
                        out.addProperty("ok", false);
                        out.addProperty("status", 404);
                        out.addProperty("code", "player_offline");
                        out.addProperty("message", "Игрок сейчас не в сети.");
                    } else {
                        boolean sent = ServerAntiCheat.triggerLiveRecheck(mc, sp);
                        out.addProperty("ok", sent);
                        out.addProperty("status", sent ? 200 : 409);
                        out.addProperty("code", sent ? "recheck_sent" : "recheck_busy");
                        out.addProperty("message", sent ? "Запрос живой перепроверки отправлен." : "Проверка уже выполняется или сессия не аттестована.");
                        out.addProperty("playerName", sp.getGameProfile().name());
                    }
                    fut.complete(out);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            JsonObject res = fut.get(3, TimeUnit.SECONDS);
            int status = res.has("status") ? res.get("status").getAsInt() : 200;
            res.remove("status");
            sendJson(ex, status, GSON.toJson(res));
        } catch (Throwable ex2) {
            sendJson(ex, 500, errJson("recheck_failed", "Не удалось инициировать перепроверку."));
        } finally {
            ex.close();
        }
    }

    private static void handleAntiCheatLiveEnforce(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "POST required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            JsonObject req = readJson(ex);
            if (req == null || !req.has("playerUuid") || !req.get("playerUuid").isJsonPrimitive()) {
                sendJson(ex, 400, errJson("invalid_uuid", "playerUuid required"));
                return;
            }
            final UUID targetUuid;
            try {
                targetUuid = UUID.fromString(req.get("playerUuid").getAsString().trim());
            } catch (IllegalArgumentException e) {
                sendJson(ex, 400, errJson("invalid_uuid", "Invalid playerUuid"));
                return;
            }
            String pName = req.has("playerName") && req.get("playerName").isJsonPrimitive() ? req.get("playerName").getAsString().trim() : "";
            String code = req.has("code") && req.get("code").isJsonPrimitive() ? req.get("code").getAsString().trim() : "LAUNCHER_SEVERE_CHEAT";
            String reason = req.has("reason") && req.get("reason").isJsonPrimitive() ? req.get("reason").getAsString().trim() : "";
            String detail = req.has("detail") && req.get("detail").isJsonPrimitive() ? req.get("detail").getAsString().trim() : "";
            String lver = req.has("launcherVersion") && req.get("launcherVersion").isJsonPrimitive() ? req.get("launcherVersion").getAsString().trim() : "";
            if (reason.length() > 240) reason = reason.substring(0, 240);
            if (detail.length() > 240) detail = detail.substring(0, 240);
            final String fName = pName, fCode = code, fReason = reason, fDetail = detail, fVer = lver;
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    fut.complete(ServerAntiCheat.enforceLauncherViolation(mc, targetUuid, fName, fCode, fReason, fDetail, fVer));
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            JsonObject res = fut.get(3, TimeUnit.SECONDS);
            sendJson(ex, res.has("ok") && res.get("ok").getAsBoolean() ? 200 : 500, GSON.toJson(res));
        } catch (Throwable ex2) {
            sendJson(ex, 500, errJson("enforce_failed", "Не удалось применить решение античита."));
        } finally {
            ex.close();
        }
    }

    private static void handleWatchlist(HttpExchange ex) throws IOException {
        if (!authorized(ex)) {sendJson(ex,401,errJson("unauthorized","Unauthorized"));return;}
        if (!"/internal/admin/anticheat-watchlist".equals(ex.getRequestURI().getPath())){
            sendJson(ex,404,errJson("not_found","Not found"));return;
        }
        WatchlistStore w=ServerAntiCheat.watchlist();
        if(w==null||!w.available()){sendJson(ex,503,errJson("watchlist_unavailable","Watchlist unavailable"));return;}
        long now=System.currentTimeMillis();
        try {
            if ("GET".equals(ex.getRequestMethod())) {
                String query=ex.getRequestURI().getRawQuery();
                if(query==null||query.isEmpty()){sendJson(ex,200,GSON.toJson(w.list(now)));return;}
                if(!query.matches("uuid=[0-9a-fA-F-]{36}"))throw new IllegalArgumentException("Invalid UUID");
                UUID id=UUID.fromString(query.substring(5));
                sendJson(ex,200,GSON.toJson(w.dossier(id,now)));return;
            }
            if ("POST".equals(ex.getRequestMethod())) {
                JsonObject body=readJson(ex);
                if(body==null||!body.keySet().equals(Set.of("uuid","revision"))||
                     !body.get("uuid").isJsonPrimitive()||!body.get("revision").isJsonPrimitive())
                    throw new IllegalArgumentException("Invalid body");
                UUID id=UUID.fromString(body.get("uuid").getAsString());long revision=body.get("revision").getAsLong();
                if(revision<1)throw new IllegalArgumentException("Invalid revision");
                if(SupremeAdmins.isSupremeUuid(id)){sendJson(ex,403,errJson("protected_target","Protected owner observation"));return;}
                if(!w.clear(id,revision,now)){sendJson(ex,409,errJson("watchlist_changed","Watchlist changed or is inactive"));return;}
                sendJson(ex,200,GSON.toJson(w.dossier(id,now)));return;
            }
            sendJson(ex,405,errJson("method_not_allowed","GET or POST required"));
        } catch(IllegalArgumentException|IllegalStateException|UnsupportedOperationException e){
            sendJson(ex,400,errJson("invalid_request","Invalid request"));
        }
    }

    private static void handleTelemetry(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "GET required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    JsonObject out = new JsonObject();
                    out.addProperty("ok", true);
                    double mspt = mc.getAverageTickTimeNanos() / 1_000_000.0;
                    if (!Double.isFinite(mspt) || mspt < 0.0) mspt = 0.0;
                    double tps = mspt <= 50.0 ? 20.0 : Math.max(0.0, 1000.0 / mspt);
                    out.addProperty("tps", Math.round(tps * 100.0) / 100.0);
                    out.addProperty("mspt", Math.round(mspt * 100.0) / 100.0);
                    var players = mc.getPlayerList().getPlayers();
                    out.addProperty("playersOnline", players.size());
                    out.addProperty("maxPlayers", mc.getMaxPlayers());
                    JsonArray roster = new JsonArray();
                    for (ServerPlayer p : players) {
                        JsonObject row = new JsonObject();
                        row.addProperty("name", p.getGameProfile().name());
                        row.addProperty("uuid", p.getUUID().toString());
                        row.addProperty("hp", Math.round(p.getHealth() * 10.0) / 10.0);
                        row.addProperty("ping", p.connection == null ? 0 : p.connection.latency());
                        row.addProperty("mode", p.gameMode.getGameModeForPlayer().getName());
                        row.addProperty("dim", p.level().dimension().identifier().getPath());
                        row.addProperty("x", p.getBlockX());
                        row.addProperty("y", p.getBlockY());
                        row.addProperty("z", p.getBlockZ());
                        roster.add(row);
                    }
                    out.add("roster", roster);

                    Runtime rt = Runtime.getRuntime();
                    out.addProperty("heapUsedMb", (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024));
                    out.addProperty("heapMaxMb", rt.maxMemory() / (1024 * 1024));

                    int chunks = 0;
                    int entities = 0;
                    for (ServerLevel lvl : mc.getAllLevels()) {
                        chunks += lvl.getChunkSource().getLoadedChunksCount();
                        for (var ignoredEnt : lvl.getAllEntities()) entities++;
                    }
                    out.addProperty("chunksLoaded", chunks);
                    out.addProperty("entitiesLoaded", entities);

                    String evPhase = "IDLE";
                    int evWave = 0;
                    try {
                        RiftService rift = RiftService.get();
                        if (rift != null) {
                            evPhase = rift.phase() != null ? rift.phase().name() : "IDLE";
                            evWave = rift.wave();
                        }
                    } catch (Throwable ignored) {
                    }
                    out.addProperty("eventPhase", evPhase);
                    out.addProperty("eventWave", evWave);

                    int activeStills = 0;
                    try {
                        BrewLabModule lab = BrewLabModule.instance();
                        if (lab != null) activeStills = lab.activeStillCount();
                    } catch (Throwable ignored) {
                    }
                    out.addProperty("activeStills", activeStills);
                    out.addProperty("uptimeSeconds", Math.max(0L, (System.currentTimeMillis() - STARTED_MS) / 1000L));
                    fut.complete(out);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            JsonObject payload = fut.get(3, TimeUnit.SECONDS);
            sendJson(ex, 200, GSON.toJson(payload));
        } catch (Throwable ex2) {
            sendJson(ex, 500, errJson("telemetry_failed", "Не удалось собрать телеметрию сервера."));
        } finally {
            ex.close();
        }
    }

    /** Narrow, read-only operation; never pass user strings to a Minecraft console source. */
    private static void handleTyped(HttpExchange ex)throws IOException{
        try{
            if(!"POST".equals(ex.getRequestMethod())){sendJson(ex,405,errJson("method","POST required"));return;}
            if(!authorized(ex)){sendJson(ex,401,errJson("unauthorized","Unauthorized"));return;}
            var req=readJson(ex);var mc=mcServer;
            if(req==null){sendJson(ex,400,errJson("input","Invalid JSON"));return;}
            if(mc==null){sendJson(ex,503,errJson("offline","Server offline"));return;}
            long due=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
            var fut=new CompletableFuture<me.copimine.fabric.admin.AdminBridgeOps.Reply>();
            mc.execute(()->{try{
                if(System.nanoTime()>due){fut.complete(new me.copimine.fabric.admin.AdminBridgeOps.Reply(503,new JsonObject()));return;}
                fut.complete(me.copimine.fabric.admin.AdminBridgeOps.handle(mc,req));
            }catch(RuntimeException e){fut.completeExceptionally(e);}});
            var r=fut.get(3,TimeUnit.SECONDS);sendJson(ex,r.status(),GSON.toJson(r.body()));
        }catch(Exception e){sendJson(ex,503,errJson("unavailable","Состояние операции не подтверждено."));}
        finally{ex.close();}
    }

    private static void handleCommand(HttpExchange ex) throws IOException {
        try {
            if(!"POST".equals(ex.getRequestMethod())){sendJson(ex,405,errJson("method_not_allowed","POST required"));return;}
            if(!authorized(ex)){sendJson(ex,401,errJson("unauthorized","Unauthorized"));return;}
            var req=readJson(ex);
            if(req==null || !req.has("command") || !req.get("command").isJsonPrimitive() || !req.get("command").getAsJsonPrimitive().isString()){
                sendJson(ex,400,errJson("invalid_command","Expected list")); return;
            }
            if(!"list".equals(req.get("command").getAsString())){sendJson(ex,403,errJson("command_forbidden","No such operation"));return;}
            MinecraftServer mc=mcServer;
            if(mc==null){sendJson(ex,503,errJson("server_unavailable","Not ready"));return;}
            var f=new CompletableFuture<JsonObject>();
            mc.execute(()->{try{
                JsonObject out=new JsonObject(); out.addProperty("ok",true);out.addProperty("command","list");
                var names=mc.getPlayerList().getPlayers().stream().map(p->p.getGameProfile().name()).toList();
                out.addProperty("onlinePlayers",names.size()); JsonArray lines=new JsonArray(); lines.add(String.join(", ",names));out.add("output",lines);f.complete(out);
            } catch(RuntimeException e){f.completeExceptionally(e);}});
            sendJson(ex,200,GSON.toJson(f.get(3,TimeUnit.SECONDS)));
        } catch(Exception e){sendJson(ex,503,errJson("bridge_unavailable","Bridge unavailable"));}
        finally{ex.close();}
    }

    private static void handleFetch(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "POST required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            JsonObject req = readJson(ex);
            if (req == null) {
                sendJson(ex, 400, errJson("invalid_body", "Invalid JSON body"));
                return;
            }
            String code = req.has("appealCode") && !req.get("appealCode").isJsonNull()
                ? req.get("appealCode").getAsString().trim().toUpperCase(Locale.ROOT) : "";
            UUID owner;
            try {owner=UUID.fromString(req.get("playerUuid").getAsString());}
            catch(RuntimeException e){sendJson(ex,400,errJson("invalid_player","Linked UUID required"));return;}
            boolean diag=req.has("consentTransferData") && req.get("consentTransferData").isJsonPrimitive()
                && req.get("consentTransferData").getAsJsonPrimitive().isBoolean() && req.get("consentTransferData").getAsBoolean();
            if (!CODE_RE.matcher(code).matches()) {
                sendJson(ex, 400, errJson("invalid_code", "Неверный формат кода апелляции (ожидается CM-AC-XXXXXX)."));
                return;
            }
            Path file = AppealDossier.appealsDir(mc).resolve(code + ".json").normalize();
            if (!file.startsWith(AppealDossier.appealsDir(mc).normalize()) || !Files.isRegularFile(file)) {
                sendJson(ex, 404, errJson("appeal_not_found", "Досье автобана с таким кодом на сервере не найдено."));
                return;
            }
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            JsonObject dossier = JsonParser.parseString(raw).getAsJsonObject();
            if(!dossier.has("playerUuid") || !owner.toString().equalsIgnoreCase(dossier.get("playerUuid").getAsString())
                || !dossier.has("appealCode") || !code.equals(dossier.get("appealCode").getAsString())) {
                sendJson(ex,404,errJson("appeal_not_found","Incident not found")); return;
            }
            JsonObject resp=new JsonObject(); resp.addProperty("ok",true);resp.addProperty("schemaVersion",2);
            resp.addProperty("scope",diag?"diagnostics":"incident");resp.add("dossier",AppealView.project(dossier,diag));
            sendJson(ex, 200, GSON.toJson(resp));
        } catch (Throwable ex2) {
            sendJson(ex, 500, errJson("internal_error", "Internal error"));
        } finally {
            ex.close();
        }
    }

    private static void handlePardon(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "POST required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            JsonObject req = readJson(ex);
            if (req == null) {
                sendJson(ex, 400, errJson("invalid_body", "Invalid JSON body"));
                return;
            }
            String playerName = req.has("playerName") && !req.get("playerName").isJsonNull()
                ? req.get("playerName").getAsString().trim() : "";
            String playerUuidStr = req.has("playerUuid") && !req.get("playerUuid").isJsonNull()
                ? req.get("playerUuid").getAsString().trim() : "";
            if (!NAME_RE.matcher(playerName).matches()) {
                sendJson(ex, 400, errJson("invalid_player", "Некорректный ник игрока."));
                return;
            }
            final UUID targetUuid;
            final String incident = req.has("appealCode") ? req.get("appealCode").getAsString() : "";
            try {targetUuid=UUID.fromString(playerUuidStr);}catch(RuntimeException e){sendJson(ex,400,errJson("invalid_player","Linked UUID required"));return;}
            if(!CODE_RE.matcher(incident).matches()){sendJson(ex,400,errJson("invalid_code","Incident required"));return;}
            var record=AppealDossier.appealsDir(mc).resolve(incident+".json");
            if(!Files.isRegularFile(record)){sendJson(ex,404,errJson("appeal_not_found","Incident not found"));return;}
            var incidentData=JsonParser.parseString(Files.readString(record,StandardCharsets.UTF_8)).getAsJsonObject();
            if(!targetUuid.toString().equalsIgnoreCase(incidentData.get("playerUuid").getAsString())){sendJson(ex,404,errJson("appeal_not_found","Incident not found"));return;}
            CompletableFuture<Boolean> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    boolean removed = false;
                    var bans = mc.getPlayerList().getBans();
                    for (var entry : List.copyOf(bans.getEntries())) {
                        NameAndId u = entry.getUser();
                        if (u == null) continue;
                        if (targetUuid.equals(u.id())) {
                            if(!"CopiMine-AntiCheat".equals(entry.getSource()) || !entry.getReason().endsWith(incident+"]")){
                                fut.completeExceptionally(new IllegalStateException("ban_changed"));return;
                            }
                            bans.remove(u); removed=true;
                        }
                    }
                    ServerAntiCheat.clearPlayerOnPardon(targetUuid);
                    fut.complete(removed);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            boolean removed;
            try { removed = fut.get(3, TimeUnit.SECONDS); }
            catch(java.util.concurrent.ExecutionException error) {
                if(error.getCause() instanceof IllegalStateException &&
                   "ban_changed".equals(error.getCause().getMessage())){
                    sendJson(ex,409,errJson("ban_changed","The active ban belongs to another incident.")); return;
                }
                throw error;
            }
            JsonObject resp = new JsonObject();
            resp.addProperty("ok", true);
            resp.addProperty("pardoned", true);
            resp.addProperty("wasBanned", removed);
            sendJson(ex, 200, GSON.toJson(resp));
        } catch (Throwable ex2) {
            sendJson(ex, 500, errJson("pardon_failed", "Не удалось снять бан на игровом сервере."));
        } finally {
            ex.close();
        }
    }

    // ==================== R128 ZERO-LOAD LIVE WORLD / INVENTORIES & ITEM GRANT ====================

    private static volatile long livePosCacheAt;
    private static volatile String livePosCacheJson;
    private static volatile long liveInvCacheAt;
    private static volatile String liveInvCacheJson;
    private static final long LIVE_CACHE_TTL_MS = 2000L;

    private static void handleLiveWorld(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "GET required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            String q = ex.getRequestURI().getRawQuery();
            boolean includeItems = q != null && (q.contains("includeItems=1") || q.contains("includeItems=true"));
            boolean force = q != null && (q.contains("fresh=1") || q.contains("fresh=true"));
            long now = System.currentTimeMillis();
            if (!force) {
                if (includeItems && liveInvCacheJson != null && (now - liveInvCacheAt) < LIVE_CACHE_TTL_MS) {
                    sendJson(ex, 200, liveInvCacheJson);
                    return;
                }
                if (!includeItems && livePosCacheJson != null && (now - livePosCacheAt) < LIVE_CACHE_TTL_MS) {
                    sendJson(ex, 200, livePosCacheJson);
                    return;
                }
            }
            CompletableFuture<String> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    String json = snapshotLiveWorldJson(mc, includeItems);
                    long ts = System.currentTimeMillis();
                    if (includeItems) {
                        liveInvCacheJson = json;
                        liveInvCacheAt = ts;
                    } else {
                        livePosCacheJson = json;
                        livePosCacheAt = ts;
                    }
                    fut.complete(json);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            sendJson(ex, 200, fut.get(3, TimeUnit.SECONDS));
        } catch (Throwable t) {
            sendJson(ex, 503, errJson("live_world_unavailable", "Live snapshot unavailable"));
        } finally {
            ex.close();
        }
    }

    private record TrailPoint(String dim, double x, double y, double z, long atMs) {}
    private static final java.util.Map<UUID, java.util.ArrayDeque<TrailPoint>> TRAILS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int MAX_TRAIL_POINTS = 40;
    private static final long TRAIL_TTL_MS = 12L * 60L * 1000L;

    private static java.util.List<TrailPoint> recordAndGetTrail(UUID uid, String dim, double x, double y, double z, long nowMs) {
        var q = TRAILS.computeIfAbsent(uid, k -> new java.util.ArrayDeque<>(MAX_TRAIL_POINTS));
        synchronized (q) {
            while (!q.isEmpty() && (nowMs - q.peekFirst().atMs()) > TRAIL_TTL_MS) q.pollFirst();
            TrailPoint last = q.peekLast();
            if (last != null && !last.dim().equals(dim)) {
                q.clear();
                last = null;
            }
            if (last == null || Math.hypot(x - last.x(), z - last.z()) >= 1.5 || Math.abs(y - last.y()) >= 2.0) {
                if (q.size() >= MAX_TRAIL_POINTS) q.pollFirst();
                q.addLast(new TrailPoint(dim, x, y, z, nowMs));
            }
            return new java.util.ArrayList<>(q);
        }
    }

    public static String snapshotLiveWorldJson(MinecraftServer mc, boolean includeItems) {
        long nowMs = System.currentTimeMillis();
        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.addProperty("release", "R130");
        out.addProperty("capturedAtMs", nowMs);
        double mspt = mc.getAverageTickTimeNanos() / 1_000_000.0;
        double tps = mspt <= 0.0 ? 20.0 : Math.min(20.0, 1000.0 / Math.max(50.0, mspt));
        out.addProperty("tps", Math.round(tps * 100.0) / 100.0);
        out.addProperty("mspt", Math.round(mspt * 100.0) / 100.0);

        Set<UUID> onlineNow = new java.util.HashSet<>();
        JsonArray arr = new JsonArray();
        for (ServerPlayer sp : mc.getPlayerList().getPlayers()) {
            onlineNow.add(sp.getUUID());
            JsonObject p = new JsonObject();
            p.addProperty("uuid", sp.getUUID().toString());
            p.addProperty("name", sp.getGameProfile().name());
            String rawDim = sp.level().dimension().identifier().toString();
            String shortDim = switch (rawDim) {
                case "minecraft:overworld" -> "overworld";
                case "minecraft:the_nether" -> "nether";
                case "minecraft:the_end" -> "end";
                default -> rawDim.replace("minecraft:", "");
            };
            double px = Math.round(sp.getX() * 10.0) / 10.0;
            double py = Math.round(sp.getY() * 10.0) / 10.0;
            double pz = Math.round(sp.getZ() * 10.0) / 10.0;
            p.addProperty("dim", shortDim);
            p.addProperty("dimId", rawDim);
            p.addProperty("x", px);
            p.addProperty("y", py);
            p.addProperty("z", pz);
            p.addProperty("yaw", Math.round(sp.getYRot() * 10.0) / 10.0);
            p.addProperty("pitch", Math.round(sp.getXRot() * 10.0) / 10.0);
            p.addProperty("hp", Math.round(sp.getHealth() * 10.0) / 10.0);
            p.addProperty("maxHp", Math.round(sp.getMaxHealth() * 10.0) / 10.0);
            p.addProperty("food", sp.getFoodData().getFoodLevel());
            p.addProperty("gamemode", sp.gameMode.getGameModeForPlayer().getName());
            p.addProperty("ping", sp.connection != null ? sp.connection.latency() : 0);
            p.addProperty("authenticated", me.copimine.fabric.auth.AuthModule.isAuthenticated(sp));
            p.addProperty("vanished", me.copimine.fabric.admin.AdminHubServer.isVanished(sp.getUUID()));
            p.addProperty("frozen", me.copimine.fabric.admin.AdminHubServer.isFrozen(sp.getUUID()));

            // Live narcotic trip & resonance telemetry (for Admin Map hovercard + Live Inventories!)
            JsonObject tripInfo = me.copimine.fabric.narcotics.NarcoticsAdminApi.playerTripJson(mc, sp);
            p.addProperty("tripActive", tripInfo.get("activeTrip").getAsBoolean());
            p.addProperty("tripMode", tripInfo.get("tripMode").getAsString());
            p.addProperty("tripName", tripInfo.get("tripName").getAsString());
            p.addProperty("tripRemainingSec", tripInfo.get("remainingSec").getAsInt());
            p.addProperty("tripGrade", tripInfo.get("grade").getAsInt());
            p.addProperty("resonanceLoad", tripInfo.get("resonanceLoad").getAsInt());
            p.addProperty("resonanceStage", tripInfo.get("resonanceStage").getAsInt());

            // In-memory movement trail (for BlueMap admin LineMarkers!)
            JsonArray trailArr = new JsonArray();
            for (TrailPoint tp : recordAndGetTrail(sp.getUUID(), shortDim, px, py, pz, nowMs)) {
                JsonObject pt = new JsonObject();
                pt.addProperty("x", tp.x());
                pt.addProperty("y", tp.y());
                pt.addProperty("z", tp.z());
                pt.addProperty("t", tp.atMs());
                trailArr.add(pt);
            }
            p.add("trail", trailArr);

            var held = sp.getMainHandItem();
            if (!held.isEmpty()) {
                p.addProperty("heldItem", itemIdOf(held));
                p.addProperty("heldName", held.getHoverName().getString());
            } else {
                p.addProperty("heldItem", "");
                p.addProperty("heldName", "");
            }

            int invUsed = 0;
            var inv = sp.getInventory();
            int invSize = inv.getContainerSize();
            JsonArray invArr = includeItems ? new JsonArray() : null;
            for (int slot = 0; slot < invSize; slot++) {
                var st = inv.getItem(slot);
                if (st.isEmpty()) continue;
                invUsed++;
                if (invArr != null) invArr.add(serializeSlot(slot, st));
            }
            int ecUsed = 0;
            var ec = sp.getEnderChestInventory();
            int ecSize = ec.getContainerSize();
            JsonArray ecArr = includeItems ? new JsonArray() : null;
            for (int slot = 0; slot < ecSize; slot++) {
                var st = ec.getItem(slot);
                if (st.isEmpty()) continue;
                ecUsed++;
                if (ecArr != null) ecArr.add(serializeSlot(slot, st));
            }
            p.addProperty("invUsed", invUsed);
            p.addProperty("ecUsed", ecUsed);
            if (includeItems) {
                p.add("inventory", invArr);
                p.add("ender", ecArr);
            }
            arr.add(p);
        }
        // Prune disconnected players' stale trails
        TRAILS.keySet().removeIf(u -> !onlineNow.contains(u));
        out.addProperty("onlineCount", arr.size());
        out.add("players", arr);
        return GSON.toJson(out);
    }

    private static String itemIdOf(net.minecraft.world.item.ItemStack st) {
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem());
        return id == null ? "minecraft:air" : id.toString();
    }

    private static JsonObject serializeSlot(int slot, net.minecraft.world.item.ItemStack st) {
        JsonObject row = new JsonObject();
        row.addProperty("slot", slot);
        String regId = itemIdOf(st);
        row.addProperty("id", regId);
        if (regId.startsWith("copimine:artifact_")) {
            row.addProperty("customId", regId.substring("copimine:artifact_".length()));
        } else if (regId.startsWith("copimine:")) {
            row.addProperty("customId", regId.substring("copimine:".length()));
        }
        row.addProperty("name", st.getHoverName().getString());
        row.addProperty("qty", st.getCount());
        if (st.isDamageableItem() && st.getMaxDamage() > 0) {
            row.addProperty("damage", st.getDamageValue());
            row.addProperty("maxDamage", st.getMaxDamage());
        }
        return row;
    }

    private static void handleAdminItemCatalog(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "GET required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            JsonArray items = new JsonArray();
            for (var e : me.copimine.fabric.artifacts.Artifacts.ITEMS.entrySet()) {
                JsonObject row = new JsonObject();
                row.addProperty("id", e.getKey());
                row.addProperty("name", e.getValue().label());
                row.addProperty("category", "Артефакт");
                row.addProperty("custom", true);
                items.add(row);
            }
            for (var e : me.copimine.fabric.narcotics.NarcoticsModule.ITEMS.entrySet()) {
                JsonObject row = new JsonObject();
                row.addProperty("id", "copimine:narcotic_" + e.getKey());
                row.addProperty("name", me.copimine.fabric.narcotics.NarcoticsModule.nameOf(e.getKey()));
                row.addProperty("category", "Варка");
                row.addProperty("custom", true);
                items.add(row);
            }
            out.add("items", items);
            sendJson(ex, 200, GSON.toJson(out));
        } catch (Throwable t) {
            sendJson(ex, 500, errJson("catalog_error", "Failed to build item catalog"));
        } finally {
            ex.close();
        }
    }

    private static void handleAdminItemGrant(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "POST required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            JsonObject req = readJson(ex);
            if (req == null) {
                sendJson(ex, 400, errJson("invalid_body", "Invalid JSON body"));
                return;
            }
            String uuidStr = req.has("playerUuid") && !req.get("playerUuid").isJsonNull() ? req.get("playerUuid").getAsString().trim() : "";
            String playerName = req.has("playerName") && !req.get("playerName").isJsonNull() ? req.get("playerName").getAsString().trim() : "";
            String itemId = req.has("itemId") && !req.get("itemId").isJsonNull() ? req.get("itemId").getAsString().trim() : "";
            int qty = req.has("qty") && req.get("qty").isJsonPrimitive() ? req.get("qty").getAsInt() : 1;
            int quality = req.has("quality") && req.get("quality").isJsonPrimitive() ? req.get("quality").getAsInt() : 100;
            String mode = req.has("deliveryMode") && !req.get("deliveryMode").isJsonNull() ? req.get("deliveryMode").getAsString().trim() : "lavka";
            String offlineFallback = req.has("offlineFallback") && !req.get("offlineFallback").isJsonNull() ? req.get("offlineFallback").getAsString().trim() : "auto_on_join";
            String actor = req.has("actor") && !req.get("actor").isJsonNull() ? req.get("actor").getAsString().trim() : "web-admin";
            String reason = req.has("reason") && !req.get("reason").isJsonNull() ? req.get("reason").getAsString().trim() : "";

            UUID targetUuid;
            try { targetUuid = UUID.fromString(uuidStr); }
            catch (IllegalArgumentException e) { sendJson(ex, 400, errJson("invalid_uuid", "Нужен корректный UUID игрока.")); return; }
            if (itemId.isEmpty() || itemId.length() > 100 || !itemId.matches("[A-Za-z0-9_:-]+")) {
                sendJson(ex, 400, errJson("invalid_item", "Некорректный ID предмета."));
                return;
            }

            CompletableFuture<java.util.Map<String, Object>> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    fut.complete(me.copimine.fabric.economy.EconomyModule.adminGrantItem(
                        mc, targetUuid, playerName, itemId, qty, quality, mode, offlineFallback, actor, reason
                    ));
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            var res = fut.get(6, TimeUnit.SECONDS);
            boolean ok = Boolean.TRUE.equals(res.get("ok"));
            // Invalidate live inventory cache if we just granted directly into inventory
            if (ok && Boolean.TRUE.equals(res.get("deliveredNow"))) {
                liveInvCacheAt = 0L;
            }
            sendJson(ex, ok ? 200 : 400, GSON.toJson(res));
        } catch (Throwable t) {
            sendJson(ex, 500, errJson("grant_failed", "Ошибка выдачи предмета на игровом сервере."));
        } finally {
            ex.close();
        }
    }

    private static void handleNarcoticsStatus(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "GET required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            String q = ex.getRequestURI().getRawQuery();
            String uuidStr = "";
            if (q != null) {
                for (String part : q.split("&")) {
                    int eq = part.indexOf('=');
                    if (eq > 0 && "uuid".equals(part.substring(0, eq))) {
                        uuidStr = java.net.URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8).trim();
                    }
                }
            }
            final UUID targetUuid;
            if (!uuidStr.isEmpty()) {
                try { targetUuid = UUID.fromString(uuidStr); }
                catch (IllegalArgumentException e) { sendJson(ex, 400, errJson("invalid_uuid", "Invalid UUID")); return; }
            } else {
                targetUuid = null;
            }
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    JsonObject out = new JsonObject();
                    out.addProperty("ok", true);
                    ServerPlayer sp = targetUuid == null ? null : mc.getPlayerList().getPlayer(targetUuid);
                    out.add("status", me.copimine.fabric.narcotics.NarcoticsAdminApi.playerTripJson(mc, sp));
                    out.add("catalog", me.copimine.fabric.narcotics.NarcoticsAdminApi.catalogJson());
                    fut.complete(out);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            sendJson(ex, 200, GSON.toJson(fut.get(4, TimeUnit.SECONDS)));
        } catch (Throwable t) {
            sendJson(ex, 500, errJson("narcotics_status_failed", "Не удалось получить статус эликсиров."));
        } finally {
            ex.close();
        }
    }

    private static void handleNarcoticsApply(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "POST required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            JsonObject req = readJson(ex);
            if (req == null) { sendJson(ex, 400, errJson("invalid_body", "Invalid JSON")); return; }
            String uuidStr = req.has("playerUuid") && !req.get("playerUuid").isJsonNull() ? req.get("playerUuid").getAsString().trim() : "";
            String drugId = req.has("drugId") && !req.get("drugId").isJsonNull() ? req.get("drugId").getAsString().trim() : "";
            int durationSec = req.has("durationSec") && req.get("durationSec").isJsonPrimitive() ? req.get("durationSec").getAsInt() : 0;
            int quality = req.has("quality") && req.get("quality").isJsonPrimitive() ? req.get("quality").getAsInt() : 100;
            UUID targetUuid;
            try { targetUuid = UUID.fromString(uuidStr); }
            catch (IllegalArgumentException e) { sendJson(ex, 400, errJson("invalid_uuid", "Нужен корректный UUID игрока.")); return; }
            if (drugId.isEmpty() || drugId.length() > 64) {
                sendJson(ex, 400, errJson("invalid_drug", "Укажите эликсир."));
                return;
            }
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    JsonObject out = new JsonObject();
                    ServerPlayer sp = mc.getPlayerList().getPlayer(targetUuid);
                    if (sp == null || !sp.isAlive()) {
                        out.addProperty("ok", false);
                        out.addProperty("status", 404);
                        out.addProperty("message", "Игрок сейчас оффлайн — наложить эффект можно только онлайн.");
                    } else {
                        String msg = me.copimine.fabric.narcotics.NarcoticsAdminApi.applyTrip(mc, sp, drugId, durationSec, quality);
                        if (msg == null) {
                            out.addProperty("ok", false);
                            out.addProperty("status", 400);
                            out.addProperty("message", "Неизвестное вещество: " + drugId);
                        } else {
                            livePosCacheAt = 0L;
                            liveInvCacheAt = 0L;
                            out.addProperty("ok", true);
                            out.addProperty("status", 200);
                            out.addProperty("message", msg);
                            out.add("trip", me.copimine.fabric.narcotics.NarcoticsAdminApi.playerTripJson(mc, sp));
                        }
                    }
                    fut.complete(out);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            JsonObject res = fut.get(4, TimeUnit.SECONDS);
            int code = res.has("status") ? res.get("status").getAsInt() : 200;
            res.remove("status");
            sendJson(ex, code, GSON.toJson(res));
        } catch (Throwable t) {
            sendJson(ex, 500, errJson("narcotics_apply_failed", "Не удалось наложить эффект."));
        } finally {
            ex.close();
        }
    }

    private static void handleNarcoticsClear(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "POST required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            JsonObject req = readJson(ex);
            if (req == null) { sendJson(ex, 400, errJson("invalid_body", "Invalid JSON")); return; }
            String uuidStr = req.has("playerUuid") && !req.get("playerUuid").isJsonNull() ? req.get("playerUuid").getAsString().trim() : "";
            boolean fullDetox = req.has("fullDetox") && req.get("fullDetox").isJsonPrimitive() && req.get("fullDetox").getAsBoolean();
            UUID targetUuid;
            try { targetUuid = UUID.fromString(uuidStr); }
            catch (IllegalArgumentException e) { sendJson(ex, 400, errJson("invalid_uuid", "Нужен корректный UUID игрока.")); return; }
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    JsonObject out = new JsonObject();
                    ServerPlayer sp = mc.getPlayerList().getPlayer(targetUuid);
                    if (sp == null) {
                        out.addProperty("ok", false);
                        out.addProperty("status", 404);
                        out.addProperty("message", "Игрок сейчас не в сети.");
                    } else {
                        String msg = me.copimine.fabric.narcotics.NarcoticsAdminApi.clearTrip(mc, sp, fullDetox);
                        livePosCacheAt = 0L;
                        liveInvCacheAt = 0L;
                        out.addProperty("ok", true);
                        out.addProperty("status", 200);
                        out.addProperty("message", msg);
                        out.add("trip", me.copimine.fabric.narcotics.NarcoticsAdminApi.playerTripJson(mc, sp));
                    }
                    fut.complete(out);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            JsonObject res = fut.get(4, TimeUnit.SECONDS);
            int code = res.has("status") ? res.get("status").getAsInt() : 200;
            res.remove("status");
            sendJson(ex, code, GSON.toJson(res));
        } catch (Throwable t) {
            sendJson(ex, 500, errJson("narcotics_clear_failed", "Не удалось снять эффекты."));
        } finally {
            ex.close();
        }
    }

    // ==================== R130 LIVE INVENTORY SLOT EDIT, NARCOTICS ACTIVE/DETOX-ALL & LIVE ALERTS ====================

    private static void handleInventorySlotEdit(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "POST required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            JsonObject req = readJson(ex);
            if (req == null) { sendJson(ex, 400, errJson("invalid_body", "Invalid JSON")); return; }
            String uuidStr = req.has("playerUuid") && !req.get("playerUuid").isJsonNull() ? req.get("playerUuid").getAsString().trim() : "";
            String container = req.has("container") && !req.get("container").isJsonNull() ? req.get("container").getAsString().trim().toLowerCase(Locale.ROOT) : "inventory";
            int slot = req.has("slot") && req.get("slot").isJsonPrimitive() ? req.get("slot").getAsInt() : -1;
            String action = req.has("action") && !req.get("action").isJsonNull() ? req.get("action").getAsString().trim().toLowerCase(Locale.ROOT) : "clear";
            int qty = req.has("qty") && req.get("qty").isJsonPrimitive() ? req.get("qty").getAsInt() : 1;

            UUID targetUuid;
            try { targetUuid = UUID.fromString(uuidStr); }
            catch (IllegalArgumentException e) { sendJson(ex, 400, errJson("invalid_uuid", "Нужен корректный UUID игрока.")); return; }
            if (!"inventory".equals(container) && !"ender".equals(container)) {
                sendJson(ex, 400, errJson("invalid_container", "Контейнер должен быть inventory или ender."));
                return;
            }
            if (!"clear".equals(action) && !"set_qty".equals(action)) {
                sendJson(ex, 400, errJson("invalid_action", "Действие должно быть clear или set_qty."));
                return;
            }
            int maxSlot = "ender".equals(container) ? 26 : 40;
            if (slot < 0 || slot > maxSlot) {
                sendJson(ex, 400, errJson("invalid_slot", "Некорректный индекс слота (0.." + maxSlot + ")."));
                return;
            }

            final String fContainer = container, fAction = action;
            final int fSlot = slot, fQty = qty;
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    JsonObject out = new JsonObject();
                    ServerPlayer sp = mc.getPlayerList().getPlayer(targetUuid);
                    if (sp == null) {
                        out.addProperty("ok", false);
                        out.addProperty("status", 404);
                        out.addProperty("message", "Игрок сейчас оффлайн — слот можно изменить только онлайн.");
                        fut.complete(out);
                        return;
                    }
                    net.minecraft.world.Container inv = "ender".equals(fContainer) ? sp.getEnderChestInventory() : sp.getInventory();
                    if (fSlot < 0 || fSlot >= inv.getContainerSize()) {
                        out.addProperty("ok", false);
                        out.addProperty("status", 400);
                        out.addProperty("message", "Слот вне диапазона контейнера.");
                        fut.complete(out);
                        return;
                    }
                    var prev = inv.getItem(fSlot).copy();
                    if (prev.isEmpty()) {
                        out.addProperty("ok", false);
                        out.addProperty("status", 409);
                        out.addProperty("message", "Выбранный слот уже пуст.");
                        fut.complete(out);
                        return;
                    }
                    String prevId = itemIdOf(prev);
                    String prevName = prev.getHoverName().getString();
                    int prevQty = prev.getCount();
                    int newQty;
                    if ("clear".equals(fAction) || fQty <= 0) {
                        inv.setItem(fSlot, net.minecraft.world.item.ItemStack.EMPTY);
                        newQty = 0;
                    } else {
                        int clamped = Math.clamp(fQty, 1, Math.max(1, prev.getMaxStackSize()));
                        var updated = prev.copy();
                        updated.setCount(clamped);
                        inv.setItem(fSlot, updated);
                        newQty = clamped;
                    }
                    inv.setChanged();
                    sp.inventoryMenu.broadcastChanges();
                    if (sp.containerMenu != sp.inventoryMenu) sp.containerMenu.broadcastChanges();
                    liveInvCacheAt = 0L;
                    livePosCacheAt = 0L;

                    out.addProperty("ok", true);
                    out.addProperty("status", 200);
                    out.addProperty("container", fContainer);
                    out.addProperty("slot", fSlot);
                    out.addProperty("previousItem", prevId);
                    out.addProperty("previousName", prevName);
                    out.addProperty("previousQty", prevQty);
                    out.addProperty("newQty", newQty);
                    out.addProperty("message", newQty == 0
                        ? ("Удалено из слота #" + fSlot + " (" + ("ender".equals(fContainer) ? "Эндер" : "Инвентарь") + "): " + prevName + " ×" + prevQty)
                        : ("Изменено количество в слоте #" + fSlot + ": " + prevName + " " + prevQty + " → " + newQty));
                    fut.complete(out);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            JsonObject res = fut.get(4, TimeUnit.SECONDS);
            int code = res.has("status") ? res.get("status").getAsInt() : 200;
            res.remove("status");
            sendJson(ex, code, GSON.toJson(res));
        } catch (Throwable t) {
            sendJson(ex, 500, errJson("slot_edit_failed", "Не удалось изменить слот инвентаря."));
        } finally {
            ex.close();
        }
    }

    private static void handleNarcoticsActive(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "GET required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    JsonObject out = new JsonObject();
                    out.addProperty("ok", true);
                    out.addProperty("release", "R130");
                    out.addProperty("onlineCount", mc.getPlayerList().getPlayers().size());
                    JsonArray active = me.copimine.fabric.narcotics.NarcoticsAdminApi.activeTripsJson(mc);
                    out.addProperty("activeCount", active.size());
                    out.add("active", active);
                    out.add("catalog", me.copimine.fabric.narcotics.NarcoticsAdminApi.catalogJson());
                    fut.complete(out);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            sendJson(ex, 200, GSON.toJson(fut.get(4, TimeUnit.SECONDS)));
        } catch (Throwable t) {
            sendJson(ex, 500, errJson("narcotics_active_failed", "Не удалось загрузить активные эффекты."));
        } finally {
            ex.close();
        }
    }

    private static void handleNarcoticsClearAll(HttpExchange ex) throws IOException {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "POST required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            JsonObject req = readJson(ex);
            boolean fullDetox = req != null && req.has("fullDetox") && req.get("fullDetox").isJsonPrimitive() && req.get("fullDetox").getAsBoolean();
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    JsonObject res = me.copimine.fabric.narcotics.NarcoticsAdminApi.clearAllOnline(mc, fullDetox);
                    livePosCacheAt = 0L;
                    liveInvCacheAt = 0L;
                    fut.complete(res);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            sendJson(ex, 200, GSON.toJson(fut.get(4, TimeUnit.SECONDS)));
        } catch (Throwable t) {
            sendJson(ex, 500, errJson("narcotics_clear_all_failed", "Не удалось выполнить общий детокс."));
        } finally {
            ex.close();
        }
    }

    private static void handleAlertsLive(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errJson("method_not_allowed", "GET required"));
                return;
            }
            if (!authorized(ex)) {
                sendJson(ex, 401, errJson("unauthorized", "Unauthorized"));
                return;
            }
            MinecraftServer mc = mcServer;
            if (mc == null) {
                sendJson(ex, 503, errJson("server_unavailable", "Server not ready"));
                return;
            }
            CompletableFuture<JsonObject> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    JsonObject out = new JsonObject();
                    out.addProperty("ok", true);
                    out.addProperty("release", "R130");
                    out.addProperty("capturedAtMs", System.currentTimeMillis());

                    JsonObject acLive = ServerAntiCheat.liveStatusJson(mc);
                    JsonObject grim = GrimLiveFeed.toJson();
                    JsonArray grief = me.copimine.fabric.moderation.GriefRollbackEngine.recentAlertsJson(60, 20);
                    JsonArray trips = me.copimine.fabric.narcotics.NarcoticsAdminApi.activeTripsJson(mc);

                    JsonArray highRisk = new JsonArray();
                    if (acLive.has("players") && acLive.get("players").isJsonArray()) {
                        for (var el : acLive.getAsJsonArray("players")) {
                            if (!el.isJsonObject()) continue;
                            JsonObject row = el.getAsJsonObject();
                            int risk = row.has("riskScore") ? row.get("riskScore").getAsInt() : 0;
                            boolean watch = row.has("watchlist") && row.get("watchlist").getAsBoolean();
                            int g5 = row.has("grimRecent5m") ? row.get("grimRecent5m").getAsInt() : 0;
                            if (risk >= 20 || watch || g5 > 0) {
                                highRisk.add(row);
                            }
                        }
                    }

                    JsonObject summary = new JsonObject();
                    int grim5m = grim.has("recent5mCount") ? grim.get("recent5mCount").getAsInt() : 0;
                    int rtGrim = grim.has("realtimeCount5m") ? grim.get("realtimeCount5m").getAsInt() : 0;
                    int wlCount = acLive.has("watchlistActive") ? acLive.get("watchlistActive").getAsInt() : 0;
                    summary.addProperty("grim5m", grim5m);
                    summary.addProperty("realtimeGrimCount", rtGrim);
                    summary.addProperty("suppressedFp", GrimCompatBridge.suppressedCount());
                    summary.addProperty("grimHooked", GrimCompatBridge.isHooked());
                    summary.addProperty("watchlistCount", wlCount);
                    summary.addProperty("highRiskCount", highRisk.size());
                    summary.addProperty("griefBurstCount", grief.size());
                    summary.addProperty("activeTripCount", trips.size());
                    summary.addProperty("totalAlerts", rtGrim + highRisk.size() + grief.size());

                    out.add("summary", summary);
                    out.add("grim", grim);
                    out.add("highRiskPlayers", highRisk);
                    out.add("recentIncidents", acLive.has("recentIncidents") ? acLive.get("recentIncidents") : new JsonArray());
                    out.add("griefAlerts", grief);
                    out.add("activeTrips", trips);
                    fut.complete(out);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            sendJson(ex, 200, GSON.toJson(fut.get(4, TimeUnit.SECONDS)));
        } catch (Throwable t) {
            sendJson(ex, 500, errJson("alerts_live_failed", "Не удалось собрать живые алерты сервера."));
        } finally {
            ex.close();
        }
    }
}
