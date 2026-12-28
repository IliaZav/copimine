package me.copimine.client;

import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.ArenaFrame;
import me.copimine.fabric.KilnMotion;
import me.copimine.client.SealSceneMesh.Sink;

/** Shared, world-space geometry for the opening, combat and collapse of the same vault. */
final class AstralVault {
    static final double TAU=Math.PI*2;
    static final Vec3 UP=new Vec3(0,1,0), EAST=new Vec3(1,0,0);
    static double sat(double x){return Math.clamp(x,0.,1.);}
    static double ease(double x){x=sat(x);return x*x*(3-2*x);}
    static int rgba(int color,double opacity){return (color&0xffffff)|((int)Math.round(255*sat(opacity))<<24);}
    static Vec3 spoke(double a){return new Vec3(Math.cos(a),0,Math.sin(a));}
    static void line(Sink s,Vec3 a,Vec3 b,double w0,double w1,int color){
        if((color>>>24)<3)return;
        FinaleCoda.ribbon(s,a,b,w0,w1,color,3);
    }
    static void facet(Sink s,Vec3 a,Vec3 b,double r0,double r1,int tint,double alpha){
        var axis=b.subtract(a).normalize();
        if(axis.lengthSqr()<.9||alpha<.012)return;
        Vec3 x=axis.cross(Math.abs(axis.y)>.94?EAST:UP).normalize(),z=axis.cross(x);
        Vec3 last=x;
        for(int i=1;i<=4;i++){
            var next=switch(i){case 1->z;case 2->x.scale(-1);case 3->z.scale(-1);default->x;};
            int rgb=FinaleCoda.mixRgb(tint,i==1?0xffe6bf:0x110b29,i==1?.25:.14*i);
            s.face(a.add(last.scale(r0)),a.add(next.scale(r0)),b.add(next.scale(r1)),b.add(last.scale(r1)),0,rgba(rgb,alpha),false);
            last=next;
        }
    }
    static void jewel(Sink s,Vec3 p,double w,double h,int col,double alpha){
        facet(s,p.add(0,-h,0),p,.015,w,col,alpha);
        facet(s,p,p.add(0,h,0),w,.015,col,alpha);
        line(s,p.add(0,-1.23*h,0),p.add(0,1.23*h,0),w*.15,w*.04,rgba(0xfff0d7,alpha));
    }
    static double accent(int family,int index,double a,double t){
        double p=switch(family){
            case 1->2*a-t*.086;              // two opposed sweep fronts
            case 2->t*.089;                  // synchronized annular discharge
            case 3->4*a+t*.059;              // alternating quarters
            case 4->index*2.39996+t*.103;    // scattered splinters
            case 5->3*a-.047*t;              // three ascending claws
            case 6->a*2+.24*Math.sin(t*.14);
            default->3*a+t*.019;
        };
        return Math.pow(.5+.5*Math.cos(p),5);
    }
    static Vec3 archPoint(Vec3 c,double r,double h,double a,double u,double show){
        double lift=.34+.47*Math.sin(u*Math.PI);
        return c.add(spoke(a+u*TAU/12).scale(r*(.883-.056*Math.sin(u*Math.PI))))
            .add(0,h*(1-(1-lift)*show),0);
    }
    static void architecture(Sink s,Vec3 c,double radius,double height,double clock,double reveal,
                             int family,int detail,double opacity){
        // Kept only for old renderer bindings. This visual layer is not part of the encounter.
    }
    // A charge travels above eye level from the stones to the crown. After
    // impact the front reverses. Keep the floor clear for actual damage lanes.
    static void surge(Sink s,ArenaFrame f,Vec3 crown,double dt,double fade){
        // Kept only for old renderer bindings. This visual layer is not part of the encounter.
    }

    static void body(Sink s,ArenaFrame f,Vec3 base,double yaw,double height,double dt,double time,double fade){
        // The native Kiln and ForgeChains own phase III. The physical segmented
        // kagune are uncovered only in the final form; the cutscene controls gradual emergence.
        if(f.phase()==3 && f.cast()!=16 && f.engaged()>0)
            Sovereign.mantle(s,base,yaw,height,time,1,f.family(),f.clock(),dt,fade);
    }

    /** R92 Outer 58-radius Arena Horizon Crown: 16 boundary obelisks + floating runic perimeter arcs. */
    static void horizonCrown(Sink s,Vec3 center,double radius,double clock,int family,double fade){
        // Kept only for old renderer bindings. This visual layer is not part of the encounter.
    }
}
