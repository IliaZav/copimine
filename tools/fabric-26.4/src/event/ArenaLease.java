package me.copimine.fabric.event;

import java.util.ArrayList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/** Server thread only. No permanent /forceload entries and no blocking chunk reads. */
public final class ArenaLease implements AutoCloseable {
    private static final TicketType TYPE = new TicketType(TicketType.NO_TIMEOUT,
        TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_KEEP_DIMENSION_ACTIVE);
    public static void register() {
        Registry.register(BuiltInRegistries.TICKET_TYPE, Identifier.fromNamespaceAndPath("copimine","rift_arena"), TYPE);
    }

    private final ServerLevel level;
    private final ArrayList<ChunkPos> chunks = new ArrayList<>();
    private int issued, elapsed;
    private boolean ready;

    ArenaLease(ServerLevel level, ArenaConfig arena) {
        this.level = level;
        int x = (int)Math.floor(arena.x()), z = (int)Math.floor(arena.z());
        int r = arena.radius() + 4;
        for (int i = (x-r)>>4; i <= (x+r)>>4; i++)
            for (int j = (z-r)>>4; j <= (z+r)>>4; j++)
                chunks.add(new ChunkPos(i,j));
    }

    boolean poll() {
        if (ready) return true;
        elapsed++;
        // FULL minus two reaches ENTITY_TICKING at the ticket's origin.
        for (int i=0; i<4 && issued<chunks.size(); i++) {
            level.getChunkSource().addTicketWithRadius(TYPE, chunks.get(issued), 2);
            issued++;
        }
        if (issued < chunks.size()) return false;
        for (var pos: chunks) if (!level.areEntitiesActuallyLoadedAndTicking(pos)) return false;
        return ready=true;
    }

    boolean expired() { return !ready && elapsed > 1800; }
    public void close() {
        while (issued > 0) level.getChunkSource().removeTicketWithRadius(TYPE, chunks.get(--issued), 2);
        ready=false;
    }
}
