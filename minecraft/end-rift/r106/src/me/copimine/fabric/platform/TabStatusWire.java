package me.copimine.fabric.platform;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Lightweight 1 Hz server telemetry payload powering the custom CopiMine TAB overlay. */
public final class TabStatusWire {
    private TabStatusWire() {}

    public record TabStatus(String president, int onlinePlayers, int onlineAdmins, float tps, float mspt)
            implements CustomPacketPayload {
        public static final Type<TabStatus> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "tab_status_106"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TabStatus> CODEC =
            StreamCodec.of(TabStatus::encode, TabStatus::decode);

        @Override
        public Type<TabStatus> type() {
            return ID;
        }

        private static void encode(RegistryFriendlyByteBuf buf, TabStatus s) {
            buf.writeUtf(s.president == null ? "" : s.president, 64);
            buf.writeVarInt(s.onlinePlayers);
            buf.writeVarInt(s.onlineAdmins);
            buf.writeFloat(s.tps);
            buf.writeFloat(s.mspt);
        }

        private static TabStatus decode(RegistryFriendlyByteBuf buf) {
            return new TabStatus(
                buf.readUtf(64),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readFloat()
            );
        }
    }

    private static volatile boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        PayloadTypeRegistry.clientboundPlay().register(TabStatus.ID, TabStatus.CODEC);
    }
}
