import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.endevent.runtime.MobileLastSeal;

public final class MobileLastSealTest {
    public static void main(String[] args) {
        UUID boss = new UUID(0, 4);
        var seal = new MobileLastSeal(7, boss, 10);
        check(!seal.open(true, 245), "reveal holds until its tick deadline");
        check(!seal.open(false, 250), "physical terrain must be open");
        check(seal.open(true, 250), "the same boss enters ground combat");
        check(!seal.open(true, 255), "reopening is not another transition");
        check(seal.owns(7, boss) && !seal.owns(8, boss), "old generation is excluded");
        check(seal.nextMilestone(9, 100) == 1, "20% milestone first even after a large hit");
        check(seal.nextMilestone(9, 100) == 2, "10% milestone follows");
        check(seal.nextMilestone(9, 100) == null, "milestones are idempotent");
        var seen = new ArrayList<MobileLastSeal.Heavy>();
        for (long tick = 270L; tick < 1100L; tick += 5L) {
            if (tick % 105L == 0L) seal.finishHeavy(tick);
            seal.tryHeavy(tick, family -> {
                seen.add(family);
                return true;
            });
        }
        check(seen.subList(0, 6).equals(List.of(MobileLastSeal.Heavy.values())),
              "all families are reachable through the shared slot in sustained combat");
        seal.outcome();
        check(!seal.tryHeavy(1300L, ignored -> true), "outcome retires new admissions");
        seal.restore();
        check(seal.stage() == MobileLastSeal.Stage.RESTORE, "restoration has explicit ownership");

        var refused = new MobileLastSeal(8, boss, 0L);
        refused.open(true, 240L);
        var attempted = new ArrayList<MobileLastSeal.Heavy>();
        refused.tryHeavy(260L, family -> {
            attempted.add(family);
            return family == MobileLastSeal.Heavy.GRAB;
        });
        check(attempted.equals(List.of(MobileLastSeal.Heavy.SWEEP, MobileLastSeal.Heavy.GRAB)),
                "failed sweep immediately yields to a legal grab");
        check(!refused.tryHeavy(300L, ignored -> true), "held victim reserves the sole heavy slot");
        refused.finishHeavy(305L);
        check(!refused.tryHeavy(360L, ignored -> true), "heavy casts have full post-action spacing");

        var beforeRestart = new MobileLastSeal(9, boss, 10_000L);
        beforeRestart.open(true, 10_240L);
        beforeRestart.nextMilestone(19, 100);
        beforeRestart.tryHeavy(10_260L, ignored -> true);
        var resumed = MobileLastSeal.resume(beforeRestart.checkpoint(10_280L), 9, 0L);
        check(resumed.owns(9, boss) && resumed.active() == null, "restart retains owner but retires dangerous casts");
        check(resumed.milestone() == 1, "completed scene milestone is not replayed");
        check(resumed.open(true, 240L), "restart rechecks physical terrain");
        check(!resumed.tryHeavy(290L, ignored -> true), "active-at-stop cast preserves restart spacing");
        check(!resumed.tryHeavy(300L, family -> family == MobileLastSeal.Heavy.SWEEP),
                "old absolute tick never resets or instantly grants the committed cast");
        check(resumed.tryHeavy(560L, family -> family == MobileLastSeal.Heavy.SWEEP),
                "remaining cooldown uses the new server clock");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
