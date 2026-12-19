package me.copimine.fabric.skins;

import java.util.*;
import java.util.concurrent.*;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.economy.EconomyModule;
import me.copimine.fabric.economy.SiteSkinRows;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** One bounded off-thread query per online cohort. All audiences and sends are on the game thread. */
public final class SiteSkins implements AutoCloseable {
    public static final int INTERVAL_SECONDS = 5, MAX_PLAYERS = 200;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("CopiMine-SiteSkins").factory());
    private final Map<UUID, SiteSkinPayload> delivered = new HashMap<>();
    private final Set<ServerGamePacketListenerImpl> viewers = new HashSet<>();
    private long nextPoll = System.nanoTime();
    private boolean inFlight;
    private volatile long lastSuccessNanos;
    private volatile boolean closed;

    public boolean available() {
        long last = lastSuccessNanos;
        return EconomyModule.ready() && last != 0
            && System.nanoTime() - last < TimeUnit.SECONDS.toNanos(20);
    }

    private static List<ServerPlayer> logged(MinecraftServer server) {
        return server.getPlayerList().getPlayers().stream()
            .filter(p -> p.connection != null && !p.hasDisconnected() && AuthModule.isAuthenticated(p))
            .limit(MAX_PLAYERS).toList();
    }

    public void tick(MinecraftServer server) {
        if (closed || server.getTickCount() % 20 != 0) return;
        var online = logged(server);
        var retained = online.stream().filter(SiteSkins::readyViewer).map(p -> p.connection).collect(java.util.stream.Collectors.toSet());
        viewers.retainAll(retained);
        var seen = online.stream().map(ServerPlayer::getUUID).collect(java.util.stream.Collectors.toSet());
        delivered.keySet().removeIf(id -> {
            if (seen.contains(id)) return false;
            broadcast(online, new SiteSkinPayload(id, false, new byte[0]));
            return true;
        });
        for (var p : online) {
            if (readyViewer(p) && viewers.add(p.connection))
                for (var skin : delivered.values()) send(p, skin);
        }
        long now = System.nanoTime();
        if (!EconomyModule.ready() || inFlight || now - nextPoll < 0) return;
        inFlight = true;
        nextPoll = now + TimeUnit.SECONDS.toNanos(INTERVAL_SECONDS);
        // Probe the table once even with no users, without querying anybody else's skin.
        var identities = online.stream().map(ServerPlayer::getUUID).toList();
        try {
            worker.execute(() -> {
                Map<UUID, SiteSkinPayload> result;
                try {
                    result = SiteSkinRows.load(identities.isEmpty()
                        ? List.of(new UUID(0L, 0L)) : identities);
                } catch (java.sql.SQLException | RuntimeException e) {
                    result = null;
                }
                var answer = result;
                server.execute(() -> {
                    inFlight = false;
                    if (closed || answer == null) return; // transient database errors never reset live skins
                    lastSuccessNanos = System.nanoTime();
                    var live = logged(server);
                    var current = live.stream().map(ServerPlayer::getUUID).collect(java.util.stream.Collectors.toSet());
                    for (UUID id : identities) if (current.contains(id)) {
                        var old = delivered.get(id);
                        var next = answer.get(id);
                        if (next == null && old != null) {
                            delivered.remove(id);
                            broadcast(live, new SiteSkinPayload(id, false, new byte[0]));
                        } else if (next != null && (old == null || old.slim() != next.slim()
                                || !Arrays.equals(old.png(), next.png()))) {
                            delivered.put(id, next);
                            broadcast(live, next);
                        }
                    }
                });
            });
        } catch (RejectedExecutionException stopped) { inFlight = false; }
    }

    private static void broadcast(List<ServerPlayer> players, SiteSkinPayload skin) {
        for (var viewer : players) send(viewer, skin);
    }
    /** A prelude/login connection must not consume its one cached-roster delivery. */
    private static boolean readyViewer(ServerPlayer p) {
        return p.connection != null && !p.hasDisconnected() && p.connection.hasClientLoaded()
            && ServerPlayNetworking.canSend(p, SiteSkinPayload.ID);
    }
    private static void send(ServerPlayer p, SiteSkinPayload skin) {
        if (readyViewer(p)) ServerPlayNetworking.send(p, skin);
    }
    @Override public void close() {
        closed = true;
        worker.shutdownNow();
        viewers.clear();
        delivered.clear();
    }
}
