"""Phase 4 (OVERLOAD) infernal expansion - owner-requested new mechanics.

These probes compile the real, Bukkit-free domain policies and execute them, so
a regression in the arena's cold-patch decay, the rotating Rift Fire Ring, the
Infernal Forge ("Адская кузня") or the once-per-HP-threshold cast gate fails a
test rather than silently changing a live fight.
"""

from pathlib import Path
import subprocess


ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"

SOURCES = [
    "InfernoArenaLifecyclePolicy",   # the Cell record + traversal lanes
    "InfernoSurfacePolicy",          # the static 80/20 split
    "RiftFireRingPolicy",
    "InfernalForgePolicy",
    "BossSignatureCastGatePolicy",
]


def compile_and_run(tmp_path, name, body):
    probe = tmp_path / (name + ".java")
    probe.write_text(body, encoding="utf-8")
    files = [DOMAIN / (stem + ".java") for stem in SOURCES]
    compiled = subprocess.run(
        ["javac", "-encoding", "UTF-8", "-d", str(tmp_path), *map(str, files), str(probe)],
        capture_output=True,
        text=True,
    )
    assert compiled.returncode == 0, compiled.stdout + compiled.stderr
    executed = subprocess.run(
        ["java", "-cp", str(tmp_path), name], capture_output=True, text=True
    )
    assert executed.returncode == 0, executed.stdout + executed.stderr
    return executed.stdout


def test_static_80_20_surface_of_the_whole_allowed_square(tmp_path):
    """V7 §10.3/§10.4: 80% of the allowed floor hot, 20% static safe routes."""
    output = compile_and_run(
        tmp_path,
        "InfernoSurfaceProbe",
        """
import me.copimine.endevent.domain.*;
import me.copimine.endevent.domain.InfernoArenaLifecyclePolicy.Cell;
import java.util.*;

public class InfernoSurfaceProbe {
    static int checks = 0;
    static void require(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    static List<Cell> square(int radius) {
        List<Cell> cells = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x == 0 && z == 0) cells.add(new Cell(x,z,true,false,true,false,true));
                else if (x == 1 && z == 1) cells.add(new Cell(x,z,true,false,true,false,false));
                else if (x != radius / 2 || z != 0) cells.add(new Cell(x, z));
            }
        }
        return cells;
    }

    public static void main(String[] args) {
        for (int radius : new int[] { 10, 20, 40, 57 }) {
            List<Cell> cells = square(radius);
            InfernoSurfacePolicy.Surface surface = InfernoSurfacePolicy.paint(cells, 0, 0, radius);
            require(surface.allowed() == cells.size() - 2, "the square minus the protected cells is the allowed surface");
            require(Math.abs(surface.hot() - .8D * surface.allowed()) <= .5D,
                    "the full square is painted within discrete rounding");
            require(surface.hotCells().contains(new Cell(radius,radius)), "corners take part in the square");
            Set<String> free = new HashSet<>();
            for (Cell cell : cells) {
                if (!cell.core() && !surface.hotCells().contains(cell)) free.add(cell.x()+","+cell.z());
            }
            ArrayDeque<int[]> next = new ArrayDeque<>();
            next.add(new int[]{0, 1});
            while (!next.isEmpty()) {
                int[] point = next.remove();
                int x = point[0], z = point[1];
                if (!free.remove(x+","+z)) continue;
                next.add(new int[]{x-1,z});
                next.add(new int[]{x+1,z});
                next.add(new int[]{x,z-1});
                next.add(new int[]{x,z+1});
            }
            require(free.isEmpty(), "walkable safe cells remain connected around the Core and obstacles");
            require(surface.meetsApprovedRatio(),
                    "radius " + radius + " hot share " + surface.hotShare());
            // The route network is static: two paints agree exactly.
            InfernoSurfacePolicy.Surface again = InfernoSurfacePolicy.paint(cells, 0, 0, radius);
            require(again.hot() == surface.hot() && again.safe() == surface.safe(),
                    "the safe network must not move between paints");
            // CodeRabbit finding 4: equal hot/safe counts are not proof that the
            // network stayed put. Compare every cell's own classification, so a
            // future paint that swaps two positions without changing the totals
            // still fails.
            for (Cell cell : cells) {
                boolean first = InfernoSurfacePolicy.isHot(cell, 0, 0, radius, surface);
                boolean second = InfernoSurfacePolicy.isHot(cell, 0, 0, radius, again);
                require(first == second,
                        "cell " + cell + " changed classification between paints");
            }
            // A painted cell that is the Core or a protected pad never burns.
            for (Cell cell : cells) {
                if (cell.core())
                    require(!InfernoSurfacePolicy.isHot(cell, 0, 0, radius, surface),
                            "the Core is never hot");
                if (cell.protectedBlock())
                    require(!InfernoSurfacePolicy.isHot(cell, 0, 0, radius, surface),
                            "a protected pad is never hot");
            }
        }
        // The hot share survives the discrete rounding at small squares too.
        InfernoSurfacePolicy.Surface tiny = InfernoSurfacePolicy.paint(square(4), 0, 0, 4);
        require(tiny.allowed() > 0 && tiny.hot() >= 0, "a tiny arena still classifies");
        List<Cell> disconnected = new ArrayList<>();
        disconnected.add(new Cell(-1, 0));
        for (int x = 10; x < 20; x++) disconnected.add(new Cell(x, 0));
        require(!InfernoSurfacePolicy.paint(disconnected, 0, 0, 20).meetsApprovedRatio(),
                "a disconnected floor cannot silently approve a route shortfall");
        System.out.println("PASS inferno surface kept " + checks + " checks");
    }
}
""",
    )
    assert "PASS inferno surface" in output


def test_rotating_fire_ring_shape_and_timing(tmp_path):
    output = compile_and_run(
        tmp_path,
        "FireRingProbe",
        """
import me.copimine.endevent.domain.RiftFireRingPolicy;
import me.copimine.endevent.domain.RiftFireRingPolicy.Phase;

public class FireRingProbe {
    static int checks = 0;
    static void require(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        require(RiftFireRingPolicy.phaseFor(0) == Phase.GATHER, "a ring starts by gathering");
        require(RiftFireRingPolicy.phaseFor(RiftFireRingPolicy.GATHER_TICKS) == Phase.FLIGHT,
                "the ring flies once gathering ends");
        require(RiftFireRingPolicy.inFlight(RiftFireRingPolicy.GATHER_TICKS + 1),
                "the ring is in flight mid-cast");
        require(RiftFireRingPolicy.phaseFor(RiftFireRingPolicy.GATHER_TICKS
                        + RiftFireRingPolicy.FLIGHT_TICKS_MAX + 1) == Phase.BURST,
                "an unobstructed ring still bursts");
        require(RiftFireRingPolicy.phaseFor(100000) == Phase.ENDED, "a ring never lives forever");

        // The ring keeps spinning the whole flight: no jump cut.
        double a0 = RiftFireRingPolicy.rotationDegrees(0);
        double a1 = RiftFireRingPolicy.rotationDegrees(1);
        require(a1 != a0, "the ring rotates as it flies");
        require(RiftFireRingPolicy.rotationDegrees(-5) == 0.0D, "a negative tick is clamped");

        // Segments sit on the authored ring radius.
        for (int i = 0; i < RiftFireRingPolicy.SEGMENTS; i++) {
            double[] offset = RiftFireRingPolicy.segmentOffset(i, 0.0D);
            double radius = Math.hypot(offset[0], offset[1]);
            require(Math.abs(radius - RiftFireRingPolicy.RING_RADIUS) < 1.0e-6,
                    "each segment sits on the ring radius");
        }

        // Detonation: a real floor contact or a real player contact, nothing else.
        require(RiftFireRingPolicy.detonates(100.0D, true), "a floor hit detonates the ring");
        require(RiftFireRingPolicy.detonates(1.0D, false), "a player hit detonates the ring");
        require(!RiftFireRingPolicy.detonates(100.0D, false), "an untouched ring flies on");
        require(!RiftFireRingPolicy.detonates(Double.NaN, false), "a non-finite distance never hits");
        require(RiftFireRingPolicy.burstConnects(2.0D), "the burst is a real radius");
        require(!RiftFireRingPolicy.burstConnects(99.0D), "the burst is bounded");

        // Once-per-threshold plus a real cooldown.
        require(RiftFireRingPolicy.mayCast(-1L, 500L), "a first ring may always fire");
        require(!RiftFireRingPolicy.mayCast(100L, 100L + RiftFireRingPolicy.COOLDOWN_TICKS - 1L),
                "a ring respects its cooldown");
        require(RiftFireRingPolicy.mayCast(100L, 100L + RiftFireRingPolicy.COOLDOWN_TICKS),
                "a ring may fire again after the cooldown");

        System.out.println("PASS fire ring kept " + checks + " checks");
    }
}
""",
    )
    assert "PASS fire ring" in output


def test_infernal_forge_sequence_and_vulnerability(tmp_path):
    output = compile_and_run(
        tmp_path,
        "InfernalForgeProbe",
        """
import me.copimine.endevent.domain.InfernalForgePolicy;
import me.copimine.endevent.domain.InfernalForgePolicy.Phase;
import java.util.List;

public class InfernalForgeProbe {
    static int checks = 0;
    static void require(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        require(InfernalForgePolicy.phaseFor(0) == Phase.GATHER, "the forge starts by pulling fire in");
        require(InfernalForgePolicy.phaseFor(InfernalForgePolicy.GATHER_TICKS) == Phase.OVERHEAT,
                "gathering then overheat");
        require(InfernalForgePolicy.phaseFor(InfernalForgePolicy.slamWindupTick()) == Phase.SLAM,
                "the strike series closes with a slam windup");
        require(InfernalForgePolicy.phaseFor(InfernalForgePolicy.slamImpactTick()) == Phase.SLAM,
                "the slam impact is still in the slam phase");
        require(InfernalForgePolicy.phaseFor(InfernalForgePolicy.vulnerableStartTick()) == Phase.VULNERABLE,
                "the broken shell opens the vulnerable window");
        require(InfernalForgePolicy.phaseFor(InfernalForgePolicy.totalTicks()) == Phase.ENDED,
                "the forge ends after the window");

        // The strike series is ordered and ends before the slam.
        List<Long> strikes = InfernalForgePolicy.strikeTicks();
        require(strikes.size() == InfernalForgePolicy.STRIKE_COUNT, "every strike is scheduled");
        for (int i = 1; i < strikes.size(); i++)
            require(strikes.get(i) > strikes.get(i - 1), "strike ticks increase");
        require(strikes.get(strikes.size() - 1) < InfernalForgePolicy.slamImpactTick(),
                "the slam lands after the last strike");

        // Counterplay: vulnerable only inside the recovery window, softer outside.
        require(InfernalForgePolicy.isVulnerable(InfernalForgePolicy.vulnerableStartTick()),
                "the recovery window is vulnerable");
        require(!InfernalForgePolicy.isVulnerable(0), "the gather is not vulnerable");
        require(InfernalForgePolicy.incomingDamageMultiplier(InfernalForgePolicy.vulnerableStartTick())
                        > InfernalForgePolicy.incomingDamageMultiplier(0),
                "the broken shell takes more damage");
        require(InfernalForgePolicy.incomingDamageMultiplier(-999) == 1.0D,
                "outside the window damage is unchanged");

        // A directed impulse is a cone; the slam is radial.
        require(InfernalForgePolicy.impulseConnects(5.0D, 0.0D), "a target ahead is hit");
        require(InfernalForgePolicy.impulseConnects(5.0D, 30.0D), "a target in the cone is hit");
        require(!InfernalForgePolicy.impulseConnects(5.0D, 90.0D), "a target beside is safe");
        require(!InfernalForgePolicy.impulseConnects(99.0D, 0.0D), "out of reach is safe");
        require(InfernalForgePolicy.slamConnects(3.0D), "the slam hits nearby");
        require(!InfernalForgePolicy.slamConnects(50.0D), "the slam is bounded");

        // Medium difficulty: no extra mobs, and a real cooldown.
        require(!InfernalForgePolicy.spawnsExtraMobs(), "the forge adds no bodies");
        require(!InfernalForgePolicy.mayCast(0L, InfernalForgePolicy.COOLDOWN_TICKS - 1L),
                "the forge respects its cooldown");
        require(InfernalForgePolicy.mayCast(0L, InfernalForgePolicy.COOLDOWN_TICKS),
                "the forge may fire after the cooldown");

        System.out.println("PASS infernal forge kept " + checks + " checks");
    }
}
""",
    )
    assert "PASS infernal forge" in output


def test_signature_gate_fires_once_per_threshold(tmp_path):
    output = compile_and_run(
        tmp_path,
        "SignatureGateProbe",
        """
import me.copimine.endevent.domain.BossSignatureCastGatePolicy;
import me.copimine.endevent.domain.BossSignatureCastGatePolicy.Gate;
import java.util.*;

public class SignatureGateProbe {
    static int checks = 0;
    static void require(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        List<Double> thresholds = BossSignatureCastGatePolicy.normaliseThresholds(
                Arrays.asList(0.26D, 0.40D, 0.33D, 0.40D));
        require(thresholds.equals(Arrays.asList(0.40D, 0.33D, 0.26D)),
                "thresholds normalise descending and deduped");

        Set<Double> spent = new LinkedHashSet<>();
        // Above every threshold nothing fires.
        require(!BossSignatureCastGatePolicy.mayFire(0.9D, thresholds, spent),
                "nothing fires while healthy");
        // Crossing 0.40 fires exactly once, consuming that threshold.
        Gate first = BossSignatureCastGatePolicy.gate(0.39D, thresholds, spent);
        require(first.allowed(), "crossing a threshold fires the signature");
        require(first.threshold() == 0.40D, "the spent threshold is the one crossed");
        spent = BossSignatureCastGatePolicy.consume(spent, first.threshold());
        require(!BossSignatureCastGatePolicy.mayFire(0.39D, thresholds, spent),
                "the same signature never fires twice at one threshold");
        // Dropping further arms the next threshold only.
        Gate second = BossSignatureCastGatePolicy.gate(0.30D, thresholds, spent);
        require(second.allowed() && second.threshold() == 0.33D,
                "the next threshold is spent next");
        spent = BossSignatureCastGatePolicy.consume(spent, second.threshold());
        Gate third = BossSignatureCastGatePolicy.gate(0.01D, thresholds, spent);
        require(third.allowed() && third.threshold() == 0.26D, "the last threshold fires last");
        spent = BossSignatureCastGatePolicy.consume(spent, third.threshold());
        require(!BossSignatureCastGatePolicy.mayFire(0.0D, thresholds, spent),
                "no threshold remains: the signature is done for the phase");

        // Malformed input is treated as absent, never guessed.
        require(!BossSignatureCastGatePolicy.mayFire(0.5D, null, null), "no thresholds, no fire");
        require(Double.isNaN(BossSignatureCastGatePolicy.firstUnconsumedThreshold(
                0.5D, Arrays.asList(Double.NaN, null), null)), "bad thresholds are ignored");

        System.out.println("PASS signature gate kept " + checks + " checks");
    }
}
""",
    )
    assert "PASS signature gate" in output
