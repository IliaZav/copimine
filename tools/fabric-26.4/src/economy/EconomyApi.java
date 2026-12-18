package me.copimine.fabric.economy;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;

/**
 * Loopback-only site API for the AR bank and shop. It is intentionally
 * separate from the public map feed and never exposes an unauthenticated write
 * route. The site backend must keep the bearer token server-side.
 */
final class EconomyApi {
    static final String PATH = "/api/v1/economy";
    private static final Gson JSON = new Gson();
    private static EconomyApi INSTANCE;
    private HttpServer server;
    private ExecutorService pool;
    private byte[] token;

    static void start(EconomyModule module) {
        if (INSTANCE != null) return;
        String secret = System.getenv("COPIMINE_ECONOMY_TOKEN");
        if (secret == null || secret.length() < 32) return;
        try {
            var api = new EconomyApi();
            api.token = ("Bearer " + secret).getBytes(StandardCharsets.UTF_8);
            api.server = HttpServer.create(new InetSocketAddress("127.0.0.1",
                    Integer.parseInt(System.getenv().getOrDefault("COPIMINE_ECONOMY_PORT", "25843"))), 8);
            api.pool = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(32),
                    Thread.ofPlatform().daemon().name("Economy-API-", 0).factory());
            api.server.setExecutor(api.pool);
            api.server.createContext(PATH, api::handle);
            api.server.start();
            INSTANCE = api;
            System.out.println("COPIMINE_ECONOMY_API_READY port=" + api.server.getAddress().getPort());
        } catch (Exception e) {
            System.err.println("Economy API unavailable: " + e.getClass().getSimpleName());
        }
    }

    static void close() {
        if (INSTANCE == null) return;
        INSTANCE.server.stop(0);
        INSTANCE.pool.shutdownNow();
        INSTANCE = null;
    }

    private void handle(HttpExchange x) throws IOException {
        try {
            x.getResponseHeaders().set("Cache-Control", "no-store");
            String auth = x.getRequestHeaders().getFirst("Authorization");
            if (auth == null || !MessageDigest.isEqual(token, auth.getBytes(StandardCharsets.UTF_8))) {
                send(x, 401, Map.of("error", "unauthorized"));
                return;
            }
            String path = x.getRequestURI().getPath();
            String expected=path.equals(PATH+"/transfer")?"POST":"GET";
            if(!expected.equals(x.getRequestMethod())){
                x.getResponseHeaders().set("Allow",expected);
                send(x,405,Map.of("error","method not allowed"));return;
            }
            if (path.equals(PATH + "/health")) {
                send(x, 200, Map.of("ok", true, "bank", EconomyModule.ready(), "currency", "AR"));
                return;
            }
            if(!EconomyModule.ready()){
                send(x,503,Map.of("error","bank unavailable"));return;
            }
            if (path.equals(PATH + "/balance")) {
                UUID id = uuidString(query(x).get("uuid"));
                long balance = EconomyModule.balanceOf(id);
                send(x, 200, Map.of("uuid", id.toString(), "balance", balance, "currency", "AR"));
                return;
            }
            if (path.equals(PATH + "/history")) {
                UUID id = uuidString(query(x).get("uuid"));
                int limit = intParam(query(x).get("limit"), 20, 1, 200);
                send(x, 200, Map.of("uuid", id.toString(), "entries", EconomyModule.historyOf(id, limit)));
                return;
            }
            if (path.equals(PATH + "/catalog")) {
                send(x, 200, Map.of("items", ShopModule.catalogJson()));
                return;
            }
            if (path.equals(PATH + "/claims")) {
                UUID id = uuidString(query(x).get("uuid"));
                send(x, 200, Map.of("uuid", id.toString(), "claims", ShopModule.claimsJson(id)));
                return;
            }
            if (path.equals(PATH + "/transfer") && "POST".equals(x.getRequestMethod())) {
                var body = body(x);
                UUID from = uuid(body.get("fromUuid"));
                UUID to = uuid(body.get("toUuid"));
                JsonElement amountValue=body.get("amount");
                if(amountValue==null||!amountValue.isJsonPrimitive()||!amountValue.getAsJsonPrimitive().isNumber()
                    ||!amountValue.getAsString().matches("[1-9][0-9]{0,9}"))
                    throw new IllegalArgumentException("invalid amount");
                long amount=Long.parseLong(amountValue.getAsString());
                JsonElement keyValue=body.get("idempotencyKey");
                if(keyValue==null||!keyValue.isJsonPrimitive()||!keyValue.getAsJsonPrimitive().isString())
                    throw new IllegalArgumentException("invalid idempotency key");
                String key=keyValue.getAsString();
                String fromName = body.has("fromName") ? body.get("fromName").getAsString() : "";
                String toName = body.has("toName") ? body.get("toName").getAsString() : "";
                send(x, 200, EconomyModule.transferApi(from, fromName, to, toName, amount, key));
                return;
            }
            send(x, 404, Map.of("error", "not found"));
        } catch (IllegalArgumentException | JsonParseException e) {
            send(x, 400, Map.of("error", e.getMessage() == null ? "bad request" : e.getMessage()));
        } catch (SQLException e) {
            String state=e.getSQLState();
            if("CM001".equals(state)||"CM002".equals(state)||"CM003".equals(state))
                send(x,409,Map.of("error",e.getMessage()));
            else send(x,503,Map.of("error","bank unavailable or account not active"));
        } catch (Exception e) {
            send(x, 500, Map.of("error", "internal error"));
        } finally {
            x.close();
        }
    }

    private static UUID uuid(JsonElement e) {
        if (e == null || !e.isJsonPrimitive()) throw new IllegalArgumentException("uuid required");
        return UUID.fromString(e.getAsString());
    }

    private static UUID uuidString(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("uuid required");
        return UUID.fromString(value);
    }

    private static Map<String, String> query(HttpExchange x) {
        var out = new LinkedHashMap<String, String>();
        String raw = x.getRequestURI().getRawQuery();
        if (raw == null) return out;
        for (String part : raw.split("&")) {
            int i = part.indexOf('=');
            if (i <= 0) continue;
            out.put(URLDecoder.decode(part.substring(0, i), StandardCharsets.UTF_8),
                    URLDecoder.decode(part.substring(i + 1), StandardCharsets.UTF_8));
        }
        return out;
    }

    private static JsonObject body(HttpExchange x) throws IOException {
        String type = x.getRequestHeaders().getFirst("Content-Type");
        if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("application/json"))
            throw new IllegalArgumentException("application/json required");
        byte[] bytes = x.getRequestBody().readNBytes(16385);
        if (bytes.length > 16384) throw new IllegalArgumentException("body too large");
        return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static int intParam(String value, int fallback, int min, int max) {
        if (value == null) return fallback;
        int n = Integer.parseInt(value);
        return Math.max(min, Math.min(max, n));
    }

    private static void send(HttpExchange x, int status, Object value) throws IOException {
        byte[] bytes = JSON.toJson(value).getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        x.sendResponseHeaders(status, bytes.length);
        x.getResponseBody().write(bytes);
    }
}