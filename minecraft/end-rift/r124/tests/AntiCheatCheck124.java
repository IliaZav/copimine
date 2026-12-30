package me.copimine.fabric.anticheat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.anticheat.BlacklistRules.Finding;
import me.copimine.fabric.anticheat.BlacklistRules.Severity;

/**
 * R124 Static Anti-Cheat & Watchlist & GrimLiveFeed Unit Suite.
 */
public final class AntiCheatCheck124 {
    private static void ok(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) throws Exception {
        // 1. New 2025/2026 Fabric 26.x cheat filenames / patterns caught as SEVERE_CHEAT
        List<String> r124Cheats = List.of(
            "LiquidBounceNextgen-26.4.jar",
            "ThunderHackRecode-26.4.jar",
            "BepMine-Client.jar",
            "AutoSpear-fabric.jar",
            "MaceHack-26.4.jar",
            "GrimDisabler-v3.jar",
            "FastBow-fabric.jar",
            "FastUse-mod.jar",
            "AntiVelocity-26.4.jar",
            "GuiMove-cheat.jar"
        );
        for (String name : r124Cheats) {
            Finding f = BlacklistRules.matchText(name, "MOD_FILENAME", name);
            ok(f != null && f.severity() == Severity.SEVERE_CHEAT, "MISSED R124 cheat pattern: " + name + " -> " + f);
        }

        // 2. CopiMine-R124-26.4.jar itself MUST scan 100% CLEAN
        if (args.length > 0 && Files.isRegularFile(Path.of(args[0]))) {
            List<Finding> selfHits = BlacklistRules.inspectJar(Path.of(args[0]));
            ok(selfHits.isEmpty(), "FALSE POSITIVE on CopiMine-R124-26.4.jar: " + selfHits);
        }

        // 3. WatchlistStore accepts all new R124 violation codes & details without stripping
        Path tmp = Files.createTempDirectory("cm-watch124-");
        try {
            try (WatchlistStore ws = new WatchlistStore(tmp.resolve("watchlist.json"))) {
                UUID uid = UUID.randomUUID();
                long now = System.currentTimeMillis();
                ok(ws.flag(uid, "TestPlayer", "COMBAT_SILENT_AIM", "aim=12 aura=12", "snapDeg=125.4 returnDeg=2.1 vl=12", now), "open watch");
                ws.flag(uid, "TestPlayer", "COMBAT_MACE_EXPLOIT", "aura=9", "maceFall=12.00 actualDrop=0.00 vl=9", now + 100);
                ws.flag(uid, "TestPlayer", "COMBAT_VELOCITY", "vel=6 aura=18", "kbRatio=0.04 expKb=0.42 obsKb=0.02 vl=18", now + 200);
                ws.flag(uid, "TestPlayer", "MOVE_PHASE", "phase=8 fly=16", "phaseDist=2.15 dy=2.10 vl=16", now + 300);
                ws.flag(uid, "TestPlayer", "INV_MOVE", "world=12", "invSpeed=0.31 vl=12", now + 400);
                ws.flag(uid, "TestPlayer", "PLAYER_FASTUSE", "fastuse=6 world=18", "releases20t=12 vl=18", now + 500);
                ok(ws.active(uid), "WatchlistStore did not activate player after R124 flags");
                ok(ws.activeCount() == 1, "WatchlistStore.activeCount expected 1, got " + ws.activeCount());
                String dossierStr = ws.dossier(uid, now + 600).toString();
                ok(dossierStr.contains("COMBAT_SILENT_AIM") && dossierStr.contains("snapDeg") && dossierStr.contains("maceFall")
                    && dossierStr.contains("kbRatio") && dossierStr.contains("phaseDist") && dossierStr.contains("invSpeed")
                    && dossierStr.contains("PLAYER_FASTUSE"), "WatchlistStore stripped R124 fields: " + dossierStr);
            }

            // 4. GrimLiveFeed graceful fallback when DB does not exist
            GrimLiveFeed.start(tmp.resolve("missing.db"));
            GrimLiveFeed.pollNow();
            ok(!GrimLiveFeed.snapshot().available(), "GrimLiveFeed should report available=false on missing DB");
            ok(GrimLiveFeed.recentCount(UUID.randomUUID()) == 0, "GrimLiveFeed recentCount should be 0");
            GrimLiveFeed.stop();

            // 5. Risk tier mapping sanity
            ok("CLEAN".equals(ServerCheatGuard.riskTier(0)), "tier 0");
            ok("WATCH".equals(ServerCheatGuard.riskTier(30)), "tier 30");
            ok("ELEVATED".equals(ServerCheatGuard.riskTier(60)), "tier 60");
            ok("CRITICAL".equals(ServerCheatGuard.riskTier(85)), "tier 85");
        } finally {
            try (var walk = Files.walk(tmp)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                });
            }
        }
        System.out.println("ANTICHEAT_CHECK_124 PASS r124Cheats=10/10 selfJar=CLEAN watchlistR124=OK grimFallback=OK riskTiers=OK");
    }
}
