package me.copimine.defense;

/** Independent, bounded signal accumulator. Its result has no moderation powers. */
final class GroundStrideReview {
    record Observation(int tick, double x, double z, boolean comparable, double attribute) {}
    private static final int EVIDENCE=8, COOLDOWN=1_200, GRACE=80;
    private Observation prior;
    private int graceUntil, nextReport, unsupported;
    void reset(int tick) {
        prior=null; unsupported=0; graceUntil=tick+GRACE;
    }
    boolean sample(Observation point) {
        if(!point.comparable || !Double.isFinite(point.x) || !Double.isFinite(point.z)
            || !Double.isFinite(point.attribute) || point.attribute < 0 || point.attribute > .20) {
            reset(point.tick);
            return false;
        }
        var previous=prior;
        prior=point;
        if(previous==null || point.tick-graceUntil<0)return false;
        int elapsed=point.tick-previous.tick;
        if(elapsed!=1){reset(point.tick);return false;}
        double stride=Math.hypot(point.x-previous.x,point.z-previous.z);
        double envelope=Math.max(.96,8.5*point.attribute);
        // Isolated far position changes are indistinguishable from server movement.
        if(stride>=12){reset(point.tick);return false;}
        if(stride<=envelope){unsupported=Math.max(0,unsupported-2);return false;}
        unsupported=Math.min(EVIDENCE,unsupported+1);
        if(unsupported<EVIDENCE || (nextReport!=0 && point.tick-nextReport<0))return false;
        unsupported=0;nextReport=point.tick+COOLDOWN;
        return true;
    }
}
