package me.copimine.fabric.event;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Bounded, read-only geometry policies for announced phase-IV attacks. */
final class LastSealTerrain {
    private static final double[] LANE_STRIPS = {0.0, -1.0, -0.5, 0.5, 1.0};
    private static final double[] THROW_SPEED = {2.7, 2.45, 2.2, 1.95, 1.7, 1.45, 1.2, 0.95, 0.7};
    private static final double[] THROW_RISE = {0.72, 0.58, 0.44, 0.32};

    @FunctionalInterface interface Floor { double walkable(double x, double z, double nearY); }
    @FunctionalInterface interface Loaded { boolean has(int chunkX, int chunkZ); }
    interface ThrowSpace {
        boolean available(AABB volume);
        boolean free(AABB volume);
        double landing(double x, double z, double belowY, double aboveY);
    }
    record ThrowPlan(Vec3 velocity, double distance, int ticks) {}

    static boolean sameRingDeck(double anchorY, double floorY) {
        return Double.isFinite(floorY) && Math.abs(floorY - anchorY) <= 0.78;
    }

    /**
     * At each half-block step, walk a centre line and four overlapping 0.64 m body
     * columns. Their outer edges enclose a 2.64 m strip. Adjacent columns and
     * consecutive steps must meet on the same deck, never an overlapping storey.
     */
    static boolean openLane(Vec3 root, double radius, double axis, Floor floor) {
        double start = 3.7, end = radius - 1.05;
        if (!(end >= start) || !Double.isFinite(axis)) return false;
        int steps = (int)Math.ceil((end-start)/.45);
        if (steps > 256) return false;
        double dx = Math.cos(axis), dz = Math.sin(axis);
        double[] last = {root.y,root.y,root.y,root.y,root.y};
        for (int step=0; step<=steps; step++) {
            double at = start + (end-start)*step/Math.max(1,steps);
            double center = Double.NaN;
            for (int j=0; j<LANE_STRIPS.length; j++) {
                double offset=LANE_STRIPS[j];
                double y=floor.walkable(root.x+dx*at-dz*offset,root.z+dz*at+dx*offset,last[j]);
                if (!sameRingDeck(root.y,y) || Math.abs(y-last[j]) > .61) return false;
                if (j==0) center=y;
                else if (Math.abs(y-center) > .61) return false;
                last[j]=y;
            }
        }
        return true;
    }

    static boolean loadedBox(AABB box, Loaded loaded) {
        int xa=(int)Math.floor(box.minX)>>4, xb=(int)Math.floor(box.maxX-1.0e-7)>>4;
        int za=(int)Math.floor(box.minZ)>>4, zb=(int)Math.floor(box.maxZ-1.0e-7)>>4;
        for (int x=xa; x<=xb; x++) for (int z=za; z<=zb; z++)
            if (!loaded.has(x,z)) return false;
        return true;
    }

    static boolean loadedLine(Vec3 from,Vec3 to,Loaded loaded) {
        // Small swept rectangles cover the actual line, unlike one unloaded
        // diagonal corner of the entire enclosing box. Crossing cells at a
        // corner still requires both adjacent, potentially touched columns.
        int pieces=Math.max(1,(int)Math.ceil(to.subtract(from).horizontalDistance()/4));
        for(int i=0;i<pieces;i++){
            var a=from.lerp(to,i/(double)pieces);
            var b=from.lerp(to,(i+1)/(double)pieces);
            if(!loadedBox(new AABB(a.x,a.y,a.z,b.x,b.y,b.z).inflate(.02),loaded))return false;
        }
        return true;
    }

    static double beamLimit(double announced, double clippedNow) {
        return Double.isFinite(announced) && Double.isFinite(clippedNow)
            ? Math.max(0, Math.min(announced, clippedNow)) : 0;
    }

    /** Convert a fixed warned world plane into a length from this animated socket sample. */
    static double beamFromOrigin(double warnedPlane, double forwardSocketShift) {
        return Double.isFinite(warnedPlane) && Double.isFinite(forwardSocketShift)
                ? Math.clamp(warnedPlane-forwardSocketShift,0,64) : 0;
    }

    /** Picks the longest safe outward throw; the straighter/lower fallback never goes through a wall. */
    static ThrowPlan bestThrow(Vec3 start, AABB body, Vec3 outward, ThrowSpace space) {
        if (outward.horizontalDistanceSqr() < 0.001) return null;
        Vec3 horizontal = new Vec3(outward.x,0,outward.z).normalize();
        ThrowPlan best = null;
        for (double rise : THROW_RISE) for (double speed : THROW_SPEED) {
            Vec3 impulse=horizontal.scale(speed).add(0,rise,0);
            ThrowPlan candidate=simulate(start,body,impulse,space);
            if (candidate!=null && (best==null || candidate.distance()>best.distance()+.01)) best=candidate;
        }
        return best;
    }

    private static ThrowPlan simulate(Vec3 start,AABB body,Vec3 impulse,ThrowSpace space) {
        Vec3 delta=Vec3.ZERO, v=impulse;
        for (int i=1;i<=24;i++) {
            AABB current=body.move(delta), sweep=current.expandTowards(v);
            if (!space.available(sweep)) return null;
            if (!space.free(sweep)) {
                if (v.y>=0 || !space.free(current.expandTowards(v.x,0,v.z))) return null;
                AABB projected=current.move(v.x,0,v.z);
                double below=projected.minY+v.y, above=projected.minY;
                if (space.free(projected.expandTowards(0,v.y,0))) return null;
                Vec3 end=start.add(delta).add(v.x,0,v.z);
                double surface=space.landing(end.x,end.z,below,above);
                double distance=Math.hypot(end.x-start.x,end.z-start.z);
                if (!Double.isFinite(surface) || surface<below-.08 || surface>above+.03 || distance<4 || distance>26)
                    return null;
                AABB clear=projected.move(0,surface-projected.minY+.02,0);
                if (!space.available(clear) || !space.free(clear)) return null;
                return new ThrowPlan(impulse,distance,i);
            }
            delta=delta.add(v);
            v=new Vec3(v.x*.91,(v.y-.08)*.98,v.z*.91);
            if (delta.horizontalDistanceSqr()>26*26) return null;
        }
        return null;
    }

    private LastSealTerrain() {}
}
