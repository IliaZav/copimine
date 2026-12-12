"""V7 §10.4 — the super geyser is a big ROUND eruption, not a 10x10 square.

The specification fixes the super eruption's working profile as a 16-block
diameter (radius 8) round column, 16-20 blocks tall, while ordinary eruptions
may still be 3x3/4x4 squares. This probe compiles the real policy and executes
it so a regression to the retired square carve-out fails here instead of in a
live fight.
"""

from pathlib import Path
import subprocess


ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"


def test_super_geyser_is_round_with_a_16_block_diameter(tmp_path):
    probe = tmp_path / "SuperGeyserProbe.java"
    probe.write_text(r'''
import me.copimine.endevent.domain.RiftFractureEruptionPolicy;
import me.copimine.endevent.domain.RiftFractureEruptionPolicy.Footprint;

public class SuperGeyserProbe {
    static int checks = 0;
    static void require(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        // V7 §10.4: radius 8 for every seed, i.e. a 16-block diameter.
        for (long seed = 0; seed < 32; seed++) {
            require(Footprint.SUPER.radius(seed) == 8.0D,
                    "the super geyser radius must be 8 (16 across)");
        }
        // The super is round: a corner of its bounding square is outside.
        require(!Footprint.SUPER.contains(6.0D, 6.0D, Footprint.SUPER.radius(0L)),
                "the super footprint must not be a square carve-out");
        require(Footprint.SUPER.contains(0.0D, 8.0D, Footprint.SUPER.radius(0L)),
                "the round super reaches its full radius");
        require(!Footprint.SUPER.isSquare(), "the super geyser is round");
        require(Footprint.SQUARE.isSquare(), "ordinary square eruptions stay square");
        require(!Footprint.ROUND.isSquare(), "ordinary round eruptions stay round");

        // 16-20 block column for the super, 8-12 for the ordinary one.
        require(RiftFractureEruptionPolicy.MIN_SUPER_GEYSER_HEIGHT >= 16.0D
                        && RiftFractureEruptionPolicy.MAX_SUPER_GEYSER_HEIGHT >= 20.0D,
                "the super column is 16-20 blocks tall");

        var stage = RiftFractureEruptionPolicy.Stage.rapid(0L, 0L, 0, Footprint.SUPER);
        // A player at the centre needs a walking exit, plus reaction time.
        require((stage.warningTicks(0) - 8) * .2155D >= Footprint.SUPER_RADIUS + .3D,
                "a player must be able to leave the full super radius");
        for (int count : new int[]{2, 5, 10, 11, 20}) {
            int gap = RiftFractureEruptionPolicy.rapidBatchGap(count);
            require(gap >= 30 && gap <= 50 && gap % 5 == 0, "V7 batch gap");
        }
        for (long cluster : new long[]{-1L, 0L}) {
            long interval = RiftFractureEruptionPolicy.SUPER_INTERVAL_TICKS;
            long first = 0, next = 0;
            while (first <= 360 && !RiftFractureEruptionPolicy.superDue(first, -interval/2, cluster))
                first += 5;
            while (next <= 800 && !RiftFractureEruptionPolicy.superDue(first + next, first, cluster))
                next += 5;
            require(first >= 240 && first <= 360, "first super in 12..18s");
            require(next >= 600 && next <= 800, "super cooldown in 30..40s");
        }
        var square = Footprint.SQUARE;
        var widths = new java.util.HashSet<Integer>();
        for (int i=0; i<512; i++) {
            double radius = square.radius(i);
            double center = square.centerOffset(i);
            int cells = 0;
            for (int x=-3; x<=3; x++) for (int z=-3; z<=3; z++)
                if (square.contains(x+.5-center, z+.5-center, radius)) cells++;
            require(cells==9 || cells==16, "square tiles aligned to blocks");
            widths.add(cells);
        }
        require(widths.size()==2, "both 3x3 and 4x4 must be reachable");
        double peak = stage.geyserHeight(stage.eruptionTick());
        require(peak >= 16.0D && peak <= 20.0D,
                "the super eruption peaks inside 16-20 blocks, got " + peak);
        var ordinary = RiftFractureEruptionPolicy.Stage.rapid(0L, 0L, 0, Footprint.ROUND);
        double ordinaryPeak = ordinary.geyserHeight(ordinary.eruptionTick());
        require(ordinaryPeak >= 8.0D && ordinaryPeak <= 12.0D,
                "the ordinary eruption stays 8-12 blocks, got " + ordinaryPeak);
        require(peak > ordinaryPeak, "the super is bigger than an ordinary geyser");

        System.out.println("PASS super geyser kept " + checks + " checks");
    }
}
''', encoding="utf-8")
    files = [DOMAIN / "RiftFractureEruptionPolicy.java"]
    compiled = subprocess.run(
        ["javac", "-encoding", "UTF-8", "-d", str(tmp_path), *map(str, files), str(probe)],
        capture_output=True, text=True,
    )
    assert compiled.returncode == 0, compiled.stdout + compiled.stderr
    executed = subprocess.run(["java", "-cp", str(tmp_path), "SuperGeyserProbe"],
                              capture_output=True, text=True)
    assert executed.returncode == 0, executed.stdout + executed.stderr
    assert "PASS super geyser" in executed.stdout
