package me.copimine.client;

import java.util.function.DoublePredicate;
public final class TripCameraTrial {
    static int checks=0;static void ok(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
    static final Object WORLD=new Object(), PLAYER=new Object();
    static final float EYE=1.62f;
    static final DoublePredicate OPEN=d->true;
    static long at(int i,int fps){return 1+Math.round(i*1e9/fps);}
    static TripCameraRig.View settle(double scale,double access,int fps){
        var s=new TripCameraRig.State();
        TripCameraRig.View v=null;for(int i=0;i<=fps*2;i++)v=s.step(WORLD,PLAYER,at(i,fps),EYE,scale,access,OPEN);
        return v;
    }
    public static void main(String[] args){
        double[] ratios={.48,.55,.64,1.,1.24,1.52,1.92,2.03};
        for(double r:ratios)for(int fps:new int[]{20,30,60,144,240})for(double strength:new double[]{0,.25,.5,1.}){
            var v=settle(r,strength,fps);
            double result=EYE*(1+(r-1)*strength);
            ok(Math.abs(v.eye()-result)<.002,"settle "+r+" "+fps+" "+strength+" got "+v.eye());
            ok(Math.abs(v.zoomScale()-result/EYE)<.002,"zoom ratio");
        }
        // The native eye itself is never rewritten. Actual height may change while apparent scale is active.
        var s=new TripCameraRig.State();
        TripCameraRig.View v=null;
        for(int i=0;i<=120;i++)v=s.step(WORLD,PLAYER,at(i,60),EYE,1.92,1,OPEN);
        double grown=v.eye();
        ok(grown>EYE*1.88,"giant");
        for(int i=121;i<240;i++){var next=s.step(WORLD,PLAYER,at(i,60),EYE,.48,1,OPEN);
            ok(next.eye()<=v.eye()+.0001,"nonmonotonic shrink");v=next;}
        ok(Math.abs(v.eye()-EYE*.48)<.003,"tiny");
        for(int i=240;i<=360;i++){var next=s.step(WORLD,PLAYER,at(i,60),EYE,1.,1,OPEN);
            ok(next.eye()>=v.eye()-.0001,"nonmonotonic return");v=next;}
        ok(v.eye()==EYE&&v.offset()==0&&v.zoomScale()==1,"expiry restore");
        double clipped=TripCameraRig.safeOffset(1.7,d->d<=.44||d>.82);
        ok(clipped>.438&&clipped<=.44,"tunneled through thin ceiling "+clipped);
        double low=TripCameraRig.safeOffset(-1.7,d->d>=-.30||d<-.72);
        ok(low>=-.30&&low<-.298,"tunneled through floor "+low);
        ok(TripCameraRig.safeOffset(2,d->false)==0,"native fallback unready");
        var ceiling=new TripCameraRig.State();TripCameraRig.View cv=null;
        for(int i=0;i<121;i++){cv=ceiling.step(WORLD,PLAYER,at(i,60),EYE,1.92,1,d->d<=.22);
            ok(cv.offset()<=.22,"occupied near plane");}
        var opening=ceiling.step(WORLD,PLAYER,at(121,60),EYE,1.92,1,OPEN);
        ok(opening.offset()-cv.offset()<.29&&opening.offset()>=cv.offset(),"opening jumped");
        var newWorld=ceiling.step(new Object(),PLAYER,at(122,60),EYE,1.92,1,OPEN);
        ok(newWorld.eye()==EYE&&newWorld.offset()==0,"world stale camera");
        var newPlayer=ceiling.step(WORLD,new Object(),at(123,60),EYE,.48,1,OPEN);
        ok(newPlayer.eye()==EYE&&newPlayer.offset()==0,"identity stale camera");
        var off=ceiling.step(WORLD,new Object(),at(124,60),EYE,2,0,OPEN);
        ok(off.eye()==EYE&&off.zoomScale()==1,"reduced camera disabled");
        var p=new TripCameraRig.State();for(int i=0;i<=120;i++)p.step(WORLD,PLAYER,at(i,60),EYE,2,1,OPEN);
        var crouch=p.step(WORLD,PLAYER,at(121,60),.32f,2,1,OPEN);
        ok(crouch.eye()<=.32f*2.15+.001,"native pose shrink overshoot");
        for(int i=122;i<200;i++){var n=p.step(WORLD,PLAYER,at(i,60),.2f,.35,1,OPEN);ok(n.eye()>=.2f-1e-4,"floor height");}
        var gap=p.step(WORLD,PLAYER,at(400,60),EYE,2,1,OPEN);
        ok(gap.eye()==EYE,"long suspend stale");
        System.out.printf(java.util.Locale.ROOT,"TRIP_CAMERA_PASS checks=%d giantEye=%.3f tinyEye=%.3f restoredEye=%.3f ceilingOffset=%.4f floorOffset=%.4f openedFirstFrameOffset=%.4f nativePoseEye=%.3f%n",checks,grown,EYE*.48,EYE,clipped,low,opening.offset(),crouch.eye());
    }
}
