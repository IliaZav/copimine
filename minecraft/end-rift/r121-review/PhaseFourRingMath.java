package me.copimine.fabric;
/** Wave fronts 1/3/5 outwards and 2/4/6 inwards. Same travel period and launch solver. */
public final class PhaseFourRingMath {
 public static int contactAge(int age,int pass){int a=Math.clamp(age,0,63);return pass%2==0?63-a:a;}
 public static double visualAge(double age,double pass){double a=Math.clamp(age,0.,63.);return Math.round(pass)%2L==0?63-a:a;}
 public static double launchFor(double d){double lo=0,hi=4;for(int i=0;i<24;i++){double v=(lo+hi)/2,y=0;for(int j=0;j<100&&v>0;j++){y+=v;v=(v-.08)*.98;}if(y<d)lo=(lo+hi)/2;else hi=(lo+hi)/2;}return (lo+hi)/2;}
}
