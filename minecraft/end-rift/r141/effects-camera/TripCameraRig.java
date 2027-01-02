package me.copimine.client;

import java.util.function.DoublePredicate;

/** Purely visual camera offset. Native feet/eye/scale remain the authoritative base. */
public final class TripCameraRig {
    private TripCameraRig(){}
    public static final double MAX_STEP=.065;
    public record View(float eye,float zoomScale,double offset){}
    public static final class State {
        private Object world,player; private long last; private double offset;
        public void reset(){world=null;player=null;last=0;offset=0;}
        /**
         * A frame-rate-independent approach towards the visual eye. The first blocked sample is
         * a hard stop, and the next free frame resumes smoothly from the actually shown position.
         * All inputs and outputs are camera presentation; never the player's network position.
         */
        public View step(Object w,Object p,long now,float nativeEye,double scale,double accessibility,DoublePredicate clear){
            if(w==null||p==null||!Float.isFinite(nativeEye)||nativeEye<.10f){reset();return new View(nativeEye,1,0);}
            if(w!=world||p!=player||last==0||now<last||now-last>500_000_000L){
                world=w;player=p;last=now;offset=0;
            }
            double dt=Math.clamp((now-last)*1e-9,0,.10);
            last=now;
            double targetScale=Double.isFinite(scale)?Math.clamp(scale,.35,2.15):1.;
            double strength=Double.isFinite(accessibility)?Math.clamp(accessibility,0,1):0.;
            double desired=nativeEye*(targetScale-1)*strength;
            // Small poses still get a legal camera clearance above the feet.
            desired=Math.clamp(desired,-Math.max(0,nativeEye-.20),2.85);
            if(strength==0){offset=0;return new View(nativeEye,1,0);}
            double next=offset+(desired-offset)*(1-Math.exp(-dt*13.0));
            // A native pose/physical scale change can occur between frames. Stay within the new native eye bounds.
            next=Math.clamp(next,-Math.max(0,nativeEye-.20),Math.min(2.85,nativeEye*1.15));
            if(Math.abs(desired)<.001&&Math.abs(next)<.0015){offset=0;return new View(nativeEye,1,0);}
            offset=safeOffset(next,clear);
            double result=nativeEye+offset;
            return new View((float)result,(float)Math.clamp(result/nativeEye,.35,2.15),offset);
        }
    }

    /** Swept camera clearance along the complete segment; no teleporting over thin collision shapes. */
    public static double safeOffset(double requested,DoublePredicate clear){
        if(!Double.isFinite(requested)||Math.abs(requested)<1e-5)return 0;
        requested=Math.clamp(requested,-2.85,2.85);
        if(!clear.test(0))return 0; // vanilla fallback if the native camera is already obstructed
        int steps=Math.max(1,(int)Math.ceil(Math.abs(requested)/MAX_STEP));
        double prev=0;
        for(int i=1;i<=steps;i++){
            double next=requested*i/steps;
            if(clear.test(next)){prev=next;continue;}
            // Find nearest free position on the native-eye side, not a free pocket beyond the obstacle.
            for(int j=0;j<7;j++){
                double mid=(prev+next)*.5;
                if(clear.test(mid))prev=mid;else next=mid;
            }
            return prev;
        }
        return requested;
    }
}
