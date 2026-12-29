package me.copimine.fabric.event;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * Full-arena non-attenuated looping soundtrack coordinator for End Rift waves & composer boss phases.
 * Replaces the legacy 16-block spatial ServerLevel.playSound(...) with per-player MusicFrame sync
 * covering the entire R=58 vault + late-joiners/respawners + clean stop when leaving the arena.
 */
public final class EventMusicServer {
    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static final Map<UUID, String> PLAYER_TRACK = new ConcurrentHashMap<>();
    private static volatile String activePath = "";
    private static volatile long activeGen = 0L;
    private static volatile long activeStartedMs = 0L;
    private static volatile boolean manualOverride = false;
    private static volatile int tickCounter = 0;

    private EventMusicServer() {}

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.getPlayer() != null) {
                PLAYER_TRACK.remove(handler.getPlayer().getUUID());
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            PLAYER_TRACK.clear();
            activePath = "";
            activeGen = 0L;
            manualOverride = false;
        });
        ServerTickEvents.END_SERVER_TICK.register(EventMusicServer::onTick);
    }

    /** Hooked from RiftService.playMusic(SoundEvent) via Bind106. */
    public static void onPlayMusic(RiftService service, SoundEvent event) {
        if (service == null || event == null) return;
        manualOverride = false;
        Identifier loc = event.location();
        if (loc == null) return;
        String path = loc.getPath();
        long gen = service.bossGeneration();
        if (gen <= 0L && service.state() != null) gen = service.state().generation;
        if (gen <= 0L) gen = System.currentTimeMillis();
        activePath = path;
        activeGen = gen;
        activeStartedMs = System.currentTimeMillis();
        syncAll(service, true);
    }

    /** Replaces the legacy 16-block spatial ServerLevel.playSound(...) inside RiftService.playMusic. */
    public static void suppressLegacyPlay(ServerLevel level, net.minecraft.world.entity.Entity except,
                                          double x, double y, double z, SoundEvent sound,
                                          SoundSource source, float volume, float pitch) {
        // Handled cleanly per-player with non-attenuated looping & crossfade by EventMusicServer/EventMusicClient.
    }

    /** Overload matching Player-typed playSound descriptor if emitted by javac/MC mappings. */
    public static void suppressLegacyPlay(ServerLevel level, net.minecraft.world.entity.player.Player except,
                                          double x, double y, double z, SoundEvent sound,
                                          SoundSource source, float volume, float pitch) {
        // Handled cleanly per-player with non-attenuated looping & crossfade by EventMusicServer/EventMusicClient.
    }

    /** Hooked from RiftService.stopMusic() via Bind106. */
    public static void onStopMusic(RiftService service) {
        if (manualOverride) return;
        stopNow(service == null ? null : service.bossWorld() != null ? service.bossWorld().getServer() : null);
    }

    public static void forceTrack(MinecraftServer server, String path) {
        if (server == null) return;
        if (path == null || path.isBlank()) {
            manualOverride = false;
            stopNow(server);
            return;
        }
        manualOverride = true;
        activePath = path;
        activeGen = System.currentTimeMillis();
        var frame = new EventMusicWire.MusicFrame(activePath, activeGen, true, 1.0f);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            sendFrame(p, frame);
            PLAYER_TRACK.put(p.getUUID(), activePath);
        }
    }

    public static void stopNow(MinecraftServer server) {
        String prev = activePath;
        activePath = "";
        activeGen = 0L;
        if (server == null) {
            PLAYER_TRACK.clear();
            return;
        }
        var stop = new EventMusicWire.MusicFrame("", 0L, false, 0.0f);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (PLAYER_TRACK.remove(p.getUUID()) != null) {
                sendFrame(p, stop);
            }
            if (prev != null && !prev.isEmpty()) {
                try {
                    p.connection.send(new ClientboundStopSoundPacket(
                        Identifier.fromNamespaceAndPath("copimine", prev), SoundSource.MUSIC));
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void onTick(MinecraftServer server) {
        if (++tickCounter % 20 != 0) return;
        RiftService svc = RiftService.get();
        if (manualOverride) {
            if (!activePath.isEmpty()) {
                var frame = new EventMusicWire.MusicFrame(activePath, activeGen, true, 1.0f);
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    String cur = PLAYER_TRACK.get(p.getUUID());
                    if (!activePath.equals(cur)) {
                        sendFrame(p, frame);
                        PLAYER_TRACK.put(p.getUUID(), activePath);
                    }
                }
            }
            return;
        }
        if (svc == null || activePath.isEmpty()) {
            if (!PLAYER_TRACK.isEmpty()) stopNow(server);
            return;
        }
        boolean victoryTail = !svc.active() && activePath.endsWith("victory")
            && (System.currentTimeMillis() - activeStartedMs) <= 120_000L;
        if (!svc.active() && !victoryTail) {
            if (!PLAYER_TRACK.isEmpty()) stopNow(server);
            return;
        }
        syncAll(svc, false);
    }

    private static void syncAll(RiftService svc, boolean forceResend) {
        ServerLevel world = svc.bossWorld();
        ArenaConfig arena = svc.arena();
        if (world == null || arena == null) return;
        MinecraftServer server = world.getServer();
        if (server == null) return;
        double maxR = Math.max(64.0, arena.radius() + 48.0);
        double maxRSq = maxR * maxR;
        String path = activePath;
        long gen = activeGen;
        var playFrame = new EventMusicWire.MusicFrame(path, gen, true, 1.0f);
        var stopFrame = new EventMusicWire.MusicFrame("", 0L, false, 0.0f);

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean inRange = p.level() == world && !p.hasDisconnected()
                && arena.distanceSqr(p.getX(), p.getZ()) <= maxRSq
                && Math.abs(p.getY() - arena.y()) <= 64.0;
            String current = PLAYER_TRACK.get(p.getUUID());
            if (inRange && !path.isEmpty()) {
                if (forceResend || !path.equals(current)) {
                    sendFrame(p, playFrame);
                    PLAYER_TRACK.put(p.getUUID(), path);
                }
            } else if (current != null) {
                sendFrame(p, stopFrame);
                PLAYER_TRACK.remove(p.getUUID());
            }
        }
    }

    private static void sendFrame(ServerPlayer p, EventMusicWire.MusicFrame frame) {
        try {
            if (ServerPlayNetworking.canSend(p, EventMusicWire.MusicFrame.ID)) {
                ServerPlayNetworking.send(p, frame);
            }
        } catch (Throwable ignored) {
        }
    }
}
