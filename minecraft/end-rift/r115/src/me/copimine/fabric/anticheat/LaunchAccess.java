package me.copimine.fabric.anticheat;

import java.nio.file.*;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

final class LaunchAccess {
    static final String VERSION = "2.0.18";
    private static boolean supported(String version) { return VERSION.equals(version) || "2.0.17".equals(version); }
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
        return deriveFor(master,name,VERSION,sha,ticket);
    }
    static String deriveFor(byte[] master, String name, String version, String sha, String ticket) {
        return AntiCheatWire.mac(master, "play1|" + name + "|" + version + "|" + sha + "|" + ticket);
    }

    record Proof(boolean accepted, boolean owner) {}
    static String deriveOwner(byte[] master, String name, UUID id, String principal, String sha, String ticket) {
        return deriveOwnerFor(master,name,id,principal,VERSION,sha,ticket);
    }
    static String deriveOwnerFor(byte[] master, String name, UUID id, String principal, String version, String sha, String ticket) {
        return AntiCheatWire.mac(master, "play2|" + name + "|" + id + "|" + principal + "|" + version + "|" + sha + "|" + ticket);
    }
    static Proof proof(String name, UUID id, AntiCheatWire.Attest packet, long now, boolean joined) {
        return proof(root, core, name, id, packet, now, joined, SupremeAdmins.boundPrincipal(id,name));
    }
    static Proof proof(byte[] master, String sha, String name, UUID id,
                       AntiCheatWire.Attest packet, long now, boolean joined, String principal) {
        String signed = packet.hmacHex();
        if (master == null || sha == null || !sha.matches("[0-9a-f]{64}") || signed == null || !signed.matches("[0-9]{10}\\.[0-9a-f]{32}\\.[0-9a-f]{64}")
                || (packet.flags() & AntiCheatWire.FLAG_FROM_LAUNCHER) == 0
                || !supported(packet.launcherVersion()) || !sha.substring(0, 16).equals(packet.coreShaPrefix())) return new Proof(false,false);
        long age = now - Long.parseLong(signed.substring(0, 10));
        if (age < -30 || (!joined && age > VALID_SECONDS)) return new Proof(false,false);
        String ticket=signed.substring(0,43);
        if (principal!=null && !principal.isBlank()){
            byte[] owner=HexFormat.of().parseHex(deriveOwnerFor(master,name,id,principal,packet.launcherVersion(),sha,ticket));
            if (verify(owner,id,packet,signed))return new Proof(true,true);
        }
        byte[] key=HexFormat.of().parseHex(deriveFor(master,name,packet.launcherVersion(),sha,ticket));
        return new Proof(verify(key,id,packet,signed),false);
    }
    private static boolean verify(byte[] key, UUID id, AntiCheatWire.Attest packet, String signed){
        return AntiCheatWire.verify(key, packet.nonce(), id, packet.flags(), packet.launcherVersion(),
            packet.coreShaPrefix(), packet.findings(), packet.modSummary(), signed.substring(44));
    }
    // Existing tests and diagnostics call the unprivileged comparator directly.
    static boolean accepts(byte[] master,String sha,String name,UUID id,AntiCheatWire.Attest packet,long now,boolean joined){
        return proof(master,sha,name,id,packet,now,joined,null).accepted();
    }
}
