"""Execute the production rules; source presence is not gameplay evidence."""
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / 'copimine-end-event/src/me/copimine/endevent/domain'


def test_pillars_and_traveling_stomp(tmp_path):
    probe = tmp_path / 'RamRulesProbe.java'
    probe.write_text('''
import me.copimine.endevent.domain.RiftRamPolicy;
public class RamRulesProbe {
  static void check(boolean ok) { if (!ok) throw new AssertionError(); }
  public static void main(String[] args) {
    // SUPERSEDED: W6-03 asked for two or three accepted impacts on a single
    // pillar. The 2026-11-11 master rebuild replaced that with four ordinary
    // pillars and one final pillar worth three collisions: seven in total.
    // The full roster shape is held by test_rift_ram_pillar_roster.py; here we
    // only assert the count is derived and then exercise the general ladder.
    check(RiftRamPolicy.REQUIRED_IMPACTS == RiftRamPolicy.MINOR_PILLARS
            + RiftRamPolicy.FINAL_PILLAR_IMPACTS);
    // §6.3/§6.4 geometry: ordinary towers are 5×5 by 10–12 high with a cap up
    // to 7×7; the final tower is about 7×7 by 16–18 high with a cap to 9×9.
    check(RiftRamPolicy.PILLAR_FOOTPRINT == 5.0F);
    check(RiftRamPolicy.PILLAR_HEIGHT >= 10.0F && RiftRamPolicy.PILLAR_HEIGHT <= 12.0F);
    check(RiftRamPolicy.PILLAR_CAP_WIDTH >= 5.0F && RiftRamPolicy.PILLAR_CAP_WIDTH <= 7.0F);
    check(RiftRamPolicy.FINAL_PILLAR_FOOTPRINT == 7.0F);
    check(RiftRamPolicy.FINAL_PILLAR_HEIGHT >= 16.0F && RiftRamPolicy.FINAL_PILLAR_HEIGHT <= 18.0F);
    check(RiftRamPolicy.FINAL_PILLAR_CAP_WIDTH >= 7.0F && RiftRamPolicy.FINAL_PILLAR_CAP_WIDTH <= 9.0F);
    int plates = RiftRamPolicy.REQUIRED_IMPACTS;
    for (int i=0;i<=plates;i++) {
      double expected = (i + 1.0D) / (plates + 1.0D);
      check(Math.abs(RiftRamPolicy.damageMultiplier(i)-expected) < 1e-9);
      check(RiftRamPolicy.damageMultiplier(i) > 0.0D);
      if (i > 0) check(RiftRamPolicy.damageMultiplier(i) > RiftRamPolicy.damageMultiplier(i-1));
      check(!RiftRamPolicy.isComplete(i, true));
      check(RiftRamPolicy.isComplete(i, false) == (i == plates));
      check(RiftRamPolicy.remainingPlates(i) == plates - i);
      check(RiftRamPolicy.armourBroken(i) == (i == plates));
    }
    check(RiftRamPolicy.damageMultiplier(plates) == 1.0D);
    check(RiftRamPolicy.segmentHitsPillar(-5,64,0, 5,64,0, 0,64,0));
    check(!RiftRamPolicy.segmentHitsPillar(-5,80,0, 5,80,0, 0,64,0));
    // Crossing the vertical band elsewhere along the segment must not hit.
    check(!RiftRamPolicy.segmentHitsPillar(-10,64,0, 10,100,0, 0,64,0));
    check(!RiftRamPolicy.segmentHitsPillar(0,64,0, 0,64,0, 0,64,0));
    check(!RiftRamPolicy.segmentHitsPillar(Double.NaN,64,0, 5,64,0, 0,64,0));
    // A legal charge touches the front of the 7x7 final tower before the old
    // 2.4 block centre-radius test could ever see contact.
    check(RiftRamPolicy.segmentHitsPillar(6.4,64,10, 7.1,64,10, 10.4,64,10.4,4));
    check(!RiftRamPolicy.segmentHitsPillar(4.8,64,10, 5.5,64,10, 10.4,64,10.4,0));
    check(!RiftRamPolicy.segmentHitsPillar(6.4,64,16, 7.1,64,16, 10.4,64,10.4,4));
    check(!RiftRamPolicy.segmentHitsPillar(6.4,90,10, 7.1,90,10, 10.4,64,10.4,4));
    check(RiftRamPolicy.stompHits(4, 0, true, 3,5, false));
    check(!RiftRamPolicy.stompHits(4, 1.2, false,3,5,false));
    check(!RiftRamPolicy.stompHits(4, 0,true,3,5,true));
    check(!RiftRamPolicy.stompHits(10,0,true,3,5,false));
    check(!RiftRamPolicy.stompHits(13,0,true,11,12,false));
    check(!RiftRamPolicy.stompHits(Double.NaN,0,true,3,5,false));
    check(RiftRamPolicy.STOMP_SLOW_TICKS == 60);
    check(RiftRamPolicy.STOMP_SLOW_AMPLIFIER == 1);
    for(int players:new int[]{2,5,10,11,20}) {
      check(RiftRamPolicy.healthForPlayers(players)>=180);
      check(RiftRamPolicy.healthForPlayers(players)<=400);
    }
    System.out.println("OK");
  }
}''', encoding='utf-8')
    built = subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp_path),
                            str(DOMAIN/'RiftRamPolicy.java'),str(probe)], capture_output=True,text=True)
    assert built.returncode == 0, built.stderr
    result = subprocess.run(['java','-cp',str(tmp_path),'RamRulesProbe'],capture_output=True,text=True)
    assert result.returncode == 0, result.stderr
