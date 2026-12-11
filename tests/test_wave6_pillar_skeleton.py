"""Wave 6 elite pillar skeleton: the only skeleton-on-a-pillar mechanic.

The master rebuild puts one elite marksman on top of the final pillar. It must
move, fire two distinguishable modelled volleys, stay killable, and drop to the
floor when its pillar collapses instead of becoming an unreachable orphan.
These assertions execute the production policy.
"""
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / 'copimine-end-event/src/me/copimine/endevent/domain'

PROBE = r'''
import me.copimine.endevent.domain.RiftRamPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy.Ability;
public class PillarSkeletonProbe {
  static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
  static boolean unit(double[] v) {
    return Math.abs(Math.hypot(v[0], v[1]) - 1.0D) < 1e-9;
  }
  public static void main(String[] args) {
    // --- the two abilities are distinguishable and both are really used ----
    check(WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_ARROWS == 3, "the triple shot fires three");
    check(WaveSixPillarSkeletonPolicy.BONE_RAIN_ARROWS >= 1, "the second ability fires something");
    check(WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_COOLDOWN_TICKS
            != WaveSixPillarSkeletonPolicy.BONE_RAIN_COOLDOWN_TICKS,
            "the two abilities must not share one timer");

    // --- no target means no cast, whatever the cooldowns say --------------
    check(WaveSixPillarSkeletonPolicy.nextAbility(500, 0, 0, 0, 0, false, 12.0D) == Ability.NONE,
            "an untargeted skeleton never fires");
    check(WaveSixPillarSkeletonPolicy.nextAbility(-1, 0, 0, 0, 0, true, 12.0D) == Ability.NONE,
            "a negative tick never fires");

    // --- the three §6.7 modes are gated independently ----------------------
    check(WaveSixPillarSkeletonPolicy.nextAbility(0, -1, -1, -1, -1, true, 12.0D) == Ability.RUPTURE_ARROW,
            "a fresh skeleton in reach opens with the heavy rupture bolt");
    check(WaveSixPillarSkeletonPolicy.nextAbility(0, -1, -1, -1, -1, true, 5.0D) == Ability.SKY_HAIL,
            "out of bolt range it opens with the sky hail");
    check(WaveSixPillarSkeletonPolicy.nextAbility(
            WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_COOLDOWN_TICKS - 1, 0, 0, 0, 0, true, 5.0D) == Ability.NONE,
            "nothing fires inside every cooldown");
    check(WaveSixPillarSkeletonPolicy.nextAbility(
            WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_COOLDOWN_TICKS, 0, 0, 0, 0, true, 5.0D) == Ability.TRIPLE_SHOT,
            "the triple shot takes over when the heavier modes are spent");
    // §6.7: the hail is 18-30 arrows in three separated volleys inside 10x10.
    for (int roster = 1; roster <= 12; roster++) {
      int arrows = WaveSixPillarSkeletonPolicy.skyHailArrows(roster);
      check(arrows >= 18 && arrows <= 30, "the hail keeps an 18-30 arrow budget");
      check(arrows % 3 == 0, "the budget divides into three volleys");
      check(WaveSixPillarSkeletonPolicy.skyHailOffsets(arrows).length == arrows,
              "every hail arrow has a landing slot");
    }
    check(WaveSixPillarSkeletonPolicy.RUPTURE_RADIUS >= 4.0D, "the bolt has a real AoE radius");
    check(WaveSixPillarSkeletonPolicy.SKY_HAIL_MAX_HITS_PER_PLAYER == 1,
            "density can never multiply the damage of one body");

    // --- every fired direction is a real unit vector ----------------------
    double[][] triple = WaveSixPillarSkeletonPolicy.tripleShotDirections(0.0D, 1.0D);
    check(triple.length == WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_ARROWS, "triple shot width");
    for (double[] d : triple) check(unit(d), "triple shot direction is normalised");
    // The centre arrow of an odd spread points straight at the target.
    check(Math.abs(triple[1][0]) < 1e-9 && Math.abs(triple[1][1] - 1.0D) < 1e-9,
            "the middle arrow aims exactly at the target");
    // The fan is symmetric about the aim: the two flanking arrows diverge to
    // opposite sides, and by exactly the same amount.
    check(triple[0][0] * triple[2][0] < 0, "the flanking arrows fan to both sides");
    check(Math.abs(triple[0][0] + triple[2][0]) < 1e-9, "the fan is symmetric about the aim");

    // A real drop: the rain volley is spawned high above the target and falls,
    // so its policy output is a horizontal landing pattern, not a unit fan.
    check(WaveSixPillarSkeletonPolicy.BONE_RAIN_HEIGHT > 0.0D,
            "the rain volley spawns above the target");
    check(WaveSixPillarSkeletonPolicy.BONE_RAIN_SPEED > 0.0D,
            "the rain volley is pushed downward from the first tick");
    double[][] bone = WaveSixPillarSkeletonPolicy.boneRainOffsets();
    check(bone.length == WaveSixPillarSkeletonPolicy.BONE_RAIN_ARROWS, "bone rain width");
    // The first arrow lands on the victim; the rest bracket it inside the
    // spread radius, so stepping out of the centre is the counterplay.
    check(Math.abs(bone[0][0]) < 1e-9 && Math.abs(bone[0][1]) < 1e-9,
            "the first rain arrow lands on the target");
    boolean offCentre = false;
    for (double[] o : bone) {
      double r = Math.hypot(o[0], o[1]);
      check(r <= WaveSixPillarSkeletonPolicy.BONE_RAIN_SPREAD + 1e-9,
              "every rain arrow stays inside the landing spread");
      if (r > 1e-9) offCentre = true;
    }
    check(offCentre, "the rain volley brackets the target instead of stacking on it");
    check(WaveSixPillarSkeletonPolicy.BONE_RAIN_ARROWS
            != WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_ARROWS
            || WaveSixPillarSkeletonPolicy.BONE_RAIN_SPREAD
                    != WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_SPREAD_DEGREES,
            "the two volleys must not have the same silhouette");

    // --- a degenerate aim must not fire into the skeleton itself ----------
    double[][] onSpot = WaveSixPillarSkeletonPolicy.spread(0.0D, 0.0D, 3, 7.0D);
    check(onSpot.length == 0, "a zero-length aim produces no arrows");
    check(WaveSixPillarSkeletonPolicy.spread(Double.NaN, 0.0D, 3, 7.0D).length == 0,
            "a non-finite aim produces no arrows");
    check(WaveSixPillarSkeletonPolicy.spread(0.0D, 1.0D, 0, 7.0D).length == 0,
            "asking for zero arrows yields zero");

    // --- it moves instead of standing still ------------------------------
    check(WaveSixPillarSkeletonPolicy.shouldReposition(0, -1), "a new skeleton picks a spot");
    check(!WaveSixPillarSkeletonPolicy.shouldReposition(
            WaveSixPillarSkeletonPolicy.REPOSITION_TICKS - 1, 0), "it holds briefly");
    check(WaveSixPillarSkeletonPolicy.shouldReposition(
            WaveSixPillarSkeletonPolicy.REPOSITION_TICKS, 0), "then it moves");
    check(!WaveSixPillarSkeletonPolicy.shouldReposition(-5, 0), "a negative tick never repositions");
    // Patrol stays on the platform.
    for (int step = 0; step < 64; step++) {
      double[] off = WaveSixPillarSkeletonPolicy.patrolOffset(step);
      double r = Math.hypot(off[0], off[1]);
      check(r <= WaveSixPillarSkeletonPolicy.PATROL_RADIUS + 1e-9, "patrol stays on the platform");
      check(r > 0.0D, "patrol actually displaces");
    }
    // The real shaft uses floor(center - halfWidth) and spans 2 * halfWidth
    // columns. From the selected side, an arrow aimed at the torso can stay
    // on that side of the solid volume all the way from a floor-level player.
    for (int impact = RiftRamPolicy.MINOR_PILLARS; impact < RiftRamPolicy.REQUIRED_IMPACTS; impact++) {
      double half = RiftRamPolicy.pillarColliderHalfWidth(impact);
      double top = RiftRamPolicy.pillarPlatformHeight(impact);
      double deck = WaveSixPillarSkeletonPolicy.platformDeckWidth(impact) / 2D;
      for (double[] player : new double[][]{{9, 0}, {-9, 0}, {0, 9}, {0, -9}, {8, -8}}) {
        for (double center : new double[]{0D, .5D, .99D}) {
          double[] perch = WaveSixPillarSkeletonPolicy.firingPerch(center, center, player[0], player[1], impact);
          check(WaveSixPillarSkeletonPolicy.onPlatform(perch[0], top, perch[1], impact), "owned firing perch");
          check(Math.hypot(perch[0], perch[1]) + .42D <= deck, "the full skeleton fits on the deck");
          double min = Math.floor(center - half);
          double max = min + 2D * half;
          for (int n = 0; n <= 20; n++) {
            double progress = n / 20D;
            double x = center + player[0] * (1D - progress) + perch[0] * progress;
            double z = center + player[1] * (1D - progress) + perch[1] * progress;
            check(x < min || x >= max || z < min || z >= max,
                  "ground-to-skeleton shot clears the physical tower shaft");
          }
        }
      }
    }

    // Distinct steps give distinct spots, so it is not oscillating on one line.
    double[] a = WaveSixPillarSkeletonPolicy.patrolOffset(1);
    double[] b = WaveSixPillarSkeletonPolicy.patrolOffset(2);
    check(Math.hypot(a[0] - b[0], a[1] - b[1]) > 0.05D, "consecutive patrol spots differ");

    // --- the drop happens exactly once, and only for a survivor ----------
    check(!WaveSixPillarSkeletonPolicy.shouldFall(6, true, false),
            "the skeleton does not fall before the pillar collapses");
    check(WaveSixPillarSkeletonPolicy.shouldFall(7, true, false),
            "a survivor falls when the final pillar is destroyed");
    check(!WaveSixPillarSkeletonPolicy.shouldFall(7, false, false),
            "a dead skeleton never falls");
    check(!WaveSixPillarSkeletonPolicy.shouldFall(7, true, true),
            "the drop happens once");
    check(!WaveSixPillarSkeletonPolicy.shouldFall(6, false, true), "nothing falls on an ordinary impact");

    // --- the fall is real physics, not a teleport that declares itself -----
    // The landing predicate must observe ground contact near the floor.
    check(WaveSixPillarSkeletonPolicy.hasLanded(68.0D, 68, true),
            "ground contact on the floor is a landing");
    check(WaveSixPillarSkeletonPolicy.hasLanded(68.9D, 68, true),
            "a landing within the tolerance counts");
    check(!WaveSixPillarSkeletonPolicy.hasLanded(68.0D, 68, false),
            "mid-air ground contact is not a landing");
    check(!WaveSixPillarSkeletonPolicy.hasLanded(76.6D, 68, true),
            "still on the platform is not a landing");
    check(!WaveSixPillarSkeletonPolicy.hasLanded(Double.NaN, 68, true),
            "a non-finite height never lands");
    check(!WaveSixPillarSkeletonPolicy.hasLanded(68.0D, Double.NaN, true),
            "a non-finite floor never lands");
    check(WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS > 0,
            "a stalled fall is still bounded");

    // --- no orphan may be left behind ------------------------------------
    check(!WaveSixPillarSkeletonPolicy.encounterMayComplete(true, true),
            "a skeleton still on a destroyed pillar blocks completion");
    check(WaveSixPillarSkeletonPolicy.encounterMayComplete(true, false),
            "a skeleton fighting on the floor does not block completion");
    check(WaveSixPillarSkeletonPolicy.encounterMayComplete(false, false),
            "no skeleton does not block completion");

    System.out.println("OK");
  }
}
'''


def test_elite_pillar_skeleton(tmp_path):
    probe = tmp_path / 'PillarSkeletonProbe.java'
    probe.write_text(PROBE, encoding='utf-8')
    built = subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path),
                            str(DOMAIN / 'RiftRamPolicy.java'),
                            str(DOMAIN / 'WaveSixPillarSkeletonPolicy.java'), str(probe)],
                           capture_output=True, text=True)
    assert built.returncode == 0, built.stderr
    result = subprocess.run(['java', '-cp', str(tmp_path), 'PillarSkeletonProbe'],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    assert 'OK' in result.stdout
