"""V7-63: a player hit must take a plausible share of the real boss pool.

Owner symptom: the boss appeared to lose ~1 HP per hit. This probe pins the
whole accepted-hit arithmetic with the production policies and the live pool
size measured on the server (maxHealth 20000 for the current party ladder).
"""
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"


def test_accepted_hit_damage_is_not_a_single_point(tmp_path):
    probe = tmp_path / "BossHitScaleProbe.java"
    probe.write_text(r'''
import me.copimine.endevent.domain.*;

public class BossHitScaleProbe {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        // Live pool observed on the server for the current party (20000 HP).
        double max = 20000.0D;
        // A netherite sword player hit: Bukkit final damage sits in the 6..12
        // band for the event's damage sources.
        double finalDamage = 9.0D;
        var hit = BossHitClassificationPolicy.classify(
                false, false, false, true, finalDamage, 1.0D);
        check(hit.healthDamage() == finalDamage, "classification scaled a plain hit");

        var result = BossRealHealthDamagePolicy.apply(max * 0.75D,
                hit.healthDamage(), 1.0D, max);
        check(result.applied() && result.appliedDamage() == finalDamage,
                "accepted hit did not keep its final damage");

        // The real pool must be the ladder value, never a per-hit cap.
        double ladder = BossHealthPolicy.maxHealthForPlayers(4);
        check(ladder >= 6000.0D && ladder <= BossScalingPolicy.HP_CAP,
                "party ladder pool left the approved 6000..20000 band");

        // Last Seal melee fury is the only authored damage multiplier: x1,5.
        check(CocoonFallPolicy.acceptedDamageMultiplier(CocoonFallPolicy.Stage.MELEE_FURY) == 1.5D,
                "melee fury multiplier changed");
        check(CocoonFallPolicy.acceptedDamageMultiplier(CocoonFallPolicy.Stage.COCOONED) == 1.0D,
                "cocoon stage gained an unintended multiplier");
    }
}
''', encoding="utf-8")
    files = [DOMAIN / (name + ".java") for name in (
        "BossHitClassificationPolicy", "BossRealHealthDamagePolicy", "BossHealthPolicy",
        "BossScalingPolicy", "CocoonFallPolicy", "ImmuneFeedbackPolicy",
        "BossDamagePolicy", "EndRiftAiPolicy", "BossPhase", "BossPhasePolicy",
    ) if (DOMAIN / (name + ".java")).exists()]
    result = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
                             *map(str, files), str(probe)], capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
    result = subprocess.run(["java", "-cp", str(tmp_path), "BossHitScaleProbe"],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
