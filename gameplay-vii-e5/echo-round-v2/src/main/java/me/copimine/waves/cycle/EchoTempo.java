package me.copimine.waves.cycle;
/** Read-only math shared with tests. No current client keys or network packets. */
public final class EchoTempo {
 private EchoTempo(){}
 public static final int PERSONAL_RENDER=7;
 public static double maxHp(double owner){if(!(owner>0)||!Double.isFinite(owner))throw new IllegalArgumentException();return Math.min(1024,owner+10.0);}
 /** Vanilla strength recovers 20/attackSpeed ticks; never amplify partially cooled weapon swaps. */
 public static int recovery(double speed){return (int)Math.ceil(20/Math.clamp(Double.isFinite(speed)?speed:1.0,.2,16.0));}
 public static boolean critical(boolean grounded,double fall,double vy,boolean climbing,boolean wet,boolean restricted,boolean riding,boolean sprint){
  return !grounded&&fall>.015&&vy<-.015&&!climbing&&!wet&&!restricted&&!riding&&!sprint;
 }
 /** Small commitment to last observable travel, never a homing shot. */
 public static double leadTicks(double range){return Math.clamp(range/1.78*.62,0,4);}
}
