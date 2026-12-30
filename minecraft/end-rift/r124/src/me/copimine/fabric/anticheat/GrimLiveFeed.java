package me.copimine.fabric.anticheat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * R124 Read-only async correlator for GrimAC 2.3.x SQLite violation history (config/GrimAC/data/history.v1.db).
 * Never blocks the Minecraft server tick thread and never writes to GrimAC's database.
 * Feeds live 5-minute GrimAC violation telemetry into CopiMine's Unified Risk Score & Admin Live Monitor.
 */
public final class GrimLiveFeed {
    private static final long WINDOW_MS = 5L * 60L * 1000L;
    private static final Path DEFAULT_DB = Path.of("config", "GrimAC", "data", "history.v1.db");

    public record PlayerGrimStats(int recent5mCount, double maxVl, List<String> topChecks) {}

    public record Snapshot(
        boolean available,
        long refreshedAtMs,
        int totalRecent5m,
        Map<UUID, PlayerGrimStats> byPlayer,
        Map<String, Integer> topChecksGlobal
    ) {}

    private static volatile Snapshot current = new Snapshot(false, 0L, 0, Map.of(), Map.of());
    private static volatile ScheduledExecutorService scheduler;
    private static volatile Path dbPath = DEFAULT_DB;

    private GrimLiveFeed() {}

    public static synchronized void start(Path customPath) {
        stop();
        dbPath = customPath != null ? customPath : DEFAULT_DB;
        ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "copimine-grim-feed");
            t.setDaemon(true);
            return t;
        });
        scheduler = exec;
        exec.scheduleWithFixedDelay(GrimLiveFeed::pollSafe, 2, 10, TimeUnit.SECONDS);
    }

    public static synchronized void stop() {
        ScheduledExecutorService exec = scheduler;
        scheduler = null;
        if (exec != null) {
            exec.shutdownNow();
        }
        current = new Snapshot(false, 0L, 0, Map.of(), Map.of());
    }

    public static Snapshot snapshot() {
        return current;
    }

    public static int recentCount(UUID id) {
        if (id == null) return 0;
        PlayerGrimStats st = current.byPlayer().get(id);
        return st == null ? 0 : st.recent5mCount();
    }

    public static List<String> topChecks(UUID id) {
        if (id == null) return List.of();
        PlayerGrimStats st = current.byPlayer().get(id);
        return st == null ? List.of() : st.topChecks();
    }

    public static JsonObject toJson() {
        Snapshot s = current;
        JsonObject out = new JsonObject();
        out.addProperty("available", s.available());
        out.addProperty("refreshedAtMs", s.refreshedAtMs());
        out.addProperty("recent5mCount", s.totalRecent5m());
        out.addProperty("flaggedPlayers5m", s.byPlayer().size());
        JsonArray top = new JsonArray();
        for (var e : s.topChecksGlobal().entrySet()) {
            JsonObject row = new JsonObject();
            row.addProperty("check", e.getKey());
            row.addProperty("count", e.getValue());
            top.add(row);
        }
        out.add("topChecks5m", top);
        return out;
    }

    public static void pollNow() {
        pollSafe();
    }

    private static Connection openReadOnlyConnection(String url) throws Exception {
        try {
            Class<?> drvCls = Class.forName("org.sqlite.JDBC", true, GrimLiveFeed.class.getClassLoader());
            Object drv = drvCls.getDeclaredConstructor().newInstance();
            if (drv instanceof java.sql.Driver d) {
                Connection c = d.connect(url, new java.util.Properties());
                if (c != null) return c;
            }
        } catch (Throwable ignored) {
        }
        return DriverManager.getConnection(url);
    }

    private static void pollSafe() {
        Path p = dbPath;
        if (p == null || !Files.isRegularFile(p)) {
            current = new Snapshot(false, System.currentTimeMillis(), 0, Map.of(), Map.of());
            return;
        }
        String url = "jdbc:sqlite:file:" + p.toAbsolutePath().toString().replace('\\', '/') + "?mode=ro";
        long cutoff = System.currentTimeMillis() - WINDOW_MS;
        Map<UUID, Integer> counts = new HashMap<>();
        Map<UUID, Double> maxVls = new HashMap<>();
        Map<UUID, Map<String, Integer>> playerChecks = new HashMap<>();
        Map<String, Integer> globalChecks = new HashMap<>();
        int total = 0;

        try (Connection con = openReadOnlyConnection(url)) {
            try (PreparedStatement busy = con.prepareStatement("PRAGMA busy_timeout = 1200")) {
                busy.execute();
            } catch (Throwable ignored) {
            }
            String sql = "SELECT v.player_uuid, c.display, COUNT(*) AS cnt, MAX(v.vl) AS max_vl "
                + "FROM grim_violations v JOIN grim_checks c ON c.check_id = v.check_id "
                + "WHERE v.occurred_at >= ? GROUP BY v.player_uuid, c.display";
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setLong(1, cutoff);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        UUID id = bytesToUuid(rs.getBytes(1));
                        if (id == null) continue;
                        String check = rs.getString(2);
                        if (check == null || check.isBlank()) check = "Grim";
                        int cnt = rs.getInt(3);
                        double maxVl = rs.getDouble(4);
                        total += cnt;
                        counts.merge(id, cnt, Integer::sum);
                        maxVls.merge(id, maxVl, Math::max);
                        playerChecks.computeIfAbsent(id, k -> new HashMap<>()).merge(check, cnt, Integer::sum);
                        globalChecks.merge(check, cnt, Integer::sum);
                    }
                }
            }
            Map<UUID, PlayerGrimStats> byPlayer = new HashMap<>();
            for (var e : counts.entrySet()) {
                UUID id = e.getKey();
                Map<String, Integer> ch = playerChecks.getOrDefault(id, Map.of());
                List<String> topList = ch.entrySet().stream()
                    .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                    .limit(4)
                    .map(x -> x.getKey() + "(" + x.getValue() + ")")
                    .toList();
                byPlayer.put(id, new PlayerGrimStats(e.getValue(), maxVls.getOrDefault(id, 0.0), topList));
            }
            Map<String, Integer> topGlobal = new LinkedHashMap<>();
            globalChecks.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(8)
                .forEach(x -> topGlobal.put(x.getKey(), x.getValue()));

            current = new Snapshot(
                true,
                System.currentTimeMillis(),
                total,
                Collections.unmodifiableMap(byPlayer),
                Collections.unmodifiableMap(topGlobal)
            );
        } catch (Throwable ignored) {
            // Preserve previous availability if transient SQLite busy, else mark unavailable
            if (!current.available()) {
                current = new Snapshot(false, System.currentTimeMillis(), 0, Map.of(), Map.of());
            }
        }
    }

    private static UUID bytesToUuid(byte[] raw) {
        if (raw == null || raw.length != 16) return null;
        ByteBuffer bb = ByteBuffer.wrap(raw);
        return new UUID(bb.getLong(), bb.getLong());
    }
}
