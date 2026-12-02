package me.copimine.endevent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.endevent.runtime.LastSealMajorCastSchedule;
import me.copimine.endevent.runtime.LastSealMajorCastSchedule.Cast;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LastSealMajorCastScheduleTest {
    @Test
    void refusedPlacementYieldsAnotherReadyCastAndRetriesOnItsOwnClock() {
        var schedule = new LastSealMajorCastSchedule();
        var boss = UUID.randomUUID();
        var attempted = new ArrayList<Cast>();
        assertFalse(schedule.tryStart(1L, boss, 0L, cast -> true));
        assertTrue(schedule.tryStart(1L, boss, 175L, cast -> {
            attempted.add(cast);
            return cast == Cast.SCATTERED_STRIKE;
        }));
        assertEquals(List.of(Cast.ERUPTION, Cast.SCATTERED_STRIKE), attempted);
        assertFalse(schedule.tryStart(1L, boss, 209L, cast -> true));
        assertTrue(schedule.tryStart(1L, boss, 210L, cast -> cast == Cast.ERUPTION));
        assertFalse(schedule.tryStart(1L, boss, 219L, cast -> true));
    }

    @Test
    void ringBudgetAndReadinessBelongToOneSiegeActor() {
        var schedule = new LastSealMajorCastSchedule();
        var boss = UUID.randomUUID();
        var rings = new ArrayList<Long>();
        assertFalse(schedule.tryStart(7L, boss, 0L, cast -> true));
        for (long tick = 1L; tick < 3_000L; tick++) {
            if (schedule.tryStart(7L, boss, tick, cast -> cast == Cast.RING)) rings.add(tick);
        }
        assertEquals(List.of(235L, 1_115L), rings);
        assertFalse(schedule.tryStart(7L, UUID.randomUUID(), 3_100L, cast -> true));
        schedule.clear();
        assertFalse(schedule.tryStart(8L, boss, 5_000L, cast -> true));
        assertTrue(schedule.tryStart(8L, boss, 5_105L, cast -> cast == Cast.ERUPTION));
    }
}
