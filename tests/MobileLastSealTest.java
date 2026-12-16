import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.endevent.runtime.MobileLastSeal;

public final class MobileLastSealTest {
    public static void main(String[] args) {
        var start = MobileLastSeal.Track.sample(null,0,0,0);
        var runner = MobileLastSeal.Track.sample(start,5,0,1.5);
        check(runner.intercept(1,0,16,2,false,1).z() == 2.6, "late pursuit capped");
        check(runner.intercept(1,0,16,0,false,1).z() == 1.5, "earlier pursuit shorter");
        check(start.intercept(1,0,8,2,true,-1).z() < 0, "approach guard on chosen side");
        check(MobileLastSeal.Track.sample(runner,10,20,20).vx()==0, "discard teleport");
        check(MobileLastSeal.Track.sample(runner,20,0,2).vz()==0, "discard stale");
        check(MobileLastSeal.Track.sample(runner,7,0,2)==runner, "keep sample interval");
        var a = MobileLastSeal.fault(22,0,31,2,1,-1);
        var b = MobileLastSeal.fault(22,0,31,2,2,-1);
        check(a.z()<0 && b.z()>0 && Math.abs(Math.hypot(a.x()-22,a.z())-7.1)<1e-6,
                "pincer leaves a radial escape");
        check(MobileLastSeal.fault(23,0,31,0,2,1).x()==9,"rim chain travels inward");
        check(MobileLastSeal.fault(4,0,31,1,2,1).x()==18,"central chain travels outward");
        for (int count : new int[]{3,4,6}) {
            double previous = 31;
            for (int slot=1;slot<count;slot+=2) {
                var left = MobileLastSeal.pincer(0,31,slot,count);
                var right = MobileLastSeal.pincer(0,31,slot+1,count);
                double radius = Math.hypot(left.x(),left.z());
                check(radius < previous && radius >= 15, "successive jaws stay in the arena");
                check(Math.abs(left.x()-right.x()) < 1e-6 && left.z() > 5 &&
                      Math.abs(left.z()+right.z()) < 1e-6, "mirrored lanes leave a central escape");
                previous = radius;
            }
            for (int i=1;i<count;i++) {
                var point=MobileLastSeal.rake(.5,31,i,count,1);
                check(Math.abs(Math.hypot(point.x(),point.z())-31*(i%2==0?.48:.88))<1e-6,
                        "scatter uses both annuli");
            }
        }
        UUID boss = new UUID(0, 4);
        var intro = new MobileLastSeal(7, boss, 50);
        List<String> beats = new ArrayList<>();
        for (long tick = 50; tick < 290; tick += 5) {
            var pose = intro.revealPose(tick).wireId();
            if (beats.isEmpty() || !beats.getLast().equals(pose)) beats.add(pose);
        }
        check(beats.equals(List.of("PHASE_TRANSITION", "CAST_CHARGE", "GROUND_SLAM",
                "SUMMON_CHANNEL", "CAST_RELEASE", "LAST_STAND_INTRO", "IDLE_BREATH")),
                "the reveal resolves before combat");
        var adaptive = new MobileLastSeal(7, boss, 0);
        adaptive.open(true, 240);
        List<MobileLastSeal.Heavy> order = new ArrayList<>();
        for (long tick = 260; tick <= 8260; tick += 500) {
            check(adaptive.tryHeavy(tick, () -> MobileLastSeal.Heavy.RINGS, order::add), "ready cast");
            adaptive.finishHeavy(tick);
        }
        check(order.get(0) == MobileLastSeal.Heavy.SWEEP && order.get(1) == MobileLastSeal.Heavy.GRAB
                && order.get(2) == MobileLastSeal.Heavy.RINGS, "formation steers after opening");
        check(order.get(3) == MobileLastSeal.Heavy.ERUPTION, "displaced cast keeps priority");
        check(order.containsAll(List.of(MobileLastSeal.Heavy.values())), "preference cannot starve the rotation");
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

        checkpointKeepsTheFormationGate(boss);
        legacyCheckpointStillResumes(boss);
    }

    /**
     * A restarted fight must reproduce the uninterrupted cast order.  Losing
     * {@code accepted} silently retires the formation response; losing
     * {@code resumeRotation} spends the displaced slot one beat early.
     */
    private static void checkpointKeepsTheFormationGate(UUID boss) {
        var uninterrupted = new MobileLastSeal(12, boss, 0L);
        check(uninterrupted.open(true, REVEAL), "fresh fight opens");
        List<String> warmup = new ArrayList<>();
        play(uninterrupted, REVEAL, 500L, warmup);
        check(warmup.stream().anyMatch(cast -> cast.endsWith(":" + MobileLastSeal.Heavy.SCATTER)),
                "the warmed fight spends the formation response: " + warmup);
        String checkpoint = uninterrupted.checkpoint(520L);
        var restarted = MobileLastSeal.resume(checkpoint, 12, 0L);
        String[] original = checkpoint.split("\\|", -1);
        String[] roundTrip = restarted.checkpoint(520L).split("\\|", -1);
        check(original.length == roundTrip.length, "checkpoint keeps its field count");
        for (int index = 0; index < original.length; index++) {
            if (index == 3) {
                continue; // resume deliberately replays the reveal stage
            }
            check(original[index].equals(roundTrip[index]), "checkpoint field " + index
                    + " did not survive the restart: " + checkpoint + " vs " + restarted.checkpoint(520L));
        }
        check("MOBILE_COMBAT".equals(original[3]) && "REVEAL".equals(roundTrip[3]),
                "restart re-runs the reveal before ground combat");
        check(restarted.open(true, REVEAL), "restart rechecks physical terrain");

        List<String> baseline = new ArrayList<>();
        play(uninterrupted, 520L, 2440L, baseline);
        List<String> again = new ArrayList<>();
        play(restarted, REVEAL, 2160L, again);

        check(!baseline.isEmpty() && baseline.size() == again.size(),
                "restarted schedule keeps every cast: " + baseline + " vs " + again);
        long offset = 520L - REVEAL;
        for (int index = 0; index < baseline.size(); index++) {
            String[] left = baseline.get(index).split(":");
            String[] right = again.get(index).split(":");
            check(left[1].equals(right[1]), "restart changed the cast order at " + index
                    + ": " + baseline + " vs " + again);
            check(Long.parseLong(left[0]) - Long.parseLong(right[0]) == offset,
                    "restart shifted the cast cadence at " + index);
        }
    }

    private static void legacyCheckpointStillResumes(UUID boss) {
        var legacy = new MobileLastSeal(13, boss, 0L);
        legacy.open(true, REVEAL);
        String resumed = "13|" + boss + "|MOBILE_COMBAT|0|0|60|0|0|0|0|0|0";
        var seal = MobileLastSeal.resume(resumed, 13, 0L);
        check(seal.open(true, REVEAL), "a v2 checkpoint still admits the fight");
        check(!seal.tryHeavy(REVEAL + 40L, ignored -> true), "v2 spacing is preserved");
        check(seal.tryHeavy(REVEAL + 60L, family -> family == MobileLastSeal.Heavy.SWEEP),
                "v2 checkpoint keeps the rotation");
        boolean rejected = false;
        try {
            MobileLastSeal.resume("13|" + boss + "|OUTCOME|0|0|60|0|0|0|0|0|0", 13, 0L);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        check(rejected, "a terminal checkpoint is refused");
        boolean ownerRejected = false;
        try {
            MobileLastSeal.resume(resumed, 14, 0L);
        } catch (IllegalArgumentException expected) {
            ownerRejected = true;
        }
        check(ownerRejected, "a foreign generation is refused");
    }

    private static final long REVEAL = MobileLastSeal.REVEAL_TICKS;

    private static void play(MobileLastSeal seal, long from, long to, List<String> casts) {
        for (long tick = from; tick <= to; tick += 20L) {
            if (seal.active() != null) {
                seal.finishHeavy(tick);
                continue;
            }
            if (seal.tryHeavy(tick, () -> MobileLastSeal.Heavy.SCATTER, ignored -> true)) {
                casts.add(tick + ":" + seal.active());
            }
        }
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
