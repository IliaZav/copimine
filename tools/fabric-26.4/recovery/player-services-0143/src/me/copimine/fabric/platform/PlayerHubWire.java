package me.copimine.fabric.platform;

import io.netty.handler.codec.DecoderException;
import java.util.Objects;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Fixed-size player-only control messages; no command string, coordinates, target, or user content. */
public final class PlayerHubWire implements ModInitializer {
    public static final UUID OPEN = new UUID(0, 0);
    public static final int SPAWN = 1, SIT = 2, STAND = 4, ECHO = 8, ACTIVE_RIFT = 16, MAP_LIVE = 32;
    private static final int FLAGS = SPAWN | SIT | STAND | ECHO | ACTIVE_RIFT | MAP_LIVE;

    public enum Operation { OPEN, SPAWN, SIT, STAND, ECHO }
    public enum Notice { READY, SPAWNED, SAT, STOOD, ECHO_STAGED, UNAVAILABLE, UPDATED }

    public record Request(UUID session, Operation operation) implements CustomPacketPayload {
        public static final Type<Request> ID = new Type<>(Identifier.fromNamespaceAndPath("copimine", "player_hub_action_v1"));
        public Request {
            Objects.requireNonNull(session);
            Objects.requireNonNull(operation);
            if (session.equals(OPEN) != (operation == Operation.OPEN)) throw new IllegalArgumentException("Invalid hub request session");
        }
        private Request(RegistryFriendlyByteBuf b) { this(b.readUUID(), enumValue(b.readUnsignedByte(), Operation.values())); }
        private void write(RegistryFriendlyByteBuf b) { b.writeUUID(session); b.writeByte(operation.ordinal()); }
        @Override public Type<Request> type() { return ID; }
    }

    public record State(UUID session, int flags, Notice notice) implements CustomPacketPayload {
        public static final Type<State> ID = new Type<>(Identifier.fromNamespaceAndPath("copimine", "player_hub_state_v1"));
        public State {
            Objects.requireNonNull(session);
            Objects.requireNonNull(notice);
            if (session.equals(OPEN) || (flags & ~FLAGS) != 0) throw new IllegalArgumentException("Invalid hub state");
        }
        private State(RegistryFriendlyByteBuf b) { this(b.readUUID(), b.readUnsignedByte(), enumValue(b.readUnsignedByte(), Notice.values())); }
        private void write(RegistryFriendlyByteBuf b) { b.writeUUID(session); b.writeByte(flags); b.writeByte(notice.ordinal()); }
        public boolean has(int bit) { return (flags & bit) != 0; }
        @Override public Type<State> type() { return ID; }
    }

    /** Native local embodiment of an already accepted public sit or stand. */
    public record SeatState(boolean seated) implements CustomPacketPayload {
        public static final Type<SeatState> ID = new Type<>(Identifier.fromNamespaceAndPath("copimine", "player_seat_state_v1"));
        private SeatState(RegistryFriendlyByteBuf b) { this(b.readBoolean()); }
        private void write(RegistryFriendlyByteBuf b) { b.writeBoolean(seated); }
        @Override public Type<SeatState> type() { return ID; }
    }

    private static <T> T enumValue(int i, T[] values) {
        if (i >= values.length) throw new DecoderException("Invalid CopiMine hub value");
        return values[i];
    }

    @Override public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(State.ID, CustomPacketPayload.codec(State::write, State::new));
        PayloadTypeRegistry.clientboundPlay().register(SeatState.ID, CustomPacketPayload.codec(SeatState::write, SeatState::new));
        PayloadTypeRegistry.serverboundPlay().register(Request.ID, CustomPacketPayload.codec(Request::write, Request::new));
    }
}
