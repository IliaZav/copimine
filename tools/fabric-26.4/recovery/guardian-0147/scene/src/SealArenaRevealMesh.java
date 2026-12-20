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
            double size=.026+(i+.5)/n*.125;
            var a=path(start,end,t1);var b=path(start,end,t2);
            int tint=rgba(174,157,191,(44+108*(i+1.)/n)*sat((ticks+4-age)/4));
            ray(mesh,a,b,size,size*.84,BOLT,tint,detail==0?3:4);
        }
        // A brief joint on the signed route, not a second beam or a ground warning.
        double load=ease(age/4.0)*(1-ease((age-ticks)/3.7));
        if(load>.025){
            var joint=path(start,end,head);
            var back=path(start,end,sat(head-.34/Math.max(1,start.distanceTo(end))));
            ray(mesh,back,joint,.064,.125,GLINT,rgba(215,195,173,168*load),4);
        }
    }
    /** A small fracture rim on the actual journaled position, not a local hit or terrain edit. */
    static void peelRim(Sink mesh,Vec3 at,Vec3 center,long seed,double age,int detail){
        if(age<0||age>=12||detail==0)return;
        var away=new Vec3(at.x-center.x,0,at.z-center.z);
        away=away.horizontalDistanceSqr()<.01?EAST:away.normalize();
        var side=new Vec3(-away.z,0,away.x);
        double strength=ease((age+.35)/2.4)*(1-ease((age-1.6)/10.4));
        int n=detail==2?3:2;
        for(int i=0;i<n;i++){
            double sign=i%2==0?1:-1;
            double y=(i-.82)*.32;
            double z=(.16+.25*rand(seed,708+i))*sign;
            var root=at.add(away.scale(.06)).add(side.scale(z)).add(0,y,0);
            // The hairline splits first, then the loosened edge folds in and drops.
            // One existing ray per seam, driven solely by the journaled block age.
            double open=ease((age+.25-i*.26)/3.2);
            if(open<=.001)continue;
            double fall=ease((age-3-i*.24)/8);
            var drift=away.scale(-.16*fall).add(0,-.42*fall*fall,0);
            root=root.add(drift);
            var split=root.add(side.scale(-.23*sign*open)).add(0,(i%2==0?.23:-.17)*open-.18*fall,0);
            ray(mesh,root,split,.025+.046*strength,.008+.01*open,GLINT,
                rgba(218,173+(int)(31*open),155+(int)(50*fall),165*strength),3);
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
        if(detail>=2&&t>.13&&t<.87){
            // Bisect the already swept volume; neither half can occupy new space.
            var corners=slabCorners(p.point,p.u,p.up,p.v,p.x,p.y,p.z,f.seed);
            double split=.42+.16*rand(f.seed,19);
            double gap=.085*ease((t-.13)/.24)*(1-ease((t-.70)/.17));
            emitSlab(mesh,slice(corners,0,split-gap),material,0xffc7bdc8,1);
            emitSlab(mesh,slice(corners,split+gap,1),material,0xffb5abb8,3);
        }else slab(mesh,p.point,p.u,p.up,p.v,p.x,p.y,p.z,material,0xffc7bdc8,f.seed);
        if(detail>0&&fallAge>1&&t<.84){
            var spark=p.point.add(0,p.y*.71+Math.sin(t*Math.PI)*.14,0);
            var bias=f.outer.scale(-(.34+.22*t));
            ray(mesh,spark,spark.add(bias).add(0,.39,0),p.x*.16,.025,GLINT,
                    rgba(157,171,226,122*(1-t)),3);
        }
    }
    static void ruin(Sink mesh,Ruin r,double appear,int detail){
        if(!Double.isFinite(appear)||appear<.01)return;
        appear=sat(appear);
        Vec3 u=new Vec3(Math.cos(r.yaw),0,Math.sin(r.yaw));
        Vec3 v=new Vec3(-u.z,0,u.x); // Positive v faces the center and must stay walkable.
        Vec3 floor=r.floor.add(0,.014,0);
        int type=Math.floorMod(r.style,6);
        long seed=r.seed;
        // Flat archaeological inlay, inside the small signed floor sample: never suggest a wall.
        floorStone(mesh,floor,u,v,0,-.015,.395,.258,.037*appear,BLACK,0xffb4a9a0,seed);
        // Uneven cutstone, a slate hinge, and a short stamped copper lip,
        // inset into the journaled block rather than extending a fake stair.
        double hand=(type%2==0?1:-1);
        Vec3 bed=floor.add(0,.036*appear,0);
        floorStone(mesh,bed,u,v,-.081*hand,-.038,.171,.196,.059*appear,STONE,0xffeee0c7,seed+6);
        floorStone(mesh,bed,u,v,.218*hand,.010,.112,.206,.041*appear,FROST,0xffb7bec1,seed+7);
        if(detail>0)
            floorStone(mesh,bed,u,v,-.291*hand,.036,.059,.127,.035*appear,CUT,0xffb39991,seed+8);
        Vec3 crown=floor.add(0,.094*appear,0);
        floorStone(mesh,crown,u,v,-.081*hand,.112,.130,.036,.026*appear,METAL,0xffedb37e,seed+78);
        if(detail==2)
            floorStone(mesh,crown,u,v,-.081*hand,.060,.028,.021,.022*appear,METAL,0xffe6c6a9,seed+79);

        // Architectural afterimage: never opaque above 0.1m. The missing courses
        // and cold translucency make it read as a projection, not usable cover.
        switch(type){
            case 0 -> { // Broken double portal; lintel only toward the closed side.
                memory(mesh,floor,u,v,-.68,0,.08,-.32,4.36,-.19,.33,.15,appear,seed,detail);
                memory(mesh,floor,u,v,.65,0,-.03,.72,2.77,-.32,.30,.15,appear,seed+11,detail);
            }
            case 1 -> { // Long uphill buttress.
                memory(mesh,floor,u,v,-.78,0,-.18,.05,3.98,-.39,.43,.19,appear,seed,detail);
                memory(mesh,floor,u,v,.11,0,-.27,.85,1.97,-.44,.36,.19,appear,seed+34,detail);
            }
            case 2 -> { // Three low retaining wall stubs, legible across open paths.
                memory(mesh,floor,u,v,-.61,0,-.21,-.54,1.23,-.33,.27,.12,appear,seed,detail);
                memory(mesh,floor,u,v,0,0,-.31,-.04,1.74,-.39,.30,.14,appear,seed+11,detail);
                memory(mesh,floor,u,v,.65,0,-.20,.60,.92,-.34,.27,.12,appear,seed+32,detail);
            }
            case 3 -> { // Primary tall silhouette with the two edges of a lost bracket.
                memory(mesh,floor,u,v,-.08,0,-.13,-.25,4.90,-.43,.44,.17,appear,seed,detail);
                memory(mesh,floor,u,v,.34,0,-.36,.74,2.21,-.48,.26,.12,appear,seed+22,detail);
            }
            case 4 -> {
                memory(mesh,floor,u,v,-.50,0,-.05,-.36,3.29,-.39,.40,.16,appear,seed,detail);
                memory(mesh,floor,u,v,.62,0,-.11,.41,1.59,-.57,.30,.15,appear,seed+14,detail);
            }
            default -> { // A damaged shoulder, broken inward above the actual passage.
                memory(mesh,floor,u,v,-.51,0,-.15,-.65,2.93,-.42,.33,.23,appear,seed,detail);
                memory(mesh,floor,u,v,.57,0,-.21,.38,3.65,-.37,.32,.14,appear,seed+35,detail);
            }
        }
    }

    private static void floorStone(Sink mesh,Vec3 floor,Vec3 u,Vec3 v,double x,double z,double a,double b,
                                   double height,int mat,int color,long seed) {
        slab(mesh,floor.add(u.scale(x)).add(v.scale(z)).add(0,height*.5,0),u,UP,v,a,height*.5,b,mat,color,seed);
    }

    private static void memory(Sink mesh,Vec3 floor,Vec3 u,Vec3 v,
                               double x0,double y0,double z0,double x1,double y1,double z1,
                               double base,double tip,double appear,long seed,int detail) {
        int courses=y1>4?5:y1>2.65?4:3;
        for(int i=0;i<courses;i++){
            double f=(i+.47)/courses;
            double x=x0+(x1-x0)*f,z=z0+(z1-z0)*f;
            double y=(y0+(y1-y0)*f)*appear;
            double width=base+(tip-base)*f;
            double halfHeight=(y1-y0)/courses*appear*(i+1==courses?.365:.414);
            Vec3 mid=floor.add(u.scale(x)).add(v.scale(z)).add(0,y,0);
            int mat=i%3==1?BRICK:STONE;
            // Lift upper masonry just enough to separate from the dark arena;
            // it is still visibly spectral and never contributes collision.
            int warm=(i%3==1?12:0);
            int color=rgba(139+6*i+warm,141+6*i+warm/2,152+6*i,(146-i*8)*appear);
            Sink memory=(a,b,c,d,m,t,ignored)->mesh.face(a,b,c,d,m,t,true);
            slab(memory,mid,u,UP,v,width,halfHeight,.31-.12*f,mat,color,seed+i);
            if(detail<2||i==0||i>=courses-1||(i+seed)%3!=0)continue;
            // Keep the fine chipped seam off the surface, and keep it darker
            // than a cast warning even at full brightness.
            double end=width*.85;
            var edge=mid.add(v.scale(.327-.12*f)).add(0,halfHeight*.70,0);
            Vec3 p=edge.add(u.scale(-end)),q=edge.add(u.scale(end));
            mesh.face(p,q,q.add(0,.035*appear,0),p.add(0,.054*appear,0),GLINT,rgba(168,155,175,105*appear),true);
        }
    }

    private static void slab(Sink mesh,Vec3 center,Vec3 u,Vec3 w,Vec3 v,double x,double y,double z,
                             int material,int tint,long seed){
        emitSlab(mesh,slabCorners(center,u,w,v,x,y,z,seed),material,tint,-1);
    }
    private static Vec3[] slice(Vec3[] p,double lo,double hi){
        return new Vec3[]{p[0].lerp(p[1],lo),p[0].lerp(p[1],hi),p[3].lerp(p[2],hi),p[3].lerp(p[2],lo),
            p[4].lerp(p[5],lo),p[4].lerp(p[5],hi),p[7].lerp(p[6],hi),p[7].lerp(p[6],lo)};
    }
    private static void emitSlab(Sink mesh,Vec3[] p,int material,int tint,int fracture){
        for(int i=0;i<4;i++){
            int j=(i+1)%4;
            mesh.face(p[i],p[i+4],p[j+4],p[j],i==fracture?CUT:material,i==fracture?0xff9f929e:tint,false);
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
