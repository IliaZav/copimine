package me.copimine.fabric.anticheat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Shared client/server anti-cheat attestation payloads and HMAC verification.
 * Registered from Protocol.onInitialize() via Bind105 (no fabric.mod.json edits needed).
 */
public final class AntiCheatWire {
    public static final int PROTOCOL_VERSION = 2;
    public static final int FLAG_HAS_SEVERE = 1;
    public static final int FLAG_HAS_BLOCKED = 2;
    public static final int FLAG_FROM_LAUNCHER = 4;
    public static final int FLAG_RECHECK = 8;

    private static final int MAX_FINDINGS = 64;
    private static final int MAX_MOD_SUMMARY = 256;
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private AntiCheatWire() {}

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) return;
        PayloadTypeRegistry.clientboundPlay().register(Challenge.ID, Challenge.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Attest.ID, Attest.CODEC);
    }

    static String mac(byte[] key, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static String sign(byte[] key, long nonce, UUID id, int flags, String version,
                              String sha, List<String> findings, List<String> mods) {
        var sb = new StringBuilder("attest2|").append(nonce).append('|').append(id).append('|').append(flags);
        append(sb, List.of(version,sha), 2, 32);
        append(sb, findings, MAX_FINDINGS, 256);
        append(sb, mods, MAX_MOD_SUMMARY, 96);
        return mac(key, sb.toString());
    }

    private static void append(StringBuilder sb, List<String> items, int max, int limit) {
        int count = Math.min(max,items.size());
        sb.append('|').append(count);
        for (int i=0;i<count;i++) {
            var s=cap(items.get(i),limit);
            sb.append('|').append(s.length()).append(':').append(s);
        }
    }

    static boolean verify(byte[] key, long nonce, UUID id, int flags, String version, String sha,
                          List<String> findings, List<String> mods, String provided) {
        String expected = sign(key, nonce, id, flags, version, sha, findings, mods);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                provided.getBytes(StandardCharsets.US_ASCII));
    }

    private static String cap(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    public record Challenge(long nonce, int protocolVersion, boolean strict) implements CustomPacketPayload {
        public static final Type<Challenge> ID = new Type<>(Identifier.fromNamespaceAndPath("copimine", "ac_challenge"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Challenge> CODEC =
            StreamCodec.of(Challenge::encode, Challenge::decode);

        private static void encode(RegistryFriendlyByteBuf buf, Challenge c) {
            buf.writeLong(c.nonce);
            buf.writeVarInt(c.protocolVersion);
            buf.writeBoolean(c.strict);
        }

        private static Challenge decode(RegistryFriendlyByteBuf buf) {
            return new Challenge(buf.readLong(), buf.readVarInt(), buf.readBoolean());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record Attest(
            long nonce,
            int flags,
            String launcherVersion,
            String coreShaPrefix,
            String hmacHex,
            List<String> findings,
            List<String> modSummary) implements CustomPacketPayload {
        public static final Type<Attest> ID = new Type<>(Identifier.fromNamespaceAndPath("copimine", "ac_attest"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Attest> CODEC =
            StreamCodec.of(Attest::encode, Attest::decode);

        private static void encode(RegistryFriendlyByteBuf buf, Attest a) {
            buf.writeLong(a.nonce);
            buf.writeVarInt(a.flags);
            buf.writeUtf(cap(a.launcherVersion, 32), 32);
            buf.writeUtf(cap(a.coreShaPrefix, 32), 32);
            buf.writeUtf(cap(a.hmacHex, 108), 108);
            int fCount = a.findings == null ? 0 : Math.min(a.findings.size(), MAX_FINDINGS);
            buf.writeVarInt(fCount);
            for (int i = 0; i < fCount; i++) {
                buf.writeUtf(cap(a.findings.get(i), 256), 256);
            }
            int mCount = a.modSummary == null ? 0 : Math.min(a.modSummary.size(), MAX_MOD_SUMMARY);
            buf.writeVarInt(mCount);
            for (int i = 0; i < mCount; i++) {
                buf.writeUtf(cap(a.modSummary.get(i), 96), 96);
            }
        }

        private static Attest decode(RegistryFriendlyByteBuf buf) {
            long nonce = buf.readLong();
            int flags = buf.readVarInt();
            String launcherVersion = buf.readUtf(32);
            String coreShaPrefix = buf.readUtf(32);
            String hmacHex = buf.readUtf(108);
            int fCount = buf.readVarInt();
            if (fCount < 0 || fCount > MAX_FINDINGS) throw new IllegalArgumentException("Invalid report size");
            List<String> findings = new ArrayList<>(fCount);
            for (int i = 0; i < fCount; i++) {
                findings.add(buf.readUtf(256));
            }
            int mCount = buf.readVarInt();
            if (mCount < 0 || mCount > MAX_MOD_SUMMARY) throw new IllegalArgumentException("Invalid report size");
            List<String> mods = new ArrayList<>(mCount);
            for (int i = 0; i < mCount; i++) {
                mods.add(buf.readUtf(96));
            }
            return new Attest(nonce, flags, launcherVersion, coreShaPrefix, hmacHex, findings, mods);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }
}
