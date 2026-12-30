package me.copimine.client;
/**
 * Presentation only. ArenaFrame.tick is ServerLevel.gameTime. Client levels normally
 * share that epoch; when they don't, fall back to bounded receive-relative interpolation.
 * The server remains the sole source of cast boundaries, hit tests and applied damage.
 */
public final class PresentationTime {
 private PresentationTime(){}
 public static double delta(double now,long received,long frameTick,boolean scene){
   long offset=received-frameTick;
   double elapsed=now-(offset>=-2 && offset<=6?frameTick:received);
   return Math.clamp(elapsed,0,8);
 }
 public static double scene(double now,long received,long frameTick,int age){return me.copimine.fabric.ScenePace.advance(age,delta(now,received,frameTick,false));}
}
