package me.copimine.defense;

public final class GroundStrideContract {
    static boolean sample(GroundStrideReview r,int tick,double x,boolean supported) {
        return r.sample(new GroundStrideReview.Observation(tick,x,0,supported,.10));
    }
    static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
    public static void main(String[] args) {
        var r=new GroundStrideReview();r.reset(0);
        for(int i=1;i<=200;i++)need(!sample(r,i,i*.31,true),"ordinary motion");
        need(!sample(r,201,800,true),"single relocation never raises report");
        for(int i=202;i<=320;i++)need(!sample(r,i,i*1.1,false),"uncertain legitimate causes such as ping/effects");
        r.reset(320);
        for(int i=321;i<=400;i++)need(!sample(r,i,(i-321)*1.25,true),"teleport grace");
        int signals=0;
        for(int i=401;i<=720;i++)if(sample(r,i,(i-321)*1.25,true))signals++;
        need(signals==1,"corroborating ordinary-time evidence produces exactly one non-punitive review");
        need(!sample(r,724,510,true),"missed tick invalidates continuity");
        System.out.println("COPIMINE_MOVEMENT_AUDIT_CONTRACT_PASS ordinary teleport uncertainty one-review no-actions");
    }
}
