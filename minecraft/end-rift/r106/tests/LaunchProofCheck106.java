package me.copimine.fabric.anticheat;

import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/** Cross-language fixture for R106 + Launcher 2.0.15. No Minecraft instance and no production credentials. */
public class LaunchProofCheck106 {
    public static void main(String[] args) throws Exception {
        var key = HexFormat.of().parseHex(new java.io.BufferedReader(
                new java.io.InputStreamReader(System.in)).readLine());
        String prefix = "1800000000." + "a".repeat(32);
        var uid = UUID.randomUUID();
        var mods = List.of("copimine_rift@0.15.2");
        String sha = BlacklistRules.sha256Hex(Path.of(args[0])).toLowerCase(java.util.Locale.ROOT);
        String digest = sha.substring(0, 16);
        String sig = AntiCheatWire.sign(key, 123, uid, 4, "2.0.15", digest, List.of(), mods);
        var ok = new AntiCheatWire.Attest(123, 4, "2.0.15", digest, prefix + "." + sig, List.of(), mods);
        var changed = new AntiCheatWire.Attest(123, 4, "2.0.15", digest, prefix + "." + sig, List.of(), List.of());
        var oldVer = new AntiCheatWire.Attest(123, 4, "2.0.14", digest, prefix + "." + sig, List.of(), mods);
        var master = new byte[32];
        if (!LaunchAccess.accepts(master, sha, "Tester", uid, ok, 1800000001L, false)
                || LaunchAccess.accepts(master, sha, "SomeoneElse", uid, ok, 1800000001L, false)
                || LaunchAccess.accepts(master, sha, "Tester", uid, ok, 1800007201L, false)
                || LaunchAccess.accepts(master, sha, "Tester", uid, changed, 1800000001L, false)
                || LaunchAccess.accepts(master, sha, "Tester", uid, oldVer, 1800000001L, false))
            throw new AssertionError("Login binding");
        for (String file : args) {
            if (!BlacklistRules.inspectJar(Path.of(file)).isEmpty())
                throw new AssertionError("False positive on release file " + file + " " + BlacklistRules.inspectJar(Path.of(file)));
        }
        System.out.println("PLAY_PROOF_106 PASS issuer account expiry version=2.0.15 mods vanilla-distribution");
    }
}
