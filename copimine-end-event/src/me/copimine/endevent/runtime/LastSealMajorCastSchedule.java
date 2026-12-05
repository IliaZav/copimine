package me.copimine.endevent.runtime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** Tick-based readiness for the finite non-beam major casts of the cocoon siege. */
public final class LastSealMajorCastSchedule {
    private static final long RETRY_TICKS = 35L;

    public enum Cast {
        ERUPTION(105L, 240L, Integer.MAX_VALUE),
        SCATTERED_STRIKE(175L, 275L, Integer.MAX_VALUE),
        RING(235L, 880L, 2);

        private final long firstDelay;
        private final long cooldown;
        private final int limit;

        Cast(long firstDelay, long cooldown, int limit) {
            this.firstDelay = firstDelay;
            this.cooldown = cooldown;
            this.limit = limit;
        }
    }

    public enum SealBeat {
        GUARDED(Cast.SCATTERED_STRIKE, null),
        CRACKED(Cast.ERUPTION, Cast.SCATTERED_STRIKE),
        FRACTURED(Cast.RING, Cast.ERUPTION),
        LAST_DEFENDER(Cast.SCATTERED_STRIKE, Cast.ERUPTION);

        private final Cast cast;
        private final Cast fallback;
        SealBeat(Cast cast, Cast fallback) {
            this.cast = cast;
            this.fallback = fallback;
        }
        public Cast cast() { return cast; }
        public boolean admits(Cast requested, long age) {
            return requested != null && (requested == cast || age >= 140L && requested == fallback);
        }

        public static SealBeat fromDeaths(int roster, int destroyed) {
            if (roster < 1 || destroyed >= roster) return null;
            if (destroyed <= 0) return GUARDED;
            if (roster - destroyed == 1) return LAST_DEFENDER;
            return destroyed * 2 >= roster ? FRACTURED : CRACKED;
        }
    }

    private record Readiness(long due, long retry, int releases) {}
    private record Owner(long generation, UUID actor) {}

    /**
     * Maximum fraction of a cooldown the cocoon may shed as its defenders die.
     * §12.2: the pressure of the remaining seal grows legitimately, but the
     * heavy slot must never turn into a spam loop.
     */
    public static final double MAX_PRESSURE_ACCELERATION = 0.30D;
    /** Floor for a pressured cooldown, in ticks (3 s). */
    public static final long MIN_PRESSURE_COOLDOWN_TICKS = 60L;

    private final EnumMap<Cast, Readiness> schedule = new EnumMap<>(Cast.class);
    private Owner owner;

    public boolean tryStart(long generation, UUID boss, long tick, Predicate<Cast> start) {
        return tryStart(generation, boss, tick, 0.0D, ready -> ready, start);
    }

    /**
     * Context-aware entry point: the runtime passes the READY casts through the
     * boss brain and returns them in preference order. Cooldowns and per-siege
     * limits stay authoritative here, so a smart choice can never cast an
     * ability that is not actually ready.
     */
    public boolean tryStart(long generation, UUID boss, long tick,
                            java.util.function.Function<List<Cast>, List<Cast>> rank,
                            Predicate<Cast> start) {
        return tryStart(generation, boss, tick, 0.0D, rank, start);
    }

    /**
     * Pressure-aware entry point. {@code pressure} is the destroyed share of
     * the frozen guardian roster (0 = all alive, 1 = last defender dead). The
     * remaining seal answers faster, but by at most
     * {@link #MAX_PRESSURE_ACCELERATION} and never below the floor.
     */
    public boolean tryStart(long generation, UUID boss, long tick, double pressure,
                            java.util.function.Function<List<Cast>, List<Cast>> rank,
                            Predicate<Cast> start) {
        return tryStart(generation, boss, tick, pressure, cast -> true, rank, start);
    }

    public boolean tryStart(long generation, UUID boss, long tick, double pressure, Predicate<Cast> admits,
                            java.util.function.Function<List<Cast>, List<Cast>> rank, Predicate<Cast> start) {
        double safePressure = Double.isFinite(pressure)
                ? Math.max(0.0D, Math.min(1.0D, pressure)) : 0.0D;
        Owner scope = new Owner(generation, boss);
        if (!scope.equals(owner)) {
            owner = scope;
            schedule.clear();
            for (Cast cast : Cast.values()) {
                schedule.put(cast, new Readiness(tick + cast.firstDelay, 0L, 0));
            }
        }

        List<Cast> ready = new ArrayList<>(Cast.values().length);
        for (Cast cast : Cast.values()) {
            Readiness state = schedule.get(cast);
            if (admits.test(cast) && state.releases() < cast.limit && tick >= state.due() && tick >= state.retry()) {
                ready.add(cast);
            }
        }
        if (ready.isEmpty()) {
            return false;
        }
        List<Cast> dueOrder = new ArrayList<>(ready);
        dueOrder.sort(Comparator.comparingLong(cast -> schedule.get(cast).due()));
        List<Cast> ordered = new ArrayList<>(dueOrder.size());
        try {
            List<Cast> ranked = rank == null ? null : rank.apply(List.copyOf(dueOrder));
            if (ranked != null) {
                // The ranker may only reorder ready casts; anything stale or
                // foreign is ignored and the due order fills the remainder.
                for (Cast cast : ranked) {
                    if (cast != null && dueOrder.contains(cast) && !ordered.contains(cast)) {
                        ordered.add(cast);
                    }
                }
            }
        } catch (RuntimeException ignored) {
            ordered.clear();
        }
        for (Cast cast : dueOrder) {
            if (!ordered.contains(cast)) {
                ordered.add(cast);
            }
        }
        for (Cast cast : ordered) {
            Readiness state = schedule.get(cast);
            if (start.test(cast)) {
                schedule.put(cast, new Readiness(
                        tick + cooldownTicks(cast, safePressure), 0L, state.releases() + 1));
                return true;
            }
            // A rejected placement keeps its original age but yields to another ready family.
            schedule.put(cast, new Readiness(state.due(), tick + RETRY_TICKS, state.releases()));
        }
        return false;
    }

    /** Cooldown after a released cast, shortened by the live guardian pressure. */
    public static long cooldownTicks(Cast cast, double pressure) {
        if (cast == null) return MIN_PRESSURE_COOLDOWN_TICKS;
        double safePressure = Double.isFinite(pressure)
                ? Math.max(0.0D, Math.min(1.0D, pressure)) : 0.0D;
        long scaled = Math.round(cast.cooldown
                * (1.0D - MAX_PRESSURE_ACCELERATION * safePressure));
        return Math.max(MIN_PRESSURE_COOLDOWN_TICKS, Math.max(1L, scaled));
    }

    public void clear() {
        owner = null;
        schedule.clear();
    }
}
