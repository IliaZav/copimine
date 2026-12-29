package me.copimine.fabric.event;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Clientbound streaming soundtrack sync for End Rift waves, cinematics, and boss phases. */
public final class EventMusicWire {
    private EventMusicWire() {}

    public record MusicFrame(String soundPath, long generation, boolean playing, float volume)
            implements CustomPacketPayload {
        public static final Type<MusicFrame> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "event_music_106"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MusicFrame> CODEC =
            StreamCodec.of(MusicFrame::encode, MusicFrame::decode);

        @Override
        public Type<MusicFrame> type() {
            return ID;
        }

        private static void encode(RegistryFriendlyByteBuf buf, MusicFrame f) {
            buf.writeUtf(f.soundPath == null ? "" : f.soundPath, 128);
            buf.writeLong(f.generation);
            buf.writeBoolean(f.playing);
            buf.writeFloat(f.volume);
        }

        private static MusicFrame decode(RegistryFriendlyByteBuf buf) {
            String path = buf.readUtf(128);
            long gen = buf.readLong();
            boolean playing = buf.readBoolean();
            float vol = buf.readFloat();
            return new MusicFrame(path, gen, playing, vol);
        }
    }

    private static volatile boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        PayloadTypeRegistry.clientboundPlay().register(MusicFrame.ID, MusicFrame.CODEC);
    }
}
