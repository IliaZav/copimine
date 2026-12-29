package me.copimine.fabric.platform;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import me.copimine.fabric.anticheat.SupremeAdmins;
import me.copimine.fabric.election.ElectionModule;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Broadcasts live President, online/admin counts, TPS, and MSPT to clients at 1 Hz for CustomTabOverlay. */
public final class TabStatusServer {
    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static long lastWallNanos = 0L;
    private static int ticksSinceSample = 0;
    private static float smoothedTps = 20.0f;

    private TabStatusServer() {}

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer p = handler.getPlayer();
            if (p != null) {
                sendTo(p, snapshot(server));
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ticksSinceSample++;
            if (ticksSinceSample < 20) return;
            long now = System.nanoTime();
            if (lastWallNanos > 0L) {
                double elapsedSec = (now - lastWallNanos) / 1_000_000_000.0;
                if (elapsedSec > 0.05 && elapsedSec < 30.0) {
                    float instTps = (float) Math.min(20.0, ticksSinceSample / elapsedSec);
                    smoothedTps = smoothedTps * 0.65f + instTps * 0.35f;
                }
            }
            lastWallNanos = now;
            ticksSinceSample = 0;
            TabStatusWire.TabStatus status = snapshot(server);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                sendTo(p, status);
            }
        });
    }

    private static void sendTo(ServerPlayer p, TabStatusWire.TabStatus status) {
        try {
            if (ServerPlayNetworking.canSend(p, TabStatusWire.TabStatus.ID)) {
                ServerPlayNetworking.send(p, status);
            }
        } catch (Throwable ignored) {
        }
    }

    private static TabStatusWire.TabStatus snapshot(MinecraftServer server) {
        var players = server.getPlayerList().getPlayers();
        int online = players.size();
        int admins = 0;
        for (ServerPlayer p : players) {
            try {
                if (SupremeAdmins.isSupreme(p) || server.getPlayerList().isOp(p.nameAndId())) {
                    admins++;
                }
            } catch (Throwable ignored) {
            }
        }
        float mspt = (float) (server.getAverageTickTimeNanos() / 1_000_000.0);
        if (!Float.isFinite(mspt) || mspt < 0f) mspt = 0f;
        float tps = Math.clamp(mspt > 50.0f ? Math.min(smoothedTps, 1000.0f / mspt) : smoothedTps, 0.0f, 20.0f);
        String president = queryPresidentName();
        return new TabStatusWire.TabStatus(president, online, admins, tps, mspt);
    }

    private static String queryPresidentName() {
        try {
            ElectionModule.BridgeReply reply = ElectionModule.publicBridge();
            if (reply != null && reply.data() instanceof Map<?, ?> map) {
                Object pres = map.get("presidentName");
                if (pres == null) pres = map.get("president_name");
                if (pres == null) pres = map.get("president");
                if (pres instanceof Map<?, ?> pm) {
                    Object nm = pm.get("name");
                    if (nm instanceof String s && !s.isBlank()) return s.trim();
                } else if (pres instanceof String s && !s.isBlank()) {
                    return s.trim();
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }
}
