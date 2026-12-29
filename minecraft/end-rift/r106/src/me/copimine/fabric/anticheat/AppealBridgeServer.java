package me.copimine.fabric.anticheat;

import com.google.gson.Gson;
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
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.NameAndId;

/**
 * Loopback-only authenticated HTTP bridge (127.0.0.1:25849) enabling copimine.ru to:
 *  1) Fetch a player's local anti-cheat appeal dossier ONLY when the player submits
 *     their CM-AC-XXXXXX code with explicit opt-in consent on the website.
 *  2) Pardon (unban) a player live on the running Minecraft server when a Supreme Admin
 *     approves an appeal on the website (no RCON or server restart required).
 *
 * Uses the exact same COPIMINE_SITE_BRIDGE_TOKEN shared between copimine-fabric-test and copimine-site.
 * Inactive (does not bind any socket) when COPIMINE_SITE_BRIDGE_TOKEN is absent.
 */
public final class AppealBridgeServer {
    private static final Pattern CODE_RE = Pattern.compile("^CM-AC-[A-Z0-9]{6}$");
    private static final Pattern NAME_RE = Pattern.compile("^[A-Za-z0-9_]{1,16}$");
    private static final Gson GSON = new Gson();
    private static final int DEFAULT_PORT = 25849;
    private static final int MAX_BODY_BYTES = 16 * 1024;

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
            HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 8);
            http.setExecutor(Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "copimine-ac-appeal-bridge");
                t.setDaemon(true);
                return t;
            }));
            http.createContext("/api/v1/ac/appeal/fetch", AppealBridgeServer::handleFetch);
            http.createContext("/api/v1/ac/appeal/pardon", AppealBridgeServer::handlePardon);
            http.start();
            server = http;
            System.out.println("COPIMINE_AC_APPEAL_BRIDGE_READY host=127.0.0.1 port=" + port);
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
                ? req.get("appealCode").getAsString().trim().toUpperCase(java.util.Locale.ROOT) : "";
            String playerName = req.has("playerName") && !req.get("playerName").isJsonNull()
                ? req.get("playerName").getAsString().trim() : "";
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
            String dossierPlayer = dossier.has("playerName") ? dossier.get("playerName").getAsString() : "";
            if (!playerName.isEmpty() && !dossierPlayer.equalsIgnoreCase(playerName)) {
                sendJson(ex, 403, errJson("player_mismatch", "Код апелляции принадлежит другому игроку."));
                return;
            }
            JsonObject resp = new JsonObject();
            resp.addProperty("ok", true);
            resp.add("dossier", dossier);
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
            UUID parsedUuid = null;
            if (!playerUuidStr.isEmpty()) {
                try {
                    parsedUuid = UUID.fromString(playerUuidStr);
                } catch (IllegalArgumentException ignored) {
                }
            }
            final UUID targetUuid = parsedUuid;
            CompletableFuture<Boolean> fut = new CompletableFuture<>();
            mc.execute(() -> {
                try {
                    boolean removed = false;
                    var bans = mc.getPlayerList().getBans();
                    for (var entry : java.util.List.copyOf(bans.getEntries())) {
                        NameAndId u = entry.getUser();
                        if (u == null) continue;
                        if ((targetUuid != null && targetUuid.equals(u.id()))
                                || (u.name() != null && u.name().equalsIgnoreCase(playerName))) {
                            bans.remove(u);
                            removed = true;
                        }
                    }
                    if (!removed && targetUuid != null) {
                        bans.remove(new NameAndId(targetUuid, playerName));
                    }
                    fut.complete(removed);
                } catch (Throwable t) {
                    fut.completeExceptionally(t);
                }
            });
            boolean removed = fut.get(3, TimeUnit.SECONDS);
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
}
