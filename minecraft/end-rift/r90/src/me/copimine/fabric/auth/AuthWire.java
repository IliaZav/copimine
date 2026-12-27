package me.copimine.fabric.auth;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Lightweight S2C/C2S payloads for the optional masked password prompt screen. */
public final class AuthWire {
    private AuthWire() {}

    public record Prompt(
        boolean open,
        boolean registration,
        String message,
        int secondsLeft
    ) implements CustomPacketPayload {
        public static final Type<Prompt> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "auth_prompt"));

        public static final StreamCodec<RegistryFriendlyByteBuf, Prompt> CODEC =
            StreamCodec.of(Prompt::encode, Prompt::decode);

        @Override public Type<? extends CustomPacketPayload> type() { return ID; }

        private static void encode(RegistryFriendlyByteBuf buf, Prompt p) {
            buf.writeBoolean(p.open);
            buf.writeBoolean(p.registration);
            buf.writeUtf(p.message == null ? "" : p.message, 256);
            buf.writeVarInt(Math.max(0, p.secondsLeft));
        }

        private static Prompt decode(RegistryFriendlyByteBuf buf) {
            return new Prompt(
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readUtf(256),
                Math.max(0, buf.readVarInt())
            );
        }
    }

    public record LoginSubmit(String password) implements CustomPacketPayload {
        public static final Type<LoginSubmit> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "auth_login"));

        public static final StreamCodec<RegistryFriendlyByteBuf, LoginSubmit> CODEC =
            StreamCodec.of(LoginSubmit::encode, LoginSubmit::decode);

        @Override public Type<? extends CustomPacketPayload> type() { return ID; }

        private static void encode(RegistryFriendlyByteBuf buf, LoginSubmit p) {
            buf.writeUtf(p.password == null ? "" : p.password, 128);
        }

        private static LoginSubmit decode(RegistryFriendlyByteBuf buf) {
            return new LoginSubmit(buf.readUtf(128));
        }
    }

    public static final class Init implements ModInitializer {
        @Override
        public void onInitialize() {
            PayloadTypeRegistry.clientboundPlay().register(Prompt.ID, Prompt.CODEC);
            PayloadTypeRegistry.serverboundPlay().register(LoginSubmit.ID, LoginSubmit.CODEC);
        }
    }
}
