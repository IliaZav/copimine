package me.copimine.fabric.event;

/** Pure shared timings and restart rules for the heavy-action slot. */
final class LastSealClock {
    static final int HEAVY_GAP=60, BEAM_WARN=50, BEAM_ACTIVE=400, BEAM_RECOVER=30;
    static final int BEAM_HIT_GAP=20, RING_PERIOD=40, RING_COUNT=3, HOLD=40, THROW_WINDUP=8;
    static final long MAX_SNAPSHOT_TICKS=6000L;

    enum Moment { WARNING, CONTACT, RECOVERY, DONE }

    static Moment moment(long age,int warning,int active,int recover){
        if(age<warning)return Moment.WARNING;
        if(age<warning+active)return Moment.CONTACT;
        if(age<warning+active+recover)return Moment.RECOVERY;
        return Moment.DONE;
    }

    static long ticks(long value){return Math.max(0,Math.min(MAX_SNAPSHOT_TICKS,value));}

    static long resumeGap(long gap,long interrupted){
        return Math.max(ticks(gap),interrupted<0?0:ticks(interrupted)+HEAVY_GAP);
    }

    private LastSealClock(){}
}
