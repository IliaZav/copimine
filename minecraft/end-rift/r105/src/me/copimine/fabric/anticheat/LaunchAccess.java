package me.copimine.fabric.anticheat;

import java.nio.file.*;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.time.Instant;

final class LaunchAccess {
    static final String VERSION = "2.0.14";
    static final long VALID_SECONDS = 7200;
    private static volatile byte[] root;
    static String core;

    static void load() {
        try {
            Path jar = net.fabricmc.loader.api.FabricLoader.getInstance()
                    .getModContainer("copimine_rift").orElseThrow().getOrigin().getPaths().getFirst();
            String sha = BlacklistRules.sha256Hex(jar).toLowerCase(Locale.ROOT);
            if (!sha.matches("[a-f0-9]{64}")) throw new IllegalStateException();
            byte[] data = Files.readAllBytes(Path.of(System.getProperty("copimine.play.path", "/etc/copimine-play/game.key")));
            if (data.length != 32) throw new IllegalStateException();
            core = sha;
            root = data;
            System.out.println("COPIMINE_PLAY_READY");
        } catch (Exception ex) {
            root = null;
            System.err.println("COPIMINE_PLAY_UNAVAILABLE real connections denied");
        }
    }

    static String derive(byte[] master, String name, String sha, String ticket) {
        return AntiCheatWire.mac(master, "play1|" + name + "|" + VERSION + "|" + sha + "|" + ticket);
    }

    static boolean accepts(String name, UUID id, AntiCheatWire.Attest packet, long now, boolean joined) {
        return accepts(root, core, name, id, packet, now, joined);
    }

    static boolean accepts(byte[] master, String sha, String name, UUID id,
                           AntiCheatWire.Attest packet, long now, boolean joined) {
        String signed = packet.hmacHex();
        if (master == null || sha == null || signed == null || !signed.matches("[0-9]{10}\\.[0-9a-f]{32}\\.[0-9a-f]{64}")
                || (packet.flags() & AntiCheatWire.FLAG_FROM_LAUNCHER) == 0
                || !VERSION.equals(packet.launcherVersion()) || !sha.substring(0,16).equals(packet.coreShaPrefix())) return false;
        long age = now - Long.parseLong(signed.substring(0,10));
        if (age < -30 || (!joined && age > VALID_SECONDS)) return false;
        byte[] key = HexFormat.of().parseHex(derive(master, name, sha, signed.substring(0,43)));
        return AntiCheatWire.verify(key, packet.nonce(), id, packet.flags(), packet.launcherVersion(),
            packet.coreShaPrefix(), packet.findings(), packet.modSummary(), signed.substring(44));
    }
}
