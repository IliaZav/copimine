package me.copimine.fabric;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Immutable strike lease. Heading is atan2(dz, dx); Y is the deck under the root. */
public record SealTentacleStrikeFrame(long generation, long castId, long startTick, int bossId, byte mode,
    String dimension, double x, double y, double z, double yaw, double length) implements CustomPacketPayload {
    public static final byte START = 0, CLEAR = 1;
    public static final double MIN_LENGTH = 11.0, MAX_LENGTH = 17.0;
    public static final Type<SealTentacleStrikeFrame> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath("copimine", "seal_tentacle_strike_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SealTentacleStrikeFrame> CODEC =
        StreamCodec.ofMember(SealTentacleStrikeFrame::write, SealTentacleStrikeFrame::read);

    public SealTentacleStrikeFrame {
        if (generation <= 0 || castId <= 0 || startTick < 0 || bossId <= 0 || mode < START || mode > CLEAR ||
            dimension == null || dimension.length() > 128 || !dimension.contains(":") ||
            Identifier.tryParse(dimension) == null || !bounded(x, 30_000_000) || !bounded(z, 30_000_000) ||
            !bounded(y, 4096) || !bounded(yaw, Math.PI) || !Double.isFinite(length) ||
            length < MIN_LENGTH || length > MAX_LENGTH)
            throw new IllegalArgumentException("Invalid Last Seal tentacle strike frame");
    }
    private static boolean bounded(double n, double max) { return Double.isFinite(n) && Math.abs(n) <= max; }
    @Override public Type<SealTentacleStrikeFrame> type() { return TYPE; }
    public SealTentacleStrikeFrame clear() {
        return new SealTentacleStrikeFrame(generation, castId, startTick, bossId, CLEAR, dimension, x,y,z,yaw,length);
    }
    private void write(RegistryFriendlyByteBuf b) {
        b.writeVarLong(generation); b.writeVarLong(castId); b.writeVarLong(startTick); b.writeVarInt(bossId);
        b.writeByte(mode); b.writeUtf(dimension, 128); b.writeDouble(x); b.writeDouble(y); b.writeDouble(z);
        b.writeDouble(yaw); b.writeDouble(length);
    }
    private static SealTentacleStrikeFrame read(RegistryFriendlyByteBuf b) {
        try {
            return new SealTentacleStrikeFrame(b.readVarLong(), b.readVarLong(), b.readVarLong(), b.readVarInt(),
                b.readByte(), b.readUtf(128), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble());
        } catch (IllegalArgumentException ex) { throw new DecoderException("Invalid tentacle strike frame", ex); }
    }
}
