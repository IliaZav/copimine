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

    private record Readiness(long due, long retry, int releases) {}
    private record Owner(long generation, UUID actor) {}

    private final EnumMap<Cast, Readiness> schedule = new EnumMap<>(Cast.class);
    private Owner owner;

    public boolean tryStart(long generation, UUID boss, long tick, Predicate<Cast> start) {
        return tryStart(generation, boss, tick, ready -> ready, start);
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
            if (state.releases() < cast.limit && tick >= state.due() && tick >= state.retry()) {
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
                schedule.put(cast, new Readiness(tick + cast.cooldown, 0L, state.releases() + 1));
                return true;
            }
            // A rejected placement keeps its original age but yields to another ready family.
            schedule.put(cast, new Readiness(state.due(), tick + RETRY_TICKS, state.releases()));
        }
        return false;
    }

    public void clear() {
        owner = null;
        schedule.clear();
    }
}
