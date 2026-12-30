package me.copimine.client;
import java.util.*;import static me.copimine.client.ChameleonGuardianGeometry.*;
/** Crouch round authored hip; attach head/upper arms to moved torso; feet remain planted. Angles only; no detached translations. */
public final class CompactHandMotion{
 static GuardianPose pose(double[] a){var rest=PhaseFourMotion.sample(0,0,0,0,0);var m=new HashMap<>(rest.deltas());
  String[] bones={"body","body","right_hand","right_hand","right_hand_low","right_hand_low"};int[] axis={0,1,0,2,0,2};
  for(int i=0;i<6;i++){String key=bones[i];var old=m.getOrDefault(key,rest.deltaFor(key));var r=old.rotation();float z=(float)a[i];m.put(key,new BoneDelta(old.translation(),new Point(r.x()+(axis[i]==0?z:0),r.y()+(axis[i]==1?z:0),r.z()+(axis[i]==2?z:0)),old.scale()));}return PhaseOneMotion.anchor(rest,m);}
 // Multi-target tentacles work from the back; do not combine the old body/punch clip with a second spell bend.
 public static GuardianPose brace(float clock){return PhaseFourMotion.sample(0,0,0,clock,0);}
 static final double[] OPEN={0,0,0,0,0,0}, REACH={18,29.06,-20.42,18.19,38.28,7.75}, LIFT={-9,26,-15,30,-21,16}, WIND={-15,-20,17,-39,-84,-11}, RELEASE={-4,14,-38,37,-31,47}, FOLLOW={18,27,-19,34,20,22};
 static double ease(double k){k=Math.clamp(k,0,1);return k*k*(3-2*k);}
 public static GuardianPose frame(float age){age=age<10?age*3:age+20;double[] from,to;double u;if(age<30){from=OPEN;to=REACH;u=ease(age/30.);}else if(age<48){from=REACH;to=LIFT;u=ease((age-30.)/18.);}else if(age<61){from=LIFT;to=WIND;u=ease((age-48.)/13.);}else if(age<62){from=to=WIND;u=0;}else if(age<70){from=WIND;to=RELEASE;double k=Math.clamp((age-62.)/8.,0,1.);u=k*k;}else if(age<79){from=RELEASE;to=FOLLOW;u=ease((age-70.)/9.);}else{from=FOLLOW;to=OPEN;u=ease((age-79.)/21.);}double[] a=new double[6];for(int i=0;i<6;i++)a[i]=from[i]+(to[i]-from[i])*u;return pose(a);}
}



