package me.copimine.fabric;

import java.util.ArrayList;
import java.util.List;

/** Shared articulated skin/collision basis. No world queries or client state. */
public final class SealTentacleStrikePose {
    public static final int JOINTS = 12, WARN = 28, DROP = 8, RECOVER = 18, LIFE = WARN + DROP + RECOVER;
    private static final double EPS = 1e-4;
    private SealTentacleStrikePose() {}

    public record Joint(double x, double y, double z, double radius) {
        Joint lerp(Joint b, double t) {
            return new Joint(blend(x,b.x,t),blend(y,b.y,t),blend(z,b.z,t),blend(radius,b.radius,t));
        }
    }

    public record Box(double minX,double minY,double minZ,double maxX,double maxY,double maxZ) {
        public Box {
            if (!(Double.isFinite(minX+minY+minZ+maxX+maxY+maxZ) && minX <= maxX && minY <= maxY && minZ <= maxZ))
                throw new IllegalArgumentException("Invalid strike bounds");
        }
        public Box union(Box b) {
            return new Box(Math.min(minX,b.minX),Math.min(minY,b.minY),Math.min(minZ,b.minZ),
                           Math.max(maxX,b.maxX),Math.max(maxY,b.maxY),Math.max(maxZ,b.maxZ));
        }
        boolean overlaps(Box b) { return minX<=b.maxX&&maxX>=b.minX&&minY<=b.maxY&&maxY>=b.minY&&minZ<=b.maxZ&&maxZ>=b.minZ; }
    }

    public static List<Joint> grounded(SealTentacleStrikeFrame f) { return keyframe(f, WARN + DROP); }

    /**
     * Forward kinematics on half-tick keys; interpolation is intentionally shared with continuous collision.
     * Each key chain has exactly length blocks; inter-key skin rails interpolate in world coordinates.
     */
    public static List<Joint> sample(SealTentacleStrikeFrame f, double age) {
        if (!Double.isFinite(age)) throw new IllegalArgumentException("nonfinite pose age");
        double k = Math.clamp(age,0,LIFE)*2;
        int a = (int) Math.floor(k);
        double t = k-a;
        var first = keyframe(f,a/2.0);
        if(t==0) return first;
        return interpolate(first,keyframe(f,(a+1)/2.0),t);
    }

    private static List<Joint> interpolate(List<Joint> first,List<Joint> second,double t) {
        var out = new ArrayList<Joint>(JOINTS);
        for (int i=0;i<JOINTS;i++) out.add(first.get(i).lerp(second.get(i),t));
        return List.copyOf(out);
    }

    private static List<Joint> keyframe(SealTentacleStrikeFrame f,double age) {
        double base;
        if(age<=WARN) base=blend(.63,1.14,smooth(age/WARN));
        else if(age<=WARN+DROP) {
            double t=(age-WARN)/DROP;
            base=blend(1.14,-.024,t*t*(1.55-.55*t));
        } else base=blend(-.024,.058,smooth((age-WARN-DROP)/RECOVER));
        double lx=f.x(), ly=f.y()+1.29, lz=f.z(), segment=f.length()/(JOINTS-1);
        var out=new ArrayList<Joint>(JOINTS);
        out.add(new Joint(lx,ly,lz,radius(0)));
        for(int i=1;i<JOINTS;i++) {
            double s=(i-.5)/(JOINTS-1);
            // Arch at the shoulder and slender, falling tip. Side curve is signed and fixed until the lease ends.
            double pitch=base + .082*Math.sin(Math.PI * (s+.07)) - .098*s;
            double heading=f.yaw()+.105*Math.sin(Math.PI*s)-.12*s;
            double run=segment*Math.cos(pitch);
            lx+=run*Math.cos(heading); ly+=segment*Math.sin(pitch); lz+=run*Math.sin(heading);
            out.add(new Joint(lx,ly,lz,radius(i/(double)(JOINTS-1))));
        }
        return List.copyOf(out);
    }

    private static double radius(double s) { return .24+.86*Math.pow(1.0-s,1.25); }
    private static double smooth(double t) { return t*t*(3-2*t); }
    private static double blend(double a,double b,double t) { return a+(b-a)*t; }

    /** Radius-aware broad bounds, never a damage test. */
    public static Box bounds(List<Joint> a,List<Joint> b) {
        Box out=null;
        for(var path:List.of(a,b)) for(var j:path) {
            double r=j.radius; var next=new Box(j.x-r,j.y-r,j.z-r,j.x+r,j.y+r,j.z+r);
            out=out==null?next:out.union(next);
        }
        return out;
    }

    public record Sweep(List<Joint> from,List<Joint> to,Box bounds) {
        public Sweep {
            if(bounds==null||from==null||to==null||from.size()!=to.size()||from.size()<2||from.size()>32)
                throw new IllegalArgumentException("Mismatched swept rail geometry");
            from=List.copyOf(from);to=List.copyOf(to);
        }
        public Sweep(List<Joint> from,List<Joint> to) { this(from,to,SealTentacleStrikePose.bounds(from,to)); }
        public boolean hits(Box box) {
            if(!bounds.overlaps(box)) return false;
            for(int i=1;i<from.size();i++)
                if(sweptBone(from.get(i-1),from.get(i),to.get(i-1),to.get(i),box)) return true;
            return false;
        }
    }

    /** Subdivide at every interpolation key, so all moving segment endpoints are linear inside each sweep. */
    public static List<Sweep> sweeps(SealTentacleStrikeFrame f,double from,double to) {
        if(!Double.isFinite(from) || !Double.isFinite(to)) return List.of();
        double begin=Math.max(0,from), end=Math.min(LIFE,to);
        if(end<=begin) return List.of();
        var out=new ArrayList<Sweep>();
        double t=begin;
        var prev=sample(f,t);
        while(t < end) {
            double next=Math.min(end,(Math.floor(t*2)+1)/2.0);
            var pose=sample(f,next);
            out.add(new Sweep(prev,pose)); t=next; prev=pose;
        }
        return List.copyOf(out);
    }

    public static boolean sweptHits(SealTentacleStrikeFrame f,double from,double to,Box box) {
        if(to<=WARN || from>=WARN+DROP) return false;
        for(var sweep:sweeps(f,Math.max(from,WARN),Math.min(to,WARN+DROP)))
            if(sweep.hits(box)) return true;
        return false;
    }

    /** Continuous, tapered capsule vs actual AABB. Prune using maximal motion bound.
     *  Submillimeter unresolved grazing contact never deals damage. */
    public static boolean sweptBone(Joint a,Joint b,Joint c,Joint d,Box box) {
        if(touches(a,b,box,0)||touches(c,d,box,0)) return true;
        return subdivision(a,b,c,d,box,0);
    }

    private static boolean subdivision(Joint a,Joint b,Joint c,Joint d,Box box,int depth) {
        var m=a.lerp(c,.5);var n=b.lerp(d,.5);
        // For each point along a moving bone, center/radius changes cannot exceed the
        // maximum at its endpoints. Expansion here is ONLY a pruning bound, never a positive hit.
        double motion=.5*Math.max(travel(a,c)+Math.abs(a.radius-c.radius),travel(b,d)+Math.abs(b.radius-d.radius));
        if(touches(m,n,box,0)) return true;
        if(motion<=EPS || depth>=15 || !touches(m,n,box,motion)) return false;
        return subdivision(a,b,m,n,box,depth+1) || subdivision(m,n,c,d,box,depth+1);
    }
    private static double travel(Joint a,Joint b) { return Math.hypot(Math.hypot(b.x-a.x,b.y-a.y),b.z-a.z); }

    /** For a fixed tapered bone minimize squared distance to the box minus squared radius.
     *  Coordinate boundary crossings partition the exact function into quadratics. */
    public static boolean touches(Joint a,Joint b,Box o,double inflate) {
        double[] p={a.x,a.y,a.z}, d={b.x-a.x,b.y-a.y,b.z-a.z},
            min={o.minX,o.minY,o.minZ}, max={o.maxX,o.maxY,o.maxZ};
        double[] breaks=new double[8]; int count=1;
        breaks[0]=0;
        for(int i=0;i<3;i++) if(Math.abs(d[i])>1e-10) {
            double u=(min[i]-p[i])/d[i], v=(max[i]-p[i])/d[i];
            if(u>0&&u<1) breaks[count++]=u;
            if(v>0&&v<1) breaks[count++]=v;
        }
        breaks[count++]=1;
        java.util.Arrays.sort(breaks,0,count);
        double r=a.radius+inflate, dr=b.radius-a.radius;
        for(int j=1;j<count;j++) {
            double lo=breaks[j-1],hi=breaks[j],t=(lo+hi)*.5;
            if(hi-lo<1e-12) continue;
            double A=-dr*dr,B=-2*r*dr,C=-r*r;
            for(int i=0;i<3;i++) {
                double position=p[i]+d[i]*t;
                if(position<min[i] || position>max[i]) {
                    double off=p[i]-(position<min[i]?min[i]:max[i]);
                    A+=d[i]*d[i]; B+=2*off*d[i]; C+=off*off;
                }
            }
            if(value(A,B,C,lo)<=0||value(A,B,C,hi)<=0) return true;
            if(A>0) {
                double extremum=-B/(2*A);
                if(extremum>lo && extremum<hi && value(A,B,C,extremum)<=0) return true;
            }
        }
        return false;
    }
    private static double value(double a,double b,double c,double u) { return (a*u+b)*u+c; }
}
