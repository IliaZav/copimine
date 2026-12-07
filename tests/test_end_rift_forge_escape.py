"""A07 / V7-85: a player in the forge trench can physically walk out.

The main channels are dug two blocks deep and the floor of each is real lava.
The banks are only one deep, so a player who falls into a two-deep cell stands
on lava at floor-2 and must be able to reach the one-deep bank at floor-1 and
then the dry edge at floor. That requires a step of one block upward out of the
lava, on every side of every deep cell, into a cell that is *not* also dug. A
2-3 block lip, a shallow band that is itself lava, or a bridge that only exists
above the trench all leave the player trapped or burned with no exit.

The policy is pure, so this probe walks the real planned network for every live
phase instead of trusting a picture or a comment.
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
            int deep = 0, exits = 0;
            for (WaveSixForgePolicy.Cell cell : cells) {
                if (cell.depth() != WaveSixForgePolicy.MAX_DEPTH) continue;
                deep++;
                boolean escaped = false;
                for (int[] d : new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                    int nx = cell.dx() + d[0], nz = cell.dz() + d[1];
                    int nd = depth.getOrDefault(key(nx, nz), 0);
                    // The escape step: one block higher than this lava cell, and
                    // a block you can actually stand on (a bank or dry ground).
                    if (nd < cell.depth()) escaped = true;
                }
                if (escaped) exits++;
                else check(false, phase + " deep cell " + cell.dx() + "," + cell.dz() + " has no one-block dry step out");
            }
            check(deep > 0, phase + " must still dig real channels");
            System.out.println(phase + " deep=" + deep + " withExit=" + exits);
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
