package me.copimine.fabric.skins;

import java.nio.ByteBuffer;
import java.util.HexFormat;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Cosmetic, server-to-client only. No URLs, filenames, Mojang credentials, or client writes. */
public record SiteSkinPayload(UUID player, boolean slim, byte[] png) implements CustomPacketPayload {
    static final int MAX_BYTES = 65536;
    private static final long PNG = 0x89504e470d0a1a0aL;
    public static final Type<SiteSkinPayload> ID = new Type<>(Identifier.fromNamespaceAndPath("copimine", "site_skin_v1"));

    public SiteSkinPayload {
        if (png.length != 0 && !boundedPng(png)) throw new IllegalArgumentException("Invalid skin envelope");
        png = png.clone();
    }

    private SiteSkinPayload(RegistryFriendlyByteBuf b) {
        this(b.readUUID(), b.readBoolean(), b.readByteArray(MAX_BYTES));
    }
    private void write(RegistryFriendlyByteBuf b) {
        b.writeUUID(player).writeBoolean(slim).writeByteArray(png);
    }
    public static void register() {
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(ID,
                CustomPacketPayload.codec(SiteSkinPayload::write, SiteSkinPayload::new));
    }
    public static boolean boundedPng(byte[] bytes) {
        if (bytes == null || bytes.length < 33 || bytes.length > MAX_BYTES) return false;
        var b = ByteBuffer.wrap(bytes);
        if (b.getLong() != PNG || b.getInt() != 13 || b.getInt() != 0x49484452) return false;
        int w = b.getInt(), h = b.getInt();
        return w == 64 && (h == 32 || h == 64);
    }
    public static byte[] storedPng(String encoded) {
        if (encoded == null || !encoded.startsWith("\\x") || encoded.length() > MAX_BYTES * 2 + 2) return null;
        try {
            var bytes = HexFormat.of().parseHex(encoded.substring(2));
            return boundedPng(bytes) ? bytes : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
    @Override public byte[] png() { return png.clone(); }
    @Override public Type<SiteSkinPayload> type() { return ID; }
}
