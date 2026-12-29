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
    public static final int PROTOCOL_VERSION = 1;
    public static final int FLAG_HAS_SEVERE = 1;
    public static final int FLAG_HAS_BLOCKED = 2;
    public static final int FLAG_FROM_LAUNCHER = 4;
    public static final int FLAG_RECHECK = 8;

    private static final int MAX_FINDINGS = 64;
    private static final int MAX_MOD_SUMMARY = 256;
    private static final byte[] HMAC_KEY = "CopiMine-AC-v1::26.4-integrity-seed".getBytes(StandardCharsets.UTF_8);
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private AntiCheatWire() {}

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) return;
        PayloadTypeRegistry.clientboundPlay().register(Challenge.ID, Challenge.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Attest.ID, Attest.CODEC);
    }

    public static String sign(
            long nonce,
            UUID playerId,
            int flags,
            String launcherVersion,
            String coreShaPrefix,
            List<String> findings) {
        StringBuilder sb = new StringBuilder(256);
        sb.append(nonce).append('|')
          .append(playerId == null ? "" : playerId).append('|')
          .append(flags).append('|')
          .append(cap(launcherVersion, 32)).append('|')
          .append(cap(coreShaPrefix, 32));
        if (findings != null) {
            int count = Math.min(findings.size(), MAX_FINDINGS);
            for (int i = 0; i < count; i++) {
                sb.append('|').append(cap(findings.get(i), 256));
            }
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HMAC_KEY, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(sb.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", ex);
        }
    }

    public static boolean verify(
            long nonce,
            UUID playerId,
            int flags,
            String launcherVersion,
            String coreShaPrefix,
            List<String> findings,
            String providedHex) {
        if (providedHex == null || providedHex.length() != 64) return false;
        String expected = sign(nonce, playerId, flags, launcherVersion, coreShaPrefix, findings);
        return MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.US_ASCII),
            providedHex.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII)
        );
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
            buf.writeUtf(cap(a.hmacHex, 96), 96);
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
            String hmacHex = buf.readUtf(96);
            int fCount = Math.max(0, Math.min(buf.readVarInt(), MAX_FINDINGS));
            List<String> findings = new ArrayList<>(fCount);
            for (int i = 0; i < fCount; i++) {
                findings.add(buf.readUtf(256));
            }
            int mCount = Math.max(0, Math.min(buf.readVarInt(), MAX_MOD_SUMMARY));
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
