"""V7-63: a sword sweep must not be worth a flat 1 HP on the Guardian.

Live server evidence (2026-11-30, latest.log): every plain ``ENTITY_ATTACK``
carried 94..141 damage while every ``ENTITY_SWEEP_ATTACK`` carried
``raw=1.0 final=1.0 applied=1.0``. Vanilla grants swept targets one point; the
boss models the attacker's real weapon share instead.
"""
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"


def test_sweep_damage_uses_the_weapon_profile(tmp_path):
    probe = tmp_path / "BossSweepDamageProbe.java"
    probe.write_text(r'''
import me.copimine.endevent.domain.BossSweepDamagePolicy;

public class BossSweepDamageProbe {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static boolean near(double a, double b) { return Math.abs(a - b) < 1.0E-9D; }

    public static void main(String[] args) {
        // The live profile: netherite sword hits for 94, the sweep reported 1.0.
        double resolved = BossSweepDamagePolicy.sweepDamage(94.0D, 1.0D, 1.0D);
        check(near(resolved, 94.0D * BossSweepDamagePolicy.VANILLA_SWEEP_RATIO),
                "a full-strength sweep did not scale with the weapon");

        // A half-charged click keeps its own strength share.
        double partial = BossSweepDamagePolicy.sweepDamage(94.0D, 0.5D, 1.0D);
        check(partial < resolved && partial > 1.0D, "attack strength was ignored");

        // Never invent damage the server would not grant.
        check(near(BossSweepDamagePolicy.sweepDamage(0.0D, 1.0D, 1.0D), 1.0D),
                "missing weapon profile fabricated damage");
        check(near(BossSweepDamagePolicy.sweepDamage(Double.NaN, 1.0D, 3.0D), 3.0D),
                "non-finite profile disturbed the reported value");
        check(near(BossSweepDamagePolicy.sweepDamage(94.0D, Double.NaN, 1.0D),
                94.0D * BossSweepDamagePolicy.VANILLA_SWEEP_RATIO),
                "an absent strength reading should read as a full swing");

        // A hit already worth more than the authored share is never reduced.
        check(near(BossSweepDamagePolicy.sweepDamage(2.0D, 1.0D, 50.0D), 50.0D),
                "the policy reduced an existing legal hit");

        // Bounded and finite for absurd inputs.
        double huge = BossSweepDamagePolicy.sweepDamage(1.0E9D, 4.0D, 1.0D);
        check(Double.isFinite(huge) && huge > 0.0D, "strength was not clamped");
    }
}
''', encoding="utf-8")
    policy = DOMAIN / "BossSweepDamagePolicy.java"
    result = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
                             str(policy), str(probe)], capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
    result = subprocess.run(["java", "-cp", str(tmp_path), "BossSweepDamageProbe"],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
