package me.copimine.fabric.platform;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import static me.copimine.fabric.platform.PlayerHubWire.*;

/** Only permits actions for the current authenticated living player; no admin or global dispatch. */
public final class PlayerHubServer implements DedicatedServerModInitializer {
    private static final int LEASE_TICKS = 20 * 90;
    private static final int DELAY_TICKS = 4;
    private record Lease(ServerGamePacketListenerImpl connection, UUID token, int issued, int next) {}
    private final Map<UUID, Lease> leases = new HashMap<>();
    private final Map<UUID, Integer> lastPacket = new HashMap<>();

    @Override public void onInitializeServer() {
        ServerPlayNetworking.registerGlobalReceiver(Request.ID, (request, context) -> receive(context.player(), request));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.player.getUUID();
            leases.computeIfPresent(id, (ignored, lease) -> lease.connection() == handler ? null : lease);
            if (server.getPlayerList().getPlayer(id) == handler.player) lastPacket.remove(id);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            int tick = server.getTickCount();
            if (tick % 80 == 0) {
                leases.values().removeIf(lease -> tick - lease.issued() >= LEASE_TICKS);
                lastPacket.values().removeIf(last -> tick - last >= LEASE_TICKS);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { leases.clear(); lastPacket.clear(); });
    }

    private void receive(ServerPlayer p, Request request) {
        if (!eligible(p) || !ServerPlayNetworking.canSend(p, State.ID)) return;
        int tick = p.level().getServer().getTickCount();
        UUID id = p.getUUID();
        Lease old = leases.get(id);
        Integer last = lastPacket.get(id);
        if (request.operation() == Operation.OPEN) {
            if (last == null || tick - last >= DELAY_TICKS) reply(p, tick, Notice.READY);
            return;
        }
        if (old == null || old.connection() != p.connection || !old.token().equals(request.session())) {
            return;
        }
        if (tick - old.next() < 0) return;
        if (tick - old.issued() >= LEASE_TICKS) { reply(p, tick, Notice.UPDATED); return; }
        // Invalidate before doing anything; a duplicate can never trigger a second effect.
        leases.remove(id);
        int available = flags(p);
        var notice = switch (request.operation()) {
            case SPAWN -> (available & SPAWN) != 0 && PlatformServicesModule.goToSpawn(p) ? Notice.SPAWNED : Notice.UNAVAILABLE;
            case SIT -> (available & SIT) != 0 && SitModule.sit(p) ? Notice.SAT : Notice.UNAVAILABLE;
            case STAND -> (available & STAND) != 0 && SitModule.stand(p) ? Notice.STOOD : Notice.UNAVAILABLE;
            case ECHO -> (available & ECHO) != 0 && RiftService.get().waveSevenReturn(p) == 1 ? Notice.ECHO_STAGED : Notice.UNAVAILABLE;
            case OPEN -> throw new IllegalStateException("Open handled before lease check");
        };
        reply(p, tick, notice);
    }

    private void reply(ServerPlayer p, int tick, Notice notice) {
        if (!eligible(p)) return;
        Lease next = new Lease(p.connection, UUID.randomUUID(), tick, tick + (notice == Notice.READY || notice == Notice.UPDATED ? 0 : DELAY_TICKS));
        leases.put(p.getUUID(), next);
        lastPacket.put(p.getUUID(), tick);
        ServerPlayNetworking.send(p, new State(next.token(), flags(p), notice));
    }

    private static boolean eligible(ServerPlayer p) {
        return p != null && p.isAlive() && !p.hasDisconnected() && !p.isRemoved()
            && p.connection != null && p.connection.hasClientLoaded()
            && p.level().getServer().getPlayerList().getPlayer(p.getUUID()) == p && AuthModule.isAuthenticated(p);
    }

    private static int flags(ServerPlayer p) {
        var rift = RiftService.get();
        boolean inRift = rift.active() && rift.participant(p);
        boolean echoWindow = rift.phase() == EventPhase.WAVE_7 && !p.isSpectator()
            && !"OFFLINE".equals(rift.waveSevenEchoReturnStage(p.getUUID()));
        int flags = MapModule.available() ? MAP_LIVE : 0;
        if (inRift) flags |= ACTIVE_RIFT;
        if (!p.isSpectator() && !inRift && !p.isPassenger() && !p.isSleeping() && PlatformServicesModule.canGoToSpawn(p)) flags |= SPAWN;
        if (SitModule.seated(p)) flags |= STAND;
        else if (!inRift && SitModule.canSit(p)) flags |= SIT;
        if (echoWindow) flags |= ECHO;
        return flags;
    }
}
