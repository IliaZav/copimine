package me.copimine.fabric.event;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import me.copimine.endevent.domain.EventPhase;
/** Unit contract for the hard outer gate. The loopback native tests exercise actual registered occupants and physical signed landings. */
public final class PracticeRestoreContract {
 static void check(boolean v,String caseName){if(!v)throw new AssertionError(caseName);}
 public static void main(String[] args) {
  int n=0; for(var p:EventPhase.values())for(boolean official:new boolean[]{false,true})for(long g:new long[]{-1,0,1,71})for(long expected:new long[]{-1,0,1,71}){boolean real=!official&&g==expected&&g>0&&p==EventPhase.BOSS_FINISH;check(PracticeRestoreSafety.eligibleRun(official,g,expected,p)==real,"scope "+p);n++;}
  var f=Set.of(new BlockPos(-2,72,8),new BlockPos(17,68,-7));
  check(PracticeRestoreSafety.overlaps(f,new AABB(-1.6,72.05,8.2,-1.2,73.85,8.8)),"inside");
  check(!PracticeRestoreSafety.overlaps(f,new AABB(-1.,72.05,8.2,-.4,73.85,8.8)),"touch-only side");
  check(!PracticeRestoreSafety.overlaps(f,new AABB(-1.6,73.,8.2,-1.2,74.8,8.8)),"stand above");
  check(PracticeRestoreSafety.overlaps(f,new AABB(16.8,67.1,-7.2,17.4,68.1,-6.8)),"diagonal slight overlap");
  check(!PracticeRestoreSafety.overlaps(f,new AABB(0,0,0,4,4,4)),"far");
  check(PracticeRestoreSafety.overlaps(f,new AABB(-100,-100,-100,100,100,100)),"large intersects");
  check(!PracticeRestoreSafety.overlaps(f,new AABB(25,25,25,125,125,125)),"large disjoint");
  System.out.println("R104_PRACTICE_CONTRACT scope="+n+" boxes=7");
 }
}
