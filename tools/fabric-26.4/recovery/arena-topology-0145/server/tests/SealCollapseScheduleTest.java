import me.copimine.fabric.event.SealCollapseSchedule;

public final class SealCollapseScheduleTest {
    public static void main(String[] args) {
        int[] beats = {120,132,142,146,153,161,193,204};
        for (int i = 0; i < 8; i++) {
            check(SealCollapseSchedule.targetRibs(beats[i] - 1) == i);
            check(SealCollapseSchedule.targetRibs(beats[i]) == i + 1);
        }
        for (int t = -32; t <= 272; t++) {
            int wire = SealCollapseSchedule.countInputAge(t);
            check(Math.max(0, Math.min(8, (wire - 108)*8/96)) == SealCollapseSchedule.targetRibs(t));
        }
        check(SealCollapseSchedule.targetRibs(Integer.MIN_VALUE) == 0);
        check(SealCollapseSchedule.targetRibs(Integer.MAX_VALUE) == 8);
        System.out.println("SEAL_COLLAPSE_CONTRACT_PASS eightMonotoneBeats=true endpoints120_204=true exactOldCallAdapter=true");
    }
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
}
