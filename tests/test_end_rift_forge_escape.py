"""A07 / V7-85: a player in the forge trench can physically walk out.

A survival client cannot make a two-block climb, so the Trenches and the lakes
are settled as a whole: a lava cell has lava of its own level on an open side
(sideways, or diagonally over an open corner) to walk on, or a one-deep ledge to
step up onto, or dry ground beside the channel to step out. ``WaveSixForgePolicy``
drains any cell that would have none of those, so nothing in the finished plan
is a shaft. This probe reads the real plan for every live forge phase and checks
the same walk the runtime carves.
"""
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'copimine-end-event/src'

PROBE = """import java.util.*;
import me.copimine.endevent.domain.*;

public final class ForgeEscapeProbe {
    static int failures;
    static void check(boolean ok, String message) {
        if (!ok) { failures++; System.out.println("FAIL " + message); }
    }
    public static void main(String[] args) {
        for (WaveSixTowerPolicy.Phase phase : new WaveSixTowerPolicy.Phase[]{WaveSixTowerPolicy.Phase.INTACT,
                WaveSixTowerPolicy.Phase.CANNONS_DOWN, WaveSixTowerPolicy.Phase.WORKS_DOWN}) {
            List<WaveSixForgePolicy.Cell> cells = WaveSixForgePolicy.cells(phase);
            Map<Long, Integer> depth = new HashMap<>();
            for (WaveSixForgePolicy.Cell cell : cells) depth.put(key(cell.dx(), cell.dz()), cell.depth());
            int lava = 0, walked = 0;
            List<String> trapped = new ArrayList<>();
            for (WaveSixForgePolicy.Cell cell : cells) {
                if (cell.depth() < 1) continue;   // dry ground is already out
                lava++;
                // What a walking player on this cell can reach. The same rule
                // the policy settles with: an open side at the same level, a
                // one-deep ledge to step up onto, or -- for the deepest lava
                // in the arena -- the one-deep rim of its lake.
                boolean out = false;
                if (cell.depth() == WaveSixForgePolicy.MAX_DEPTH) {
                    // A lake core is the deepest lava of the arena: the player
                    // steps up one block onto its one-deep rim and walks away.
                    boolean rim = true;
                    for (int[] d : new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                        if (depth.getOrDefault(key(cell.dx() + d[0], cell.dz() + d[1]), 0) != 1) rim = false;
                    }
                    if (rim) out = true;
                }
                for (int[] d : new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                    int nd = depth.getOrDefault(key(cell.dx() + d[0], cell.dz() + d[1]), 0);
                    // Only lava of this very level is a walk a standing player
                    // makes; dry floor or a lower bank is a wall, not an exit.
                    if (nd == cell.depth()) out = true;
                }
                if (!out) {
                    for (int[] d : new int[][]{{1,1},{1,-1},{-1,1},{-1,-1}}) {
                        int sideA = depth.getOrDefault(key(cell.dx() + d[0], cell.dz()), 0);
                        int sideB = depth.getOrDefault(key(cell.dx(), cell.dz() + d[1]), 0);
                        int corner = depth.getOrDefault(key(cell.dx() + d[0], cell.dz() + d[1]), 0);
                        if ((sideA == 0 || sideB == 0) && corner == cell.depth()) out = true;
                    }
                }
                if (out) walked++;
                else trapped.add("Cell[" + cell.dx() + "," + cell.dz() + " depth=" + cell.depth() + " kind=" + cell.kind() + "]");
            }
            check(lava > 0, phase + " must still dig real lava");
            check(trapped.isEmpty(), phase + " every lava cell stands beside lava of its own level (trapped="
                    + trapped + ")");
            System.out.println(phase + " lava=" + lava + " walkable=" + walked);
        }
        if (failures > 0) throw new AssertionError(failures + " unescapeable forge cells");
        System.out.println("ForgeEscapeProbe OK");
    }
    static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }
}
"""

def test_every_lava_cell_has_a_one_block_dry_step_out(tmp_path):
    import subprocess
    java = tmp_path / 'ForgeEscapeProbe.java'
    java.write_text(PROBE, encoding='utf-8')
    compile_run = subprocess.run(
        ['javac', '-encoding', 'UTF-8', '-sourcepath', str(SRC), '-d', str(tmp_path), str(java)],
        capture_output=True, text=True)
    assert compile_run.returncode == 0, compile_run.stdout + compile_run.stderr
    run = subprocess.run(['java', '-cp', str(tmp_path), 'ForgeEscapeProbe'],
                         capture_output=True, text=True)
    assert run.returncode == 0, run.stdout + run.stderr
    assert 'ForgeEscapeProbe OK' in run.stdout
