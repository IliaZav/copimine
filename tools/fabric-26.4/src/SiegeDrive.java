package me.copimine.fabric;

import static me.copimine.endevent.domain.RamMovingEarthquakePolicy.gaitYaw;

/** One charge owns the heading from the end of tracking to the end of recovery. */
final class SiegeDrive {
    static final int AIM=36, BRACE=16, RUN=42, RECOVER=27;
    enum Phase { AIMING, BRACING, RUNNING, RECOVERING, DONE }
    enum Impact { MISS, WALL, TOWER, PLAYER }
    record Step(Phase phase,float yaw,double dx,double dz,int age) {}
    private Phase phase=Phase.AIMING;
    private float yaw;
    private int age;
    private Impact result;
    SiegeDrive(float yaw) { this.yaw=yaw; }

    Step advance(double dx,double dz) {
        if(phase==Phase.RUNNING && age==RUN) finish(Impact.MISS);
        if(phase==Phase.RECOVERING && age==RECOVER) phase=Phase.DONE;
        if(phase==Phase.AIMING && age==AIM) { phase=Phase.BRACING; age=0; }
        if(phase==Phase.BRACING && age==BRACE) { phase=Phase.RUNNING; age=0; }
        if(phase==Phase.AIMING && Math.hypot(dx,dz)>.01)
            yaw+=(float)Math.clamp(Math.IEEEremainder(gaitYaw(dx,dz)-yaw,360),-7,7);
        double speed=phase==Phase.RUNNING?speedAt(age):0;
        double a=Math.toRadians(yaw);
        return new Step(phase,yaw,-Math.sin(a)*speed,Math.cos(a)*speed,age++);
    }
    static double speedAt(int age){return Math.min(.94,.19+.072*age);}
    boolean tracking(){return phase==Phase.AIMING;}
    boolean finish(Impact impact) {
        if(phase!=Phase.RUNNING || result!=null) return false;
        result=impact;
        phase=Phase.RECOVERING;
        age=0;
        return true;
    }

    /** Fraction of first horizontal contact with an expanded collider, infinity for a miss. */
    static double sweep(double dx,double dz,double minX,double minZ,double maxX,double maxZ) {
        if(dx==0 && (minX>0 || maxX<0) || dz==0 && (minZ>0 || maxZ<0)) return Double.POSITIVE_INFINITY;
        double startX=dx==0?0:Math.min(minX/dx,maxX/dx);
        double endX=dx==0?1:Math.max(minX/dx,maxX/dx);
        double startZ=dz==0?0:Math.min(minZ/dz,maxZ/dz);
        double endZ=dz==0?1:Math.max(minZ/dz,maxZ/dz);
        double entry=Math.max(0,Math.max(startX,startZ));
        return entry<=Math.min(1,Math.min(endX,endZ))?entry:Double.POSITIVE_INFINITY;
    }
}
