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
    private static float smooth(float t){return t*t*(3-2*t);}
}
