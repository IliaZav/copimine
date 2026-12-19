package me.copimine.client;

import me.copimine.fabric.GuardianGeyserFrame;

/** Latest server cast only; expiry or cancellation leaves a monotone tombstone. */
final class GuardianGeyserLease {
    record Sample(GuardianGeyserFrame frame,double age) {}

    private long generation=-1, localClock;
    private int castId, serverAge=-1;
    private byte lastState=-1, kind;
    private boolean tombstone;
    private GuardianGeyserFrame frame;

    boolean accept(GuardianGeyserFrame next,long clock){
        if(next.generation()<generation||next.generation()==generation&&next.castId()<castId)
            return false;
        boolean same=next.generation()==generation&&next.castId()==castId;
        if(same&&(tombstone||next.kind()!=kind||next.state()<lastState
                ||(next.state()!=GuardianGeyserFrame.CLEAR && next.age()<=serverAge)
                ||next.age()<serverAge&&next.state()!=GuardianGeyserFrame.CLEAR))return false;
        frame=next;
        generation=next.generation();
        castId=next.castId();
        lastState=next.state();
        serverAge=next.age();
        kind=next.kind();
        localClock=clock;
        tombstone=next.state()==GuardianGeyserFrame.CLEAR;
        if(tombstone)frame=null;
        return true;
    }

    Sample sample(long clock,float partial){
        if(frame==null)return null;
        long elapsed=clock-localClock;
        if(elapsed<0||elapsed>GuardianGeyserFrame.CLIENT_LEASE_TICKS||frame.age()+elapsed>=frame.life()){
            frame=null;
            // Do not race a fresh higher-age authoritative recovery after lag.
            // Old frames remain rejected by serverAge; a genuinely newer one may renew.
            return null;
        }
        double age=frame.age()+Math.min(GuardianGeyserFrame.HEARTBEAT_TICKS+1,
                elapsed+(double)Math.clamp(partial,0,1));
        if(frame.state()==GuardianGeyserFrame.WARNING)age=Math.min(age,frame.warning()-.001);
        age=Math.min(age,frame.life());
        return new Sample(frame,age);
    }

    void clear(){
        generation=-1;castId=0;serverAge=-1;lastState=-1;tombstone=false;frame=null;localClock=0;
    }
}
