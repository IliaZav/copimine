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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * R130 Real-Time + SQLite Async Correlator for GrimAC 2.3.x.
 *
 * Combines:
 *  1) Instant in-memory real-time ring buffer populated directly from GrimCompatBridge (zero delay!),
 *  2) Read-only async SQLite history poller (config/GrimAC/data/history.v1.db, never blocks tick thread).
 * Feeds live 5-minute GrimAC violation telemetry into CopiMine's Risk Score, Player Dossier & Live Alerts Center.
 */
public final class GrimLiveFeed {
    private static final long WINDOW_MS = 5L * 60L * 1000L;
    private static final int MAX_REALTIME_EVENTS = 120;
    private static final Path DEFAULT_DB = Path.of("config", "GrimAC", "data", "history.v1.db");

    public record PlayerGrimStats(int recent5mCount, double maxVl, List<String> topChecks) {}

    public record RealtimeFlag(long atMs, UUID playerUuid, String playerName, String check, double vl, String verbose) {}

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
    private static final Deque<RealtimeFlag> REALTIME_RING = new ArrayDeque<>(MAX_REALTIME_EVENTS);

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
        synchronized (REALTIME_RING) {
            REALTIME_RING.clear();
        }
        current = new Snapshot(false, 0L, 0, Map.of(), Map.of());
    }

    /** Called immediately from GrimCompatBridge whenever a non-exempt GrimAC flag fires. */
    public static void recordRealtimeFlag(UUID playerUuid, String playerName, String checkName, double vl, String verbose) {
        long now = System.currentTimeMillis();
        String chk = (checkName == null || checkName.isBlank()) ? "Grim" : checkName.trim();
        String pname = (playerName == null || playerName.isBlank()) ? "?" : playerName.trim();
        String verb = verbose == null ? "" : (verbose.length() > 120 ? verbose.substring(0, 120) : verbose.trim());
        synchronized (REALTIME_RING) {
            pruneRealtimeLocked(now);
            while (REALTIME_RING.size() >= MAX_REALTIME_EVENTS) {
                REALTIME_RING.pollFirst();
            }
            REALTIME_RING.addLast(new RealtimeFlag(now, playerUuid, pname, chk, Math.round(vl * 10.0) / 10.0, verb));
        }
    }

    private static void pruneRealtimeLocked(long nowMs) {
        long cutoff = nowMs - WINDOW_MS;
        while (!REALTIME_RING.isEmpty() && REALTIME_RING.peekFirst().atMs() < cutoff) {
            REALTIME_RING.pollFirst();
        }
    }

    public static List<RealtimeFlag> recentRealtimeFlags(int limit) {
        long now = System.currentTimeMillis();
        int cap = Math.clamp(limit, 1, MAX_REALTIME_EVENTS);
        synchronized (REALTIME_RING) {
            pruneRealtimeLocked(now);
            List<RealtimeFlag> all = new ArrayList<>(REALTIME_RING);
            Collections.reverse(all);
            return all.size() <= cap ? all : all.subList(0, cap);
        }
    }

    public static Snapshot snapshot() {
        return current;
    }

    public static int recentCount(UUID id) {
        if (id == null) return 0;
        PlayerGrimStats st = current.byPlayer().get(id);
        int sqlCnt = st == null ? 0 : st.recent5mCount();
        int rtCnt = 0;
        long now = System.currentTimeMillis();
        synchronized (REALTIME_RING) {
            pruneRealtimeLocked(now);
            for (RealtimeFlag rf : REALTIME_RING) {
                if (id.equals(rf.playerUuid())) rtCnt++;
            }
        }
        return Math.max(sqlCnt, rtCnt);
    }

    public static List<String> topChecks(UUID id) {
        if (id == null) return List.of();
        PlayerGrimStats st = current.byPlayer().get(id);
        if (st != null && !st.topChecks().isEmpty()) return st.topChecks();
        Map<String, Integer> counts = new HashMap<>();
        long now = System.currentTimeMillis();
        synchronized (REALTIME_RING) {
            pruneRealtimeLocked(now);
            for (RealtimeFlag rf : REALTIME_RING) {
                if (id.equals(rf.playerUuid())) counts.merge(rf.check(), 1, Integer::sum);
            }
        }
        return counts.entrySet().stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .limit(4)
            .map(x -> x.getKey() + "(" + x.getValue() + ")")
            .toList();
    }

    public static JsonObject toJson() {
        Snapshot s = current;
        List<RealtimeFlag> rt = recentRealtimeFlags(30);
        int rtTotal = rt.size();
        JsonObject out = new JsonObject();
        out.addProperty("available", s.available() || GrimCompatBridge.isHooked() || rtTotal > 0);
        out.addProperty("sqliteAvailable", s.available());
        out.addProperty("refreshedAtMs", s.refreshedAtMs() > 0 ? s.refreshedAtMs() : System.currentTimeMillis());
        out.addProperty("recent5mCount", Math.max(s.totalRecent5m(), rtTotal));
        out.addProperty("realtimeCount5m", rtTotal);
        out.addProperty("flaggedPlayers5m", Math.max(s.byPlayer().size(),
            (int) rt.stream().map(RealtimeFlag::playerUuid).filter(u -> u != null).distinct().count()));
        out.add("bridge", GrimCompatBridge.statusJson());

        Map<String, Integer> mergedTop = new LinkedHashMap<>(s.topChecksGlobal());
        if (mergedTop.isEmpty() && !rt.isEmpty()) {
            Map<String, Integer> tmp = new HashMap<>();
            for (RealtimeFlag rf : rt) tmp.merge(rf.check(), 1, Integer::sum);
            tmp.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(8)
                .forEach(x -> mergedTop.put(x.getKey(), x.getValue()));
        }
        JsonArray top = new JsonArray();
        for (var e : mergedTop.entrySet()) {
            JsonObject row = new JsonObject();
            row.addProperty("check", e.getKey());
            row.addProperty("count", e.getValue());
            top.add(row);
        }
        out.add("topChecks5m", top);

        JsonArray rtArr = new JsonArray();
        for (RealtimeFlag rf : rt) {
            JsonObject row = new JsonObject();
            row.addProperty("atMs", rf.atMs());
            row.addProperty("playerUuid", rf.playerUuid() == null ? "" : rf.playerUuid().toString());
            row.addProperty("playerName", rf.playerName());
            row.addProperty("check", rf.check());
            row.addProperty("vl", rf.vl());
            row.addProperty("verbose", rf.verbose());
            rtArr.add(row);
        }
        out.add("realtimeFlags", rtArr);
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
