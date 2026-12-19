package me.copimine.client;

import java.util.function.Predicate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Bounded, true world geometry for the arena reveal. Packet anchors, not guesses, own origins. */
final class SealArenaRevealMesh {
    static final int BLACK=0, CUT=1, STONE=2, BOLT=3, METAL=4, BRICK=5, FROST=6, GLINT=7;
    static final int MAX_BATCH_TICKS=70;
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final Vec3 EAST=new Vec3(1,0,0);
    private SealArenaRevealMesh(){}
    interface Sink {void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int material,int tint,boolean emissive);}
    record Fragment(Vec3 anchor,Vec3 outer,Vec3 landing,Vec3 half,int material,long seed,boolean grounded){}
    record Ruin(Vec3 floor,double yaw,int style,long seed){}
    static double sat(double x){return Math.clamp(x,0,1);}
    static double ease(double x){x=sat(x);return x*x*(3-2*x);}
    static double rand(long seed,int index){
        long n=seed+0x9e3779b97f4a7c15L*(index+1L);
        n=(n^(n>>>30))*0xbf58476d1ce4e5b9L;
        n=(n^(n>>>27))*0x94d049bb133111ebL;
        return ((n^(n>>>31))>>>11)*0x1.0p-53;
    }
    static double flight(Vec3 from,Vec3 to){return Math.clamp(from.distanceTo(to)*.255+4,7,19);}
    static Vec3 path(Vec3 start,Vec3 end,double t){
        t=sat(t);
        var p=start.lerp(end,t).add(0,Math.sin(t*Math.PI)*Math.min(3.0,start.distanceTo(end)*.10),0);
        return new Vec3(p.x,Math.min(p.y,Math.max(start.y,end.y)),p.z);
    }
    static Vec3 pulseAt(Vec3 start,Vec3 end,double age){return path(start,end,age/flight(start,end));}
    static void pulse(Sink mesh,Vec3 start,Vec3 end,double age,int detail){
        double ticks=flight(start,end);
        if(age<0 || age>ticks+4.0 || start.distanceToSqr(end)<.04)return;
        int n=detail==0?4:7;
        double head=sat(age/ticks), rear=sat((age-5.8)/ticks);
        if(head-rear<.0002)return;
        for(int i=0;i<n;i++){
            double t1=rear+(head-rear)*i/n,t2=rear+(head-rear)*(i+1)/n;
            double size=.03+(i+.5)/n*.24;
            var a=path(start,end,t1);var b=path(start,end,t2);
            int tint=rgba(143,166,255,(74+151*(i+1.)/n)*sat((ticks+4-age)/4));
            ray(mesh,a,b,size,size*.84,BOLT,tint,detail==0?3:4);
        }
    }
    static Fragment fragment(Vec3 anchor,Vec3 center,Vec3 landed,int material,long seed,boolean grounded){
        return fragment(anchor,center,landed,new Vec3(.5,.5,.5),material,seed,grounded);
    }
    static Fragment fragment(Vec3 anchor,Vec3 center,Vec3 landed,Vec3 half,int material,long seed,boolean grounded){
        var outward=new Vec3(anchor.x-center.x,0,anchor.z-center.z);
        if(outward.horizontalDistanceSqr()<.01)outward=EAST;
        return new Fragment(anchor,outward.normalize(),landed,half,material,seed,grounded);
    }
    static Vec3 destination(Vec3 anchor,Vec3 center,long seed){
        var f=fragment(anchor,center,anchor,0,seed,true);
        var side=new Vec3(-f.outer.z,0,f.outer.x);
        return anchor.add(f.outer.scale(2.8+rand(seed,60)*6.8))
                .add(side.scale((rand(seed,61)-.5)*3.2));
    }
    static Vec3 fragmentAt(Fragment piece,double age){
        if(age<=0)return piece.anchor;
        // Interpolate between the real cell and a clipped, outward floor point.
        // Gravity is quadratic vertically; horizontal deceleration is not a teleport.
        double time=fallTime(piece),t=sat(age/time);
        double h=t*(2-t);
        Vec3 ground=piece.landing;
        return new Vec3(piece.anchor.x+(ground.x-piece.anchor.x)*h,
                piece.anchor.y+(ground.y-piece.anchor.y)*t*t,
                piece.anchor.z+(ground.z-piece.anchor.z)*h);
    }
    private static double fallTime(Fragment piece){
        return Math.clamp(13+Math.abs(piece.anchor.y-piece.landing.y)*.71,13,28);
    }
    private record Pose(Vec3 point,Vec3 u,Vec3 up,Vec3 v,double x,double y,double z) {}

    private static Pose pose(Fragment f,double fallAge,double fade) {
        double tumbled=ease(fallAge/fallTime(f));
        double size=(.82+rand(f.seed,23)*.13)*fade;
        double roll=(rand(f.seed,14)-.5)*11*tumbled;
        double yaw=rand(f.seed,15)*2.1*tumbled;
        var u=new Vec3(Math.cos(yaw),Math.sin(roll)*.79,Math.sin(yaw)).normalize();
        var v=new Vec3(-u.z,0,u.x).normalize();
        return new Pose(fragmentAt(f,fallAge),u,v.cross(u),v,
                f.half.x*size,f.half.y*size*(.96-.19*tumbled),f.half.z*size*.93);
    }

    private static AABB hull(Fragment f,double time) {
        var p=pose(f,time,1);
        var corners=slabCorners(p.point,p.u,p.up,p.v,p.x,p.y,p.z,f.seed);
        var box=new AABB(corners[0],corners[0]);
        for (int i=1;i<corners.length;i++) box=box.minmax(new AABB(corners[i],corners[i]));
        return box;
    }

    static double restClearance(Fragment f) {
        // Retain a small visible gap against voxel contact, without sinking a
        // tall tilted lintel into the floor at the end of the animation.
        return f.landing.y-hull(f,fallTime(f)).minY+.065;
    }

    static boolean clearFlight(Fragment f,Predicate<AABB> empty) {
        double time=fallTime(f);
        int steps=Math.clamp((int)Math.ceil((f.anchor.distanceTo(f.landing)+f.half.length()*2.2)/.78),8,42);
        AABB previous=hull(f,0);
        for(int i=1;i<=steps;i++){
            AABB now=hull(f,time*i/steps), middle=hull(f,time*(i-.5)/steps);
            // Union both endpoints and the signed mid-pose: even a thin pane
            // between probes is not skipped. The result is conservative.
            if(!empty.test(previous.minmax(now).minmax(middle).inflate(.018)))return false;
            previous=now;
        }
        return true;
    }

    static void fragment(Sink mesh,Fragment f,double fallAge,int detail){
        if(fallAge>48)return;
        double time=fallTime(f);
        double t=sat(Math.max(0,fallAge)/time);
        double vanish=f.grounded?1-ease((fallAge-time-9)/13):1-ease((fallAge-time*.63)/(time*.37));
        if(vanish<.02)return;
        var p=pose(f,fallAge,vanish);
        int material=f.material==2?METAL:f.material==1?STONE:BLACK;
        slab(mesh,p.point,p.u,p.up,p.v,p.x,p.y,p.z,material,0xffc7bdc8,f.seed);
        if(detail>0&&fallAge>1&&t<.84){
            var spark=p.point.add(0,p.y*.71+Math.sin(t*Math.PI)*.14,0);
            var bias=f.outer.scale(-(.34+.22*t));
            ray(mesh,spark,spark.add(bias).add(0,.39,0),p.x*.16,.025,GLINT,
                    rgba(157,171,226,122*(1-t)),3);
        }
    }
    static void ruin(Sink mesh,Ruin r,double appear,int detail){
        if(appear<.01)return;
        Vec3 u=new Vec3(Math.cos(r.yaw),0,Math.sin(r.yaw)),v=new Vec3(-u.z,0,u.x);
        Vec3 p=r.floor;
        int type=Math.floorMod(r.style,6);
        long seed=r.seed;
        // A low socket/plinth stays inside the same bounded footprint.
        ruinStone(mesh,p,u,v,0,-.05,0,1.30,.26,.88,appear,BLACK,0xffb7acbf,seed+7);
        switch(type){
            case 0 -> { // Broken, tall twin lancet piers; no visual door or crossbar.
                for(int s=-1;s<=1;s+=2)for(int i=0;i<(s<0?5:3);i++)
                    ruinStone(mesh,p,u,v,s*(.79+.045*i),.45+i*.88,0,.53-.034*i,.52,.57-i*.028,appear,
                            i%3==0?BRICK:BLACK,i==4?0xffa19fb8:0xffbfb3c5,seed+s*8+i);
                ruinStone(mesh,p,u,v,-1.03,4.54,.08,.54,.32,.50,appear,CUT,0xffb3abbf,seed+21);
            }
            case 1 -> { // Stump of a diagonal buttress under tension.
                for(int i=0;i<7;i++)
                    ruinStone(mesh,p,u,v,-1.31+i*.25,.49+i*.65,-.18+i*.06,.84-i*.064,.44,.53,appear,
                            i%3==2?BRICK:BLACK,0xffb8abbc,seed+i);
                ruinStone(mesh,p,u,v,.40,4.95,.31,.43,.37,.45,appear,CUT,0xffcac0d3,seed+9);
            }
            case 2 -> { // Wide, low stepped revetment.
                for(int i=-2;i<=2;i++)
                    for(int j=0;j<3-Math.abs(i);j++)
                        ruinStone(mesh,p,u,v,i*.65,.36+j*.59,j*.28-.22,.42,.39,.65-j*.12,appear,
                                j==2?CUT:BRICK,0xffbeb0ba,seed+i*3+j);
            }
            case 3 -> { // Distinct fluted obelisk, split at the summit.
                for(int i=0;i<7;i++){
                    ruinStone(mesh,p,u,v,0,.53+i*.7,.04,.67-i*.035,.40,.73-i*.047,appear,
                            i==2||i==5?METAL:STONE,0xffa7a5b7,seed+i);
                    if(detail>0&&i<6)ruinStone(mesh,p,u,v,.59-i*.021,.48+i*.7,.15,.13,.36,.19,
                            appear,BLACK,0xffaf9aba,seed+i+71);
                }
                ruinStone(mesh,p,u,v,-.28,5.25,.04,.29,.45,.37,appear,CUT,0xffb2a1be,seed+9);
            }
            case 4 -> { // Cropped pair of flying ledges over a low wall.
                for(int i=0;i<4;i++)ruinStone(mesh,p,u,v,-.84,.5+i*.74,.04,.57,.45,.58,appear,
                        i==3?CUT:BLACK,0xffc4b8c5,seed+i);
                for(int i=0;i<3;i++)ruinStone(mesh,p,u,v,.60+i*.20,.53+i*.38,.40-i*.31,.53,.44,.48,
                        appear,BRICK,0xff9f9eae,seed+8+i);
                ruinStone(mesh,p,u,v,-.42,3.2,-.18,.74,.24,.47,appear,METAL,0xffada6bf,seed+5);
            }
            default -> { // Two broken retaining ribs with a missing middle course.
                for(int j=-1;j<=1;j+=2)for(int i=0;i<(j<0?4:5);i++)
                    ruinStone(mesh,p,u,v,j*(.60+i*.115),.48+i*.72,j*.23,.45-i*.02,.48,
                            .57-i*.053,appear,i==3?CUT:STONE,0xffbdb0c7,seed+3*i+j);
            }
        }
        if(detail>0)for(int i=0;i<4;i++){
            double px=(rand(seed,96+i)-.50)*3.32,pz=(rand(seed,106+i)-.50)*2.20;
            ruinStone(mesh,p,u,v,px,.03,pz,.19+rand(seed,116+i)*.15,.12,.19,
                    appear,CUT,0xffb3a5b9,seed+28+i);
        }
    }
    private static void ruinStone(Sink mesh,Vec3 base,Vec3 u,Vec3 v,double x,double y,double z,
                                  double a,double b,double c,double appear,int mat,int color,long seed){
        var p=base.add(u.scale(x)).add(v.scale(z)).add(0,y*appear,0);
        slab(mesh,p,u,UP,v,a,b*appear,c,mat,color,seed);
    }
    private static void slab(Sink mesh,Vec3 center,Vec3 u,Vec3 w,Vec3 v,double x,double y,double z,
                             int material,int tint,long seed){
        Vec3[] p=slabCorners(center,u,w,v,x,y,z,seed);
        for(int i=0;i<4;i++){
            int j=(i+1)%4;
            mesh.face(p[i],p[j],p[j+4],p[i+4],material,tint,false);
        }
        mesh.face(p[7],p[6],p[5],p[4],material==BLACK?CUT:material,tint,false);
        mesh.face(p[0],p[1],p[2],p[3],material,tint,false);
    }
    private static Vec3[] slabCorners(Vec3 center,Vec3 u,Vec3 w,Vec3 v,
                                      double x,double y,double z,long seed){
        var p=new Vec3[8];
        double shape=(rand(seed,4)-.5)*x*.38;
        for(int i=0;i<8;i++){
            double a=(i==0||i==3||i==4||i==7)?-x:x;
            double b=(i==0||i==1||i==4||i==5)?-z:z;
            double h=(i<4?-1:1)*y;
            if(i>=4){a=a*.86+shape; b=b*.91;}
            p[i]=center.add(u.scale(a)).add(w.scale(h)).add(v.scale(b));
        }
        return p;
    }
    private static void ray(Sink mesh,Vec3 a,Vec3 b,double w0,double w1,int mat,int tint,int sides){
        Vec3 dir=b.subtract(a).normalize();
        if(dir.lengthSqr()<.01)return;
        Vec3 u=dir.cross(Math.abs(dir.y)>.94?EAST:UP).normalize(),v=dir.cross(u);
        for(int i=0;i<sides;i++){
            Vec3 l=around(u,v,(double)i/sides),r=around(u,v,(double)(i+1)/sides);
            mesh.face(a.add(l.scale(w0)),a.add(r.scale(w0)),b.add(r.scale(w1)),b.add(l.scale(w1)),mat,tint,true);
        }
    }
    private static Vec3 around(Vec3 u,Vec3 v,double f){return u.scale(Math.cos(f*Math.PI*2)).add(v.scale(Math.sin(f*Math.PI*2)));}
    private static int rgba(int r,int g,int b,double a){return (int)Math.clamp(a,0,255)<<24|r<<16|g<<8|b;}
}
