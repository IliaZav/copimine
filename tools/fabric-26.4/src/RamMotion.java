package me.copimine.fabric;

import static me.copimine.endevent.domain.RamMovingEarthquakePolicy.*;

/** Sampled from the authoritative start tick, including after a tracking gap. */
public record RamMotion(float lift,float compression,float side,float brace) {
    public static final int WINDUP=20;
    public static RamMotion sample(float elapsed,int beats) {
        if(elapsed<0) return new RamMotion(0,0,0,0);
        if(elapsed<WINDUP) return new RamMotion(0,0,0,(float)Math.pow(Math.sin(Math.PI*elapsed/WINDUP),2));
        float age=elapsed-WINDUP;
        int i=Math.min(beats-1,(int)(age/BEAT_CADENCE_TICKS));
        float local=age-beatStartTick(i);
        float t=Math.clamp(local/BEAT_WARNING_TICKS,0f,1f);
        float lift=t<.8f?smooth(t/.8f):1-smooth((t-.8f)/.2f);
        float impact=local-BEAT_WARNING_TICKS;
        float compression=impact<0?0:1-smooth(Math.min(1,impact/4));
        float strength=i==beats-1?1.32f:1;
        return new RamMotion(strength*lift,compression*strength,i%2==0?1:-1,0);
    }
    public record Step(float yaw,double dx,double dz) {}
    public record Contact(double x,double z) {}

    // RavagerModel front joints are at (+/-8, -13, -5) in sixteenths.
    public static Contact hoof(double x,double z,float yaw,int beat,int beats) {
        double angle=Math.toRadians(yaw);
        double lateral=isFinalBeat(beat,beats)?0:(beat%2==0?.5:-.5);
        return new Contact(x+Math.cos(angle)*lateral-Math.sin(angle)*5/16,
                           z+Math.sin(angle)*lateral+Math.cos(angle)*5/16);
    }

    public static Step march(float yaw,double dx,double dz,float elapsed,int beats) {
        double distance=Math.hypot(dx,dz);
        if(distance<.01 || !allFinite(yaw,distance,elapsed)) return new Step(yaw,0,0);
        double turn=Math.IEEEremainder(gaitYaw(dx,dz)-yaw,360);
        var pose=sample(elapsed,beats);
        double planted=Math.min(1,pose.compression()+pose.lift()*.35);
        double limit=6*(1-planted);
        float heading=(float)(yaw+Math.clamp(turn,-limit,limit));
        double speed=Math.min(.155,Math.max(0,distance-2.9))*(1-planted)
                *Math.max(0,1-Math.abs(turn)/52);
        double a=Math.toRadians(heading);
        return new Step(heading,-Math.sin(a)*speed,Math.cos(a)*speed);
    }

    private static float smooth(float t){return t*t*(3-2*t);}
}
