package me.copimine.fabric.platform;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.election.CivicSiteRoutes;
import me.copimine.fabric.election.ElectionModule;
import me.copimine.fabric.economy.EconomyModule;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.skins.SiteSkins;
import me.copimine.fabric.world.WorldModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.Container;

/** Versioned, typed loopback API for the existing CopiMine site. It has no RCON, command dispatcher or bank balance endpoint. */
public final class NativeSiteModule implements DedicatedServerModInitializer {
    private static final Gson JSON = new Gson();
    private static final String ROOT = "/api/v1/site";
    private static final String CIVIC_ROOT = "/api/v1/civic";
    private static final String LINK_ALPHABET = "[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}";
    private static final Set<String> ACTIONS = Set.of("heal", "feed", "kick");
    private record Result(int status, Object body) {}
    private record Receipt(String operation, UUID player, String reason, Result result, long expires) {}
    private final Map<String, Receipt> receipts = new LinkedHashMap<>();
    private final Map<UUID, Long> nextLink = new HashMap<>();
    private volatile Map<String, Object> status = Map.of();
    private volatile boolean accepting;
    private static final int MAX_PENDING = 8;
    private final Semaphore pending = new Semaphore(MAX_PENDING);
    private long lastTime;
    private int lastTick;
    private HttpServer http;
    private ExecutorService workers;
    private SiteSkins skins;

    @Override public void onInitializeServer() {
        String secret = System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
        if (secret == null || secret.length() < 32 || !secret.matches("[A-Za-z0-9._~+/-]{32,160}")) return;
        byte[] bearer = ("Bearer " + secret).getBytes(StandardCharsets.UTF_8);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try {
                int port = Integer.parseInt(System.getenv().getOrDefault("COPIMINE_SITE_BRIDGE_PORT", "25845"));
                http = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 16);
                workers = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(8),
                        Thread.ofPlatform().daemon().name("CopiMine-NativeSite-", 0).factory());
                skins = new SiteSkins();
                http.setExecutor(workers);
                http.createContext(ROOT, exchange -> handle(exchange, server, bearer));
                http.createContext(CIVIC_ROOT, exchange -> handleCivic(exchange, server, bearer));
                snapshot(server);
                accepting = true;
                http.start();
                System.out.println("COPIMINE_SITE_BRIDGE_READY port=" + http.getAddress().getPort());
            } catch (IOException | RuntimeException e) {
                close();
                System.err.println("CopiMine Site bridge unavailable: " + e.getClass().getSimpleName());
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!accepting) return;
            skins.tick(server);
            int tick = server.getTickCount();
            if (tick % 20 == 0) snapshot(server);
            if (tick % 200 == 0) {
                long now = System.nanoTime();
                receipts.values().removeIf(receipt -> now >= receipt.expires());
                nextLink.values().removeIf(until -> now >= until);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> close());
    }

    private void close() {
        accepting = false;
        if (http != null) http.stop(0);
        if (workers != null) workers.shutdownNow();
        if (skins != null) skins.close();
        status = Map.of();
    }

    private void snapshot(MinecraftServer server) {
        long now = System.nanoTime();
        int tick = server.getTickCount();
        int online = server.getPlayerList().getPlayerCount();
        Double tps = online == 0 || lastTime == 0 || tick <= lastTick ? null
            : Math.min(20.0, (tick - lastTick) * 1_000_000_000.0 / Math.max(1L, now - lastTime));
        lastTick = tick;
        lastTime = now;
        List<Map<String,Object>> levels = new ArrayList<>();
        server.getAllLevels().forEach(level -> levels.add(Map.of(
                "name", level.dimension().identifier().getPath(),
                "dimension", level.dimension().identifier().toString(),
                "loadedChunks", level.getChunkSource().getLoadedChunksCount())));
        var authenticated = server.getPlayerList().getPlayers().stream()
            .filter(NativeSiteModule::ready).limit(200)
            .map(p -> Map.of("name", p.getGameProfile().name(), "uuid", p.getUUID().toString())).toList();
        var out = new LinkedHashMap<String,Object>();
        out.put("version", server.getServerVersion());
        out.put("platform", "Fabric");
        out.put("build", FabricLoader.getInstance().getModContainer("copimine_rift")
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse(""));
        out.put("players", online);
        out.put("maxPlayers", server.getPlayerList().getMaxPlayers());
        out.put("onlinePlayers", authenticated);
        out.put("mspt", online == 0 ? null : server.getCurrentSmoothedTickTime());
        out.put("tps", tps);
        out.put("worlds", levels);
        out.put("bank", EconomyModule.ready());
        out.put("servicePoints", ServiceLayoutModule.snapshot());
        out.put("authRequired", AuthModule.required());
        out.put("map", MapModule.available());
        out.put("gameSkinSync", skins.available());
        out.put("skinIntervalSeconds", SiteSkins.INTERVAL_SECONDS);
        out.put("event", Map.of("active", RiftService.get().active(), "wave", RiftService.get().wave(),
                "phase", RiftService.get().phase().name()));
        out.put("access", Map.of("nether", WorldModule.netherOpen(), "end", WorldModule.endOpen(), "border", WorldModule.radius()));
        out.put("actions", ACTIONS.stream().sorted().toList());
        out.put("inventoryView", true);
        status = Collections.unmodifiableMap(out);
    }

    private void handleCivic(HttpExchange exchange, MinecraftServer server, byte[] token) throws IOException {
        try {
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            if (auth == null || !MessageDigest.isEqual(token, auth.getBytes(StandardCharsets.UTF_8))) {
                send(exchange, err(401, "unauthenticated")); return;
            }
            String path = exchange.getRequestURI().getPath();
            String rawQuery = exchange.getRequestURI().getRawQuery();
            String method = exchange.getRequestMethod();
            if (!CivicSiteRoutes.ownsCivic(path)) {
                send(exchange, err(404, "unsupported_action")); return;
            }
            JsonObject payload = new JsonObject();
            if ("POST".equals(method) || "PUT".equals(method)) {
                String type = exchange.getRequestHeaders().getFirst("Content-Type");
                if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("application/json")) {
                    send(exchange, err(400, "invalid_body")); return;
                }
                var input = exchange.getRequestBody().readNBytes(65537);
                if (input.length > 65536) { send(exchange, err(413, "invalid_body")); return; }
                if (input.length > 0) {
                    payload = JsonParser.parseString(new String(input, StandardCharsets.UTF_8)).getAsJsonObject();
                }
            } else if (!"GET".equals(method) && !"DELETE".equals(method)) {
                send(exchange, err(405, "method_not_allowed")); return;
            }
            if (!accepting || !pending.tryAcquire()) { send(exchange, err(503, "site_bridge_busy")); return; }
            try {
                final JsonObject bodyFinal = payload;
                var response = new CompletableFuture<Result>();
                long expires = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1100);
                server.execute(() -> {
                    if (response.isDone() || !accepting || System.nanoTime() >= expires) {
                        response.complete(err(503, "site_bridge_busy")); return;
                    }
                    try {
                        response.complete(election(CivicSiteRoutes.handleCivic(server, method, path, rawQuery, bodyFinal)));
                    } catch (IllegalArgumentException e) {
                        response.complete(err(400, "invalid_body"));
                    } catch (RuntimeException e) {
                        response.complete(err(503, "site_bridge_unavailable"));
                    }
                });
                try { send(exchange, response.get(1500, TimeUnit.MILLISECONDS)); }
                catch (TimeoutException e) {
                    response.cancel(false);
                    send(exchange, err(503, "site_bridge_busy"));
                } catch (ExecutionException e) {
                    send(exchange, err(503, "site_bridge_unavailable"));
                } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
            } finally { pending.release(); }
        } catch (JsonParseException | IllegalStateException | IllegalArgumentException e) {
            send(exchange, err(400, "invalid_body"));
        } finally { exchange.close(); }
    }

    private void handle(HttpExchange exchange, MinecraftServer server, byte[] token) throws IOException {
        try {
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            if (auth == null || !MessageDigest.isEqual(token, auth.getBytes(StandardCharsets.UTF_8))) {
                send(exchange, err(401, "unauthenticated")); return;
            }
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            if (path.equals(ROOT + "/status") && method.equals("GET")) {
                send(exchange, status.isEmpty() ? err(503, "site_bridge_unavailable") : ok(status)); return;
            }
            if (method.equals("GET") && CivicSiteRoutes.ownsRead(path)) {
                send(exchange, election(CivicSiteRoutes.read())); return;
            }
            if (!method.equals("POST") ||
                    (!Set.of(ROOT + "/link", ROOT + "/inventory", ROOT + "/action").contains(path) && !CivicSiteRoutes.ownsWrite(path))) {
                send(exchange, err(404, "unsupported_action")); return;
            }
            String type = exchange.getRequestHeaders().getFirst("Content-Type");
            if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("application/json")) {
                send(exchange, err(400, "invalid_body")); return;
            }
            var input = exchange.getRequestBody().readNBytes(4097);
            if (input.length > 4096) { send(exchange, err(413, "invalid_body")); return; }
            var payload = JsonParser.parseString(new String(input, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!accepting || !pending.tryAcquire()) { send(exchange, err(503, "site_bridge_busy")); return; }
            try {
                var response = new CompletableFuture<Result>();
                long expires = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1100);
                server.execute(() -> {
                    if (response.isDone() || !accepting || System.nanoTime() >= expires) {
                        response.complete(err(503, "site_bridge_busy")); return;
                    }
                    try {
                        Result value = switch (path) {
                            case ROOT + "/link" -> link(server, payload);
                            case ROOT + "/inventory" -> inventory(server, payload);
                            case ROOT + "/action" -> action(server, payload);
                            default -> CivicSiteRoutes.ownsWrite(path)
                                    ? election(CivicSiteRoutes.write(server,path,payload)) : err(404, "unsupported_action");
                        };
                        response.complete(value);
                    } catch (IllegalArgumentException e) {
                        response.complete(err(400, "invalid_body"));
                    } catch (RuntimeException e) {
                        response.complete(err(503, "site_bridge_unavailable"));
                    }
                });
                try { send(exchange, response.get(1500, TimeUnit.MILLISECONDS)); }
                catch (TimeoutException e) {
                    response.cancel(false);
                    send(exchange, err(503, "site_bridge_busy"));
                } catch (ExecutionException e) {
                    send(exchange, err(503, "site_bridge_unavailable"));
                } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
            } finally { pending.release(); }
        } catch (JsonParseException | IllegalStateException | IllegalArgumentException e) {
            send(exchange, err(400, "invalid_body"));
        } finally { exchange.close(); }
    }

    private Result link(MinecraftServer server, JsonObject payload) {
        String name = string(payload, "player", 32);
        String code = string(payload, "code", 8);
        if (!name.matches("[A-Za-z0-9_]{1,32}") || !code.matches(LINK_ALPHABET))
            return err(400, "invalid_player");
        ServerPlayer target = server.getPlayerList().getPlayerByName(name);
        if (!ready(target) || !AuthModule.required()) return err(409, "player_not_authenticated");
        var id = target.getUUID();
        long now = System.nanoTime();
        if (nextLink.getOrDefault(id, Long.MIN_VALUE) > now) return err(429, "link_rate");
        nextLink.put(id, now + TimeUnit.SECONDS.toNanos(15));
        target.sendSystemMessage(Component.literal("Код привязки CopiMine: " + code + ". Действует 5 минут. Никому не передавайте."));
        return ok(Map.of("name", target.getGameProfile().name(), "uuid", id.toString()));
    }

    private static boolean ready(ServerPlayer p) {
        return p != null && p.connection != null && !p.hasDisconnected() && AuthModule.isAuthenticated(p);
    }

    private static ServerPlayer target(MinecraftServer server, JsonObject payload) {
        if (payload.has("uuid")) return server.getPlayerList().getPlayer(UUID.fromString(string(payload,"uuid",36)));
        String name = string(payload,"player",32);
        if (!name.matches("[A-Za-z0-9_]{1,32}")) throw new IllegalArgumentException();
        return server.getPlayerList().getPlayerByName(name);
    }

    private static Result inventory(MinecraftServer server, JsonObject payload) {
        var p = target(server, payload);
        if (!ready(p)) return err(409, "player_offline");
        if (p.permissions().hasPermission(Permissions.COMMANDS_MODERATOR)) return err(403, "operator_protected");
        List<Map<String,Object>> worn = new ArrayList<>();
        for (var slot : net.minecraft.world.entity.EquipmentSlot.values()) {
            var stack = p.getItemBySlot(slot);
            if (!stack.isEmpty()) worn.add(Map.of("slot", slot.getName(), "itemId", BuiltInRegistries.ITEM
                    .getKey(stack.getItem()).toString(), "count", stack.getCount(), "name", stack.getHoverName().getString()));
        }
        return ok(Map.of("uuid", p.getUUID().toString(), "name", p.getGameProfile().name(),
                "version", "", "readOnly", true, "updatedAt", System.currentTimeMillis(),
                "inventory", slots(p.getInventory()), "ender", slots(p.getEnderChestInventory()), "equipment", worn));
    }

    private static List<Map<String,Object>> slots(Container value) {
        List<Map<String,Object>> out = new ArrayList<>();
        for (int i = 0; i < value.getContainerSize(); i++) {
            var stack = value.getItem(i);
            if (stack.isEmpty()) continue;
            out.add(Map.of("slot", i, "itemId", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                    "count", stack.getCount(), "name", stack.getHoverName().getString()));
        }
        return out;
    }

    private Result action(MinecraftServer server, JsonObject payload) {
        String operation = string(payload, "operation", 24);
        if (!ACTIONS.contains(operation)) return err(404, "unsupported_action");
        String key = string(payload, "key", 96);
        if (!key.matches("[A-Za-z0-9.:_-]{8,96}")) return err(400, "invalid_body");
        String reason = string(payload, "reason", 500);
        if (reason.isBlank() || reason.codePoints().anyMatch(Character::isISOControl))
            return err(400, "invalid_body");
        var p = target(server, payload);
        UUID id = p == null && payload.has("uuid") ? UUID.fromString(string(payload,"uuid",36))
            : (p == null ? null : p.getUUID());
        var old = receipts.get(key);
        if (old != null && System.nanoTime() < old.expires()) {
            return old.operation().equals(operation) && old.player().equals(id) && old.reason().equals(reason)
                ? old.result() : err(409, "idempotency_conflict");
        }
        if (!ready(p)) return err(409, "player_offline");
        if (p.permissions().hasPermission(Permissions.COMMANDS_MODERATOR)) return err(403, "operator_protected");
        if (!p.isAlive()) return err(409, "player_inactive");
        if (receipts.size() >= 512) return err(503, "site_bridge_busy");
        switch (operation) {
            case "heal" -> p.setHealth(p.getMaxHealth());
            case "feed" -> { p.getFoodData().setFoodLevel(20); p.getFoodData().setSaturation(20); }
            case "kick" -> p.connection.disconnect(Component.literal("Отключён администрацией CopiMine. Причина: " + reason));
            default -> throw new IllegalArgumentException();
        }
        var result = ok(Map.of("uuid", p.getUUID().toString(), "operation", operation, "message", "Игровой сервер подтвердил действие."));
        receipts.put(key, new Receipt(operation, id, reason, result, System.nanoTime() + TimeUnit.MINUTES.toNanos(5)));
        return result;
    }

    private static String string(JsonObject body, String key, int max) {
        var value = body.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException();
        String text = value.getAsString().strip();
        if (text.isEmpty() || text.length() > max) throw new IllegalArgumentException();
        return text;
    }

    private static Result election(ElectionModule.BridgeReply value) {
        return value.status() == 200 ? ok(value.data()) : err(value.status(), value.code());
    }
    private static Result ok(Object data) { return new Result(200, Map.of("ok", true, "data", data)); }
    private static Result err(int status, String code) { return new Result(status, Map.of("ok", false, "code", code)); }
    private static void send(HttpExchange exchange, Result result) throws IOException {
        byte[] body = JSON.toJson(result.body()).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(result.status(), body.length);
        exchange.getResponseBody().write(body);
    }
}
