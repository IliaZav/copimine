import me.copimine.endevent.runtime.LastSealMajorCastSchedule;
import me.copimine.endevent.runtime.LastSealMajorCastSchedule.Cast;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * §9.5 / §12.3 phase 4 (Last Seal) cast choice.
 *
 * <p>Readiness stays bounded by the schedule (first delay, cooldown, per-siege
 * limit), but WHICH ready ability fires must follow the boss brain's ranked
 * preference instead of a blind due-order. The ranker may only reorder casts
 * that are actually ready, and a ranker failure must fall back to the due
 * order instead of skipping the siege.</p>
 */
public final class LastSealMajorCastScheduleRankingTest {

    public static void main(String[] args) {
        rankerReordersReadyCasts();
        rankerCannotPromoteAnUnreadyCast();
        rankerFailureFallsBackToDueOrder();
        cooldownAndLimitStillGate();
        System.out.println("LastSealMajorCastScheduleRankingTest OK");
    }

    private static void rankerReordersReadyCasts() {
        LastSealMajorCastSchedule schedule = new LastSealMajorCastSchedule();
        UUID boss = UUID.randomUUID();
        // First call only binds the owner scope and plants the first delays.
        schedule.tryStart(1L, boss, 1_000L, ready -> ready, cast -> true);
        List<Cast> seen = new ArrayList<>();
        List<Cast> started = new ArrayList<>();
        boolean launched = schedule.tryStart(1L, boss, 1_300L,
                ready -> {
                    seen.addAll(ready);
                    // Prefer the ring over everything, then reversed due order.
                    List<Cast> ranked = new ArrayList<>();
                    ranked.add(Cast.RING);
                    for (int index = ready.size() - 1; index >= 0; index--) {
                        if (ready.get(index) != Cast.RING) ranked.add(ready.get(index));
                    }
                    return ranked;
                },
                cast -> {
                    started.add(cast);
                    return true;
                });
        check(launched, "a ranked ready cast starts");
        check(seen.size() == 3, "the ranker saw every ready cast: " + seen);
        check(started.size() == 1 && started.getFirst() == Cast.RING,
                "the ranker's first preference is the cast that starts: " + started);
        // RING entered its 880-tick cooldown, so the next call starts the top
        // remaining ready family instead.
        List<Cast> second = new ArrayList<>();
        schedule.tryStart(1L, boss, 1_301L,
                ready -> ready,
                cast -> {
                    second.add(cast);
                    return true;
                });
        check(second.size() == 1 && second.getFirst() != Cast.RING,
                "a started cast yields to the next ready family: " + second);
    }

    private static void rankerCannotPromoteAnUnreadyCast() {
        LastSealMajorCastSchedule schedule = new LastSealMajorCastSchedule();
        UUID boss = UUID.randomUUID();
        schedule.tryStart(1L, boss, 1_000L, ready -> ready, cast -> true);
        // Between the eruption's first delay (1105) and the scattered strike's
        // (1175) only ERUPTION is ready, no matter what the ranker asks for.
        List<Cast> attempted = new ArrayList<>();
        schedule.tryStart(1L, boss, 1_150L,
                ready -> List.of(Cast.RING, Cast.ERUPTION, Cast.SCATTERED_STRIKE),
                cast -> {
                    attempted.add(cast);
                    return true;
                });
        check(attempted.size() == 1 && attempted.getFirst() == Cast.ERUPTION,
                "a ranker entry for an unready cast is ignored: " + attempted);
    }

    private static void rankerFailureFallsBackToDueOrder() {
        LastSealMajorCastSchedule schedule = new LastSealMajorCastSchedule();
        UUID boss = UUID.randomUUID();
        schedule.tryStart(1L, boss, 1_000L, ready -> ready, cast -> true);
        List<Cast> started = new ArrayList<>();
        boolean launched = schedule.tryStart(1L, boss, 1_300L,
                ready -> { throw new IllegalStateException("brain exploded"); },
                cast -> {
                    started.add(cast);
                    return true;
                });
        check(launched && started.size() == 1 && started.getFirst() == Cast.ERUPTION,
                "a failing ranker falls back to the due order: " + started);
    }

    private static void cooldownAndLimitStillGate() {
        LastSealMajorCastSchedule schedule = new LastSealMajorCastSchedule();
        UUID boss = UUID.randomUUID();
        schedule.tryStart(1L, boss, 1_000L, ready -> ready, cast -> true);
        // The ranker always demands RING while it is ready. Two releases burn
        // its per-siege limit; the third round must start something else.
        int[] casts = {0};
        long[] ticks = {1_300L, 2_200L, 3_100L};
        for (long tick : ticks) {
            schedule.tryStart(1L, boss, tick,
                    ready -> ready.contains(Cast.RING) ? List.of(Cast.RING) : ready,
                    cast -> {
                        casts[0]++;
                        return true;
                    });
        }
        check(casts[0] == 3, "all three rounds start something: " + casts[0]);
        int[] ringCasts = {0};
        for (long tick : ticks) {
            schedule.tryStart(1L, boss, tick,
                    ready -> ready.contains(Cast.RING) ? List.of(Cast.RING) : ready,
                    cast -> {
                        if (cast == Cast.RING) ringCasts[0]++;
                        return cast == Cast.RING;
                    });
        }
        check(ringCasts[0] == 0, "the exhausted ring is never offered again");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
