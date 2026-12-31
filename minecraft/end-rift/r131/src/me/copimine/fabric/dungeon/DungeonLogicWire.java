package me.copimine.fabric.dungeon;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * R131 Network Protocol for CopiMine's Visual Dungeon Logic & Trigger Editor.
 * Uses GZIP-compressed UTF-8 JSON for S2C sync frames so rich dungeon trigger graphs stay compact.
 */
public final class DungeonLogicWire implements ModInitializer {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final int MAX_COMPRESSED_BYTES = 192 * 1024;
    private static final int MAX_RAW_JSON_BYTES = 512 * 1024;

    @Override
    public void onInitialize() {
        register();
    }

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) return;
        PayloadTypeRegistry.clientboundPlay().register(LogicSyncFrame.ID, LogicSyncFrame.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(LogicOpRequest.ID, LogicOpRequest.CODEC);
    }

    public record LogicSyncFrame(String json) implements CustomPacketPayload {
        public static final Type<LogicSyncFrame> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "dungeon_logic_sync_v1"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LogicSyncFrame> CODEC =
            StreamCodec.of(LogicSyncFrame::encode, LogicSyncFrame::decode);

        @Override public Type<? extends CustomPacketPayload> type() { return ID; }

        static void encode(RegistryFriendlyByteBuf b, LogicSyncFrame frame) {
            byte[] gz = gzip(frame.json() == null ? "{}" : frame.json());
            if (gz.length > MAX_COMPRESSED_BYTES) {
                gz = gzip("{}");
            }
            b.writeByteArray(gz);
        }

        static LogicSyncFrame decode(RegistryFriendlyByteBuf b) {
            byte[] gz = b.readByteArray(MAX_COMPRESSED_BYTES);
            return new LogicSyncFrame(gunzip(gz));
        }
    }

    public record LogicOpRequest(String op, String arg1, String arg2) implements CustomPacketPayload {
        public static final Type<LogicOpRequest> ID =
            new Type<>(Identifier.fromNamespaceAndPath("copimine", "dungeon_logic_op_v1"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LogicOpRequest> CODEC =
            StreamCodec.of(LogicOpRequest::encode, LogicOpRequest::decode);

        public LogicOpRequest {
            op = op == null ? "" : op;
            arg1 = arg1 == null ? "" : arg1;
            arg2 = arg2 == null ? "" : arg2;
        }

        @Override public Type<? extends CustomPacketPayload> type() { return ID; }

        static void encode(RegistryFriendlyByteBuf b, LogicOpRequest r) {
            b.writeUtf(r.op(), 32);
            b.writeUtf(r.arg1(), 128);
            byte[] gz = gzip(r.arg2());
            if (gz.length > 65536) gz = gzip("");
            b.writeByteArray(gz);
        }

        static LogicOpRequest decode(RegistryFriendlyByteBuf b) {
            String op = b.readUtf(32);
            String a1 = b.readUtf(128);
            String a2 = gunzip(b.readByteArray(65536));
            return new LogicOpRequest(op, a1, a2);
        }
    }

    static byte[] gzip(String text) {
        try {
            byte[] raw = text.getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.min(raw.length, 4096));
            try (GZIPOutputStream out = new GZIPOutputStream(baos)) {
                out.write(raw);
            }
            return baos.toByteArray();
        } catch (Throwable t) {
            return new byte[0];
        }
    }

    static String gunzip(byte[] gz) {
        if (gz == null || gz.length == 0) return "";
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n, total = 0;
            while ((n = in.read(buf)) >= 0) {
                total += n;
                if (total > MAX_RAW_JSON_BYTES) break;
                out.write(buf, 0, n);
            }
            return out.toString(StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }
}
