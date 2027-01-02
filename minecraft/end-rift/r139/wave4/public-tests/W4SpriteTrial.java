package me.copimine.fabric.event;
import net.minecraft.world.phys.Vec3;
/** Exercises exactly the tick endpoints submitted by the marked fireball sprite. */
public final class W4SpriteTrial {
 public static void main(String[] args) {
    double worst=0,drift=0;int samples=0;var v=new Vec3(.8,.1,.45).normalize().scale(.94);WaveFourVisualMotion.Track track=null;Vec3 base=Vec3.ZERO;
    for(int t=1;t<=360;t++){
       // Tracker rebases between client ticks: real correction, not a velocity change.
       var start=base;if(t%10==0)start=start.add(v.scale((t/10)%3-1));
       var end=start.add(v);
       var old=track;track=WaveFourVisualMotion.next(track,t,start,end,v);
       if(old!=null&&old.end().distanceTo(track.start())>1e-10)throw new AssertionError("frame seam");
       for(int j=0;j<12;j++){var a=track.start().lerp(track.end(),j/12d);var b=track.start().lerp(track.end(),(j+1)/12d);
          double err=Math.abs(a.distanceTo(b)*12-v.length());worst=Math.max(worst,err);samples++;if(err>.090001)throw new AssertionError("visual velocity spike "+err);}
       drift=Math.max(drift,track.end().distanceTo(end));base=end;
    }
    var reverse=v.scale(-1.22);var turn=WaveFourVisualMotion.next(track,361,base,base.add(reverse),reverse);
    if(turn.start().distanceTo(base)>1e-9||turn.end().distanceTo(base.add(reverse))>1e-9)throw new AssertionError("rebound smoothing altered pivot");
    var jump=base.add(12,1,7);var tele=WaveFourVisualMotion.next(turn,362,jump,jump.add(reverse),reverse);
    if(!tele.start().equals(jump))throw new AssertionError("teleport smear");
    System.out.println("W4_SPRITE_PASS segments="+samples+" worstDelta="+worst+" maxVisualOffset="+drift+" turn=true discontinuity=true");
 }
}
