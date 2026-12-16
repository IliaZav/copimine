package me.copimine.endevent.runtime;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe, bounded observation of authenticated pre-logins for the Wave 7
 * Personal Echo return window.
 *
 * <p>Paper fires {@code AsyncPlayerPreLoginEvent} off the main server thread.
 * The previous implementation used a plain {@link java.util.LinkedHashMap} that
 * the main thread iterated while async callbacks mutated it. This observer is
 * safe for concurrent producers/consumers and never touches Bukkit world or
 * entity APIs. Each observation carries a bounded monotonic connection token so
 * a stale join/quit callback cannot clear a newer connection for the same UUID.
 * Entries expire after {@link #TTL_MILLIS} and the map is hard-capped at
 * {@link #MAX_ENTRIES}.</p>
 */
public final class Wave7EchoLoginObserver {
    public static final long TTL_MILLIS = 180_000L;
    public static final int MAX_ENTRIES = 128;

    private final ConcurrentHashMap<UUID, PendingLogin> pending = new ConcurrentHashMap<>();
    private final AtomicLong nextToken = new AtomicLong(1L);
    private final long ttlMillis;
    private final int maxEntries;

    public Wave7EchoLoginObserver() {
        this(TTL_MILLIS, MAX_ENTRIES);
    }

    /** Test constructor with bounded parameters. */
    public Wave7EchoLoginObserver(long ttlMillis, int maxEntries) {
        if (ttlMillis <= 0L || ttlMillis > 3_600_000L) {
            throw new IllegalArgumentException("invalid login observation ttl");
        }
        if (maxEntries <= 0 || maxEntries > 1_024) {
            throw new IllegalArgumentException("invalid login observation capacity");
        }
        this.ttlMillis = ttlMillis;
        this.maxEntries = maxEntries;
    }

    /**
     * Records a pre-login that already passed authentication.
     *
     * @return the connection observation token, never zero
     */
    public long observe(UUID playerId, String address, long nowMillis) {
        if (playerId == null) throw new IllegalArgumentException("playerId is required");
        prune(nowMillis);
        if (pending.size() >= maxEntries && !pending.containsKey(playerId)) {
            // Evict the oldest observation first so an attacker cannot grow the
            // map or permanently block a legitimate slow login needed by max.
            pending.entrySet().stream()
                    .min(Comparator.comparingLong(entry -> entry.getValue().observedAtMillis()))
                    .map(Map.Entry::getKey)
                    .ifPresent(pending::remove);
        }
        long token = nextToken.getAndIncrement();
        String normalized = address == null ? "" : address;
        pending.put(playerId, new PendingLogin(token, normalized, nowMillis));
        return token;
    }

    /** Whether a live authenticated pre-login is still waiting to enter the world. */
    public boolean isPending(UUID playerId, long nowMillis) {
        if (playerId == null) return false;
        PendingLogin login = pending.get(playerId);
        if (login == null) return false;
        long age = nowMillis - login.observedAtMillis();
        if (age < 0L || age > ttlMillis) {
            pending.remove(playerId, login);
            return false;
        }
        return true;
    }

    /** Current connection token for diagnostics/tests, or zero when none. */
    public long connectionToken(UUID playerId) {
        PendingLogin login = playerId == null ? null : pending.get(playerId);
        return login == null ? 0L : login.token();
    }

    /**
     * Clears an observation when the matching connection reaches the world.
     * When both the observed and current address are known they must match so a
     * stale join cannot clear a newer connection for the same account.
     */
    public boolean clearConnection(UUID playerId, String address, long nowMillis) {
        if (playerId == null) return false;
        PendingLogin login = pending.get(playerId);
        if (login == null) return false;
        if (nowMillis - login.observedAtMillis() > ttlMillis) {
            pending.remove(playerId, login);
            return false;
        }
        String normalized = address == null ? "" : address;
        if (!login.address().isEmpty() && !normalized.isEmpty() && !login.address().equals(normalized)) {
            return false;
        }
        return pending.remove(playerId, login);
    }

    /** Clears by token; used when a join/quit callback already identified the exact connection. */
    public boolean clearToken(UUID playerId, long token) {
        if (playerId == null || token <= 0L) return false;
        PendingLogin login = pending.get(playerId);
        return login != null && login.token() == token && pending.remove(playerId, login);
    }

    /** Unconditional cleanup at disconnect/attempt clear boundaries. */
    public void clear(UUID playerId) {
        if (playerId != null) pending.remove(playerId);
    }

    public void clearAll() {
        pending.clear();
    }

    public int size() {
        return pending.size();
    }

    private void prune(long nowMillis) {
        pending.entrySet().removeIf(entry -> {
            long age = nowMillis - entry.getValue().observedAtMillis();
            return age < 0L || age > ttlMillis;
        });
        while (pending.size() >= maxEntries) {
            var oldest = pending.entrySet().stream()
                    .min(Comparator.comparingLong(entry -> entry.getValue().observedAtMillis()))
                    .orElse(null);
            if (oldest == null) break;
            pending.remove(oldest.getKey(), oldest.getValue());
        }
    }

    private record PendingLogin(long token, String address, long observedAtMillis) { }
}
