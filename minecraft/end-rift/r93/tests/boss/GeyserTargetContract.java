package me.copimine.fabric.event;
import java.util.*;
public final class GeyserTargetContract {
 public static void main(String[] a){
  for(int n=1;n<=10;n++){
   var feet=new ArrayList<GuardianGeyserPlan.Feet>();for(int i=0;i<n;i++)feet.add(new GuardianGeyserPlan.Feet(i*8,72,0));var counts=new int[n];
   for(int t=0;t<20*n;t++){var targets=GeyserPlanBoost.expandTargets(feet.getFirst(),feet,t);if(targets.size()!=Math.min(n,2+(t&1))||new HashSet<>(targets).size()!=targets.size())throw new AssertionError();
    for(var f:targets){int i=feet.indexOf(f);if(i<0)throw new AssertionError("invented foot");counts[i]++;}}
   if(Arrays.stream(counts).min().getAsInt()<20)throw new AssertionError("starved target");
  }
  System.out.println("GEYSER_TARGET_PASS n=1..10 normal plan 2/3 real rotating feet, all included, zero phantom targets.");
 }
}
