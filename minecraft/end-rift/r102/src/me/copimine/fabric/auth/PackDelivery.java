package me.copimine.fabric.auth;

import java.util.*;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** Same transport survives configuration -> play. Up to 2 retries on accepted download failure + immediate auth reprompt. */
public final class PackDelivery {
    private static final Map<Connection, Attempt> sessions = new WeakHashMap<>();

    static final class Attempt {
        boolean accepted, closed;
        int retries;
        int due = -1;

        boolean apply(ServerboundResourcePackPacket.Action action, int now) {
            if (closed) return action == ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED;
            return switch (action) {
                case ACCEPTED -> { accepted = true; yield false; }
                case FAILED_DOWNLOAD -> {
                    if (accepted && retries < 2) {
                        due = now + (retries == 0 ? 40 : 120);
                        yield false;
                    }
                    closed = true;
                    yield true;
                }
                case DOWNLOADED -> false;
                case SUCCESSFULLY_LOADED, INVALID_URL, FAILED_RELOAD, DECLINED, DISCARDED -> {
                    closed = true;
                    yield true;
                }
            };
        }
    }

    public static void response(MinecraftServer server, Connection link, ServerboundResourcePackPacket reply) {
        var info = server.getServerResourcePack().orElse(null);
        if (info == null || !info.id().equals(reply.id())) return;
        var state = sessions.computeIfAbsent(link, k -> new Attempt());
        if (!state.closed || reply.action() == ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED) {
            System.out.println("COPIMINE_PACK status=" + reply.action() + " retries=" + state.retries);
        }
        boolean finished = state.apply(reply.action(), server.getTickCount());
        if (finished) {
            AuthModule.reprompt(server, link);
        }
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 0 || sessions.isEmpty()) return;
        for (var entry : List.copyOf(sessions.entrySet())) {
            var state = entry.getValue();
            if (state.closed || state.due < 0 || state.due > server.getTickCount()) continue;
            var link = entry.getKey();
            if (link == null || !link.isConnected() || !(link.getPacketListener() instanceof ServerGamePacketListenerImpl player)) continue;
            state.due = -1;
            state.retries++;
            if (state.retries >= 2) state.closed = true;
            server.getServerResourcePack().ifPresent(info -> {
                System.out.println("COPIMINE_PACK retry=" + state.retries);
                if (player.player != null) {
                    player.player.sendSystemMessage(Component.literal("§eПовторная загрузка ресурспака CopiMine…"));
                }
                player.send(new ClientboundResourcePackPushPacket(info.id(), info.url(), info.hash(), info.isRequired(), Optional.ofNullable(info.prompt())));
            });
        }
    }
}
