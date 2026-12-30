package me.copimine.fabric.auth;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Reload exactly the whitelist snapshot committed by the local identity helper.
 * No commands, credentials, network endpoint, or bypass of ordinary authentication. */
public final class IdentityWhitelistSync implements DedicatedServerModInitializer {
    private static final Logger LOG = Logger.getLogger("copimine.identity.whitelist");
    private static final Path DIR = Path.of("config", "copimine");
    private static final Path REQUEST = DIR.resolve("identity-whitelist-reload.json");
    private static final Path ACK = DIR.resolve("identity-whitelist-ack.json");
    private static final Path READY = DIR.resolve("identity-whitelist-ready");
    private static final Path WHITELIST = Path.of("whitelist.json");
    private static final int MAX_FILE = 2 * 1024 * 1024;
    private String lastNonce = "";
    private ScheduledExecutorService scheduler;
    private final AtomicBoolean pending = new AtomicBoolean();
    private long nextHeartbeat;

    @Override public void onInitializeServer() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            lastNonce = "";
            nextHeartbeat = 0;
            scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "CopiMine identity whitelist notifier"); t.setDaemon(true); return t;
            });
            // The empty server suspends game ticks after 60s. The server executor
            // remains responsible for every actual whitelist operation, even idle.
            scheduler.scheduleWithFixedDelay(() -> {
                if (!pending.compareAndSet(false,true)) return;
                try {
                    server.execute(() -> {
                        try {
                            long now = System.currentTimeMillis();
                            if (now >= nextHeartbeat) { updateReady(); nextHeartbeat = now + 5000; }
                            sync(server);
                        } finally { pending.set(false); }
                    });
                } catch (RuntimeException e) { pending.set(false); }
            },0L,1L,TimeUnit.SECONDS);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (scheduler != null) scheduler.shutdownNow();
            try { Files.deleteIfExists(READY); } catch (Exception ignored) {}
        });
    }

    private static void atomic(Path path, String value) throws Exception {
        Files.createDirectories(path.getParent());
        Path tmp = Files.createTempFile(path.getParent(), ".identity-", ".tmp");
        try {
            Files.writeString(tmp, value, StandardCharsets.UTF_8);
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }

    private static void updateReady() {
        try { atomic(READY, Long.toString(System.currentTimeMillis())); }
        catch (Exception e) { LOG.fine("Identity whitelist heartbeat unavailable: " + e.getClass().getSimpleName()); }
    }

    private static Set<UUID> validatedWhitelist(byte[] raw) {
        JsonArray rows = JsonParser.parseString(new String(raw, StandardCharsets.UTF_8)).getAsJsonArray();
        Set<UUID> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (var entry : rows) {
            JsonObject row = entry.getAsJsonObject();
            String name = row.get("name").getAsString();
            UUID id = UUID.fromString(row.get("uuid").getAsString());
            if (!name.matches("[A-Za-z0-9_]{1,32}") || !ids.add(id) || !names.add(name.toLowerCase(java.util.Locale.ROOT)))
                throw new IllegalArgumentException("Invalid or duplicated whitelist entry");
        }
        return ids;
    }

    private void sync(MinecraftServer server) {
        try {
            if (!Files.isRegularFile(REQUEST) || Files.size(REQUEST) > 1024 || !Files.isRegularFile(WHITELIST)
                    || Files.size(WHITELIST) > MAX_FILE) return;
            JsonObject request = JsonParser.parseString(Files.readString(REQUEST, StandardCharsets.UTF_8)).getAsJsonObject();
            String nonce = request.get("nonce").getAsString();
            String digest = request.get("sha256").getAsString();
            if (!nonce.matches("[0-9a-f]{32}") || !digest.matches("[0-9a-f]{64}") || nonce.equals(lastNonce)) return;
            byte[] raw = Files.readAllBytes(WHITELIST);
            if (raw.length > MAX_FILE || !digest.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw)))) return;
            Set<UUID> ids = validatedWhitelist(raw);
            UUID revoked = request.has("revokedUuid") ? UUID.fromString(request.get("revokedUuid").getAsString()) : null;
            if (revoked != null && ids.contains(revoked)) return;
            // Vanilla rereads the file; only acknowledge the same digest and correct in-memory entries.
            server.getPlayerList().reloadWhiteList();
            if (!digest.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(WHITELIST))))) return;
            Set<UUID> loaded = new HashSet<>();
            for (var entry : server.getPlayerList().getWhiteList().getEntries()) {
                // getKey() is the authoritative NameAndId in this generation.
                loaded.add(entry.getUser().id());
            }
            if (!loaded.equals(ids)) return;
            if (revoked != null) {
                ServerPlayer target = server.getPlayerList().getPlayer(revoked);
                if (target != null && !server.getPlayerList().isWhiteListed(target.nameAndId())) {
                    target.connection.disconnect(Component.literal("Временный доступ истёк. Получите новый пароль на сайте CopiMine."));
                }
            }
            JsonObject ack = new JsonObject(); ack.addProperty("nonce", nonce); ack.addProperty("sha256", digest);
            ack.addProperty("appliedAt", System.currentTimeMillis());
            atomic(ACK, ack.toString()); lastNonce = nonce;
        } catch (Exception e) {
            // No request payload, player names, codes, credentials or hash in logs.
            LOG.fine("Identity whitelist reload not acknowledged: " + e.getClass().getSimpleName());
        }
    }
}
