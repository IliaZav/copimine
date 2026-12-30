package me.copimine.fabric;
/** Match the 68.324-second user reference to original body/limb/room keyframes. */
public final class ScenePace {
 private ScenePace(){}
 public static final int END=1366;
 private static final int[] REAL={0,100,280,324,342,484,630,736,744,1080,1126,1294,1304,1340,END};
 private static final int[] KEY ={0,42,82,120,126,220,245,306,310,422,446,538,542,560,572};
 private static double map(double t,int[] from,int[] to){
  if(!(t>0))return 0;for(int i=1;i<from.length;i++){if(t<=from[i])return to[i-1]+(t-from[i-1])*(to[i]-to[i-1])/(from[i]-from[i-1]);}return to[to.length-1];
 }
 public static double elapsed(double age){return map(age,KEY,REAL);}
 public static long authored(long elapsed){return (long)Math.floor(map(elapsed,REAL,KEY));}
 public static double key(double real){return map(real,REAL,KEY);}
 public static double advance(double age,double real){return map(map(age,KEY,REAL)+real,REAL,KEY)-age;}
 public static double visual(double delta,SealSceneFrame f){return f.mode()==0?advance(f.age(),delta):delta;}
}

