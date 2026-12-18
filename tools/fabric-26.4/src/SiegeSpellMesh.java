package me.copimine.client;

import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegeBallistics;
import me.copimine.fabric.SiegeVisualFrame;
import net.minecraft.world.phys.Vec3;
import static me.copimine.client.RiftSpellGeometry.Material.*;
import static me.copimine.client.RiftSpellGeometry.*;
import static me.copimine.endevent.domain.RamMovingEarthquakePolicy.*;

/** Authored Wave 6 silhouettes, anchored to authoritative impact, lock and cast frames. */
public final class SiegeSpellMesh {
    private static final double TAU=2*Math.PI;
    private static final Vec3 UP=new Vec3(0,1,0);
    private static final int IVORY=0xEBD2A7, OXIDE=0x583D35, VIOLET=0xB28BD9;
    private SiegeSpellMesh(){}

    public static boolean owns(Protocol.Fx fx){
        return fx.kind()==Protocol.Fx.BATTERY || SiegeFxIds.warning(fx.label()) || switch(fx.label()){
            case SiegeVisualFrame.CHARGE,SiegeVisualFrame.HORN_PREP,SiegeVisualFrame.HORN_HIT,
                 SiegeVisualFrame.WALL,SiegeVisualFrame.RAM_CONTACT,SiegeVisualFrame.PLATE,SiegeVisualFrame.FORT_BREAK,
                 SiegeVisualFrame.REINFORCE,SiegeVisualFrame.RISE,SiegeVisualFrame.TREMOR,SiegeVisualFrame.ARCHER_DRAW,
                 SiegeVisualFrame.ARCHER_RELEASE,SiegeVisualFrame.HOOF,SiegeVisualFrame.SPIDER,
                 SiegeVisualFrame.ORDNANCE_IMPACT -> true;
            default -> false;
        };
    }

    static void emit(Protocol.Fx f,Vec3 p,Vec3 absoluteEnd,double age,int detail,Sink out){
        double t=Math.clamp(age/Math.max(1,f.ticks()),0,1);
        int color=f.color()&0xffffff;
        if(SiegeFxIds.warning(f.label())){
            var normal=direction((int)f.b());
            target(out,p,normal,Math.clamp(f.a(),.4,4),t,detail,color);return;
        }
        if(f.kind()==Protocol.Fx.BATTERY){
            // The authored missile itself lives in its cutout/UV pass. Only the
            // small ignition volume is emitted here, at the exact muzzle.
            var shot=new SiegeBallistics(p,absoluteEnd,SiegeFxIds.cannon(f.label()));
            if(age<7){
                var v=shot.at(.8).subtract(p).normalize();
                muzzle(out,p,v,1-t,.80*(1-age/7),true,color);
            }
            return;
        }
        switch(f.label()){
            case SiegeVisualFrame.CHARGE -> lane(out,p,absoluteEnd,t,detail,color);
            case SiegeVisualFrame.HORN_PREP,SiegeVisualFrame.HORN_HIT ->
                    horn(out,p,f.a(),f.b(),f.c(),t,detail,color,f.label().equals(SiegeVisualFrame.HORN_HIT));
            case SiegeVisualFrame.PLATE -> burst(out,p,f.a(),f.b(),t,detail,color,0);
            case SiegeVisualFrame.FORT_BREAK -> burst(out,p,f.a(),f.b(),t,detail,color,1);
            case SiegeVisualFrame.WALL,SiegeVisualFrame.RAM_CONTACT -> burst(out,p,f.a(),f.b(),t,detail,color,2);
            case SiegeVisualFrame.SPIDER -> burst(out,p,.73,f.b(),t,1,color,2);
            case SiegeVisualFrame.ORDNANCE_IMPACT ->
                    ordnance(out,p,direction((int)f.b()),f.a(),f.c()>.5,t,detail,color);
            case SiegeVisualFrame.HOOF -> hoof(out,p,f.a(),f.b(),t,detail,color);
            case SiegeVisualFrame.TREMOR -> brace(out,p,f.a(),f.b(),t,detail,color);
            case SiegeVisualFrame.REINFORCE,SiegeVisualFrame.RISE -> rise(out,p,f.a(),f.b(),t,detail,color);
            case SiegeVisualFrame.ARCHER_DRAW,SiegeVisualFrame.ARCHER_RELEASE -> {
                var d=new Vec3(f.a(),f.b(),f.c()).normalize();
                boolean draw=f.label().equals(SiegeVisualFrame.ARCHER_DRAW);
                muzzle(out,p,d,draw?t:1-t,draw?.28:.34*(1-t),!draw,color);
            }
            default -> { }
        }
    }
    private static Vec3 direction(int i){return switch(i){
        case 0->new Vec3(0,-1,0);case 2->new Vec3(0,0,-1);case 3->new Vec3(0,0,1);
        case 4->new Vec3(-1,0,0);case 5->new Vec3(1,0,0);default->UP;
    };}
    private static void ordnance(Sink out,Vec3 p,Vec3 normal,double scale,boolean cannon,double t,int detail,int color){
        var side=orthogonal(normal);var up=side.cross(normal).normalize();
        var start=p.add(normal.scale(.055));
        double r=scale*(.29+.76*t);
        double alpha=221*(1-t);
        int pieces=(cannon?7:9)+2*detail;
        for(int i=0;i<pieces;i++){
            double a=TAU*(i+.22)/pieces;
            var arm=side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            double rise=(.26+.095*(i%3))*Math.sin(Math.PI*t)+.21;
            var center=start.add(arm.scale(r*(.75+.16*(i%3)))).add(normal.scale(rise));
            var axis=normal.add(arm.scale(.38+.55*t)).normalize();
            crystal(out,center,axis,(cannon?.062:.11)*(1-.28*t),scale*(.18+.04*(i%3)),4,
                    i%3==0?STONE:CRYSTAL,tint(i%3==0?OXIDE:color,alpha));
            if(cannon && i%2==0){
                var tip=center.add(axis.scale(.16+.48*t));
                tube(out,center,tip,.037,.014,4,CURRENT,tint(IVORY,alpha*.88),true);
            }
            if(!cannon && i%2==0){
                var a0=plane(start.add(normal.scale(.043)),side,up,r*.68,a);
                var a1=plane(start.add(normal.scale(.043)),side,up,r*.68,a+.31);
                var b0=plane(start.add(normal.scale(.085)),side,up,r,a);
                var b1=plane(start.add(normal.scale(.085)),side,up,r,a+.31);
                out.face(a0,b0,b1,a1,STONE,tint(color,alpha*.74));
            }
        }
    }
    private static void target(Sink out,Vec3 at,Vec3 normal,double r,double t,int detail,int color){
        var u=RiftSpellGeometry.orthogonal(normal);var w=u.cross(normal).normalize();
        var base=at.add(normal.scale(.055));
        int sides=detail==0?16:24;
        double pulse=.5+.5*Math.sin((3*t+.15)*TAU);
        for(int i=0;i<sides;i++){
            double a=TAU*i/sides,b=TAU*(i+1)/sides;
            var p=plane(base,u,w,r,a);var q=plane(base,u,w,r,b);
            var pin=plane(base,u,w,r-.18,a);var qin=plane(base,u,w,r-.18,b);
            out.face(pin,p,q,qin,STONE,tint(OXIDE,211));
            tube(out,p,q,.057,.057,4,CRYSTAL,tint(color,150+68*pulse),false);
            if(i%4==0){
                var center=plane(base,u,w,r-.27,a+.13);
                crystal(out,center.add(normal.scale(.045)),normal,.081,.14+.23*t,4,CRYSTAL,tint(IVORY,173));
            }
        }
        for(int j=0;j<4;j++){
            double a=Math.PI*.5*j;
            tube(out,plane(base,u,w,.26,a),plane(base,u,w,.52+t*.29,a),.031,.055,4,CURRENT,tint(color,136+84*t),true);
        }
    }
    private static void lane(Sink out,Vec3 from,Vec3 to,double t,int detail,int color){
        var d=to.subtract(from);double length=d.horizontalDistance();
        if(length<.16 || length>SiegeVisualFrame.MAX_CHARGE_PATH+.001)return;
        var side=new Vec3(-d.z,0,d.x).normalize();
        var half=side.scale(SiegeVisualFrame.chargeHalfWidth(side));
        for(double sign:new double[]{-1,1}){
            var left=from.add(half.scale(sign));var right=to.add(half.scale(sign));
            tube(out,left,right,.060,.060,4,STONE,tint(OXIDE,209),true);
            tube(out,left.add(0,.044,0),right.add(0,.044,0),.019,.025,4,CRYSTAL,tint(color,138+72*t),true);
        }
        int stripes=Math.clamp((int)(length/1.95),1,detail==0?11:17);
        for(int i=0;i<stripes;i++){
            double q=(i+.28+.28*t)/stripes,next=Math.min(1,q+.26/stripes);
            var center=from.lerp(to,next).add(0,.06,0);
            var backward=from.lerp(to,q).add(0,.06,0);
            int opacity=(int)(115+58*Math.pow(.5+.5*Math.cos((q-t)*TAU),2));
            tube(out,backward.add(half.scale(.39)),center,.051,.035,4,CURRENT,tint(color,opacity),true);
            tube(out,backward.add(half.scale(-.39)),center,.051,.035,4,CURRENT,tint(color,opacity),true);
        }
    }
    private static void horn(Sink out,Vec3 p,double r,double angle,double half,double t,int detail,int color,boolean hit){
        int count=detail==0?14:22;
        double alpha=hit?225*(1-t):136+70*t;
        for(int i=0;i<count;i++){
            double a=angle-half+2*half*i/count,b=angle-half+2*half*(i+1)/count;
            var outerA=az(p,r,a,0);var outerB=az(p,r,b,0);
            double in=r-(hit?.38:.096);
            Vec3 innerA=az(p,in,a,0),innerB=az(p,in,b,0);
            double h=hit?(.21+.41*Math.sin(Math.PI*(i+.5)/count))*(1-.5*t):.058;
            out.face(outerA,outerA.add(0,h,0),outerB.add(0,h,0),outerB,hit?CURRENT:STONE,tint(color,alpha*.73));
            out.face(innerA.add(0,h*.36,0),innerB.add(0,h*.36,0),outerB.add(0,h,0),outerA.add(0,h,0),CRYSTAL,tint(color,alpha));
        }
        if(!hit){
            for(double a:new double[]{angle-half,angle+half})tube(out,p,az(p,r,a,0),.037,.041,4,CRYSTAL,tint(color,162),true);
        }else for(double a:new double[]{angle-.57,angle,angle+.57}){
            var at=az(p,r*(.66+.23*t),a,.36+.37*t);
            crystal(out,at,new Vec3(Math.cos(a),.55,Math.sin(a)),.11,.30,4,CURRENT,tint(IVORY,alpha*.84));
        }
    }
    private static void brace(Sink out,Vec3 p,double radius,double heading,double t,int detail,int color){
        double r=radius*(.68+.26*t);
        for(int i=0;i<6;i++){
            double a=heading+i*Math.PI/3,b=a+.56+.22*t;
            Vec3 a0=az(p,r,a,.02),b0=az(p,r,b,.02),a1=az(p,r-.26,a,.02),b1=az(p,r-.26,b,.02);
            out.face(a1,a0,b0,b1,STONE,tint(OXIDE,206));
            tube(out,a0,b0,.051,.052,4,CRYSTAL,tint(color,129+85*t),true);
            if(i%2==0){
                var at=az(p,r,a+.20,.10+.16*t);
                crystal(out,at,UP,.076,.24+.19*t,4,CRYSTAL,tint(IVORY,116+81*t));
            }
        }
    }
    private static void hoof(Sink out,Vec3 p,double radius,double yaw,double t,int detail,int color){
        double alpha=225*(1-t);
        for(int i=0;i<4;i++){
            double a=yaw+(i-1.5)*.84;
            Vec3 joint=az(p,radius*.61,a,.06),tip=az(p,radius*(.71+.28*t),a+.26,.032);
            tube(out,p,joint,.062,.047,4,CRYSTAL,tint(color,alpha),true);
            tube(out,joint,tip,.046,.023,4,CURRENT,tint(color,alpha*.78),true);
        }
        burst(out,p,radius,yaw,t,detail,color,2);
    }
    private static void rise(Sink out,Vec3 p,double scale,double angle,double t,int detail,int color){
        for(int i=0;i<6+2*detail;i++){
            double a=angle+TAU*i/(6+2*detail),radius=scale*(.90-.23*t);
            Vec3 root=az(p,radius,a,.034),above=az(p,radius*.77,a,.15+.87*t);
            crystal(out,root.lerp(above,.5),above.subtract(root),.065+.03*(i%3),.20+.40*t,4,
                    i%2==0?CRYSTAL:STONE,tint(color,167*(1-t)));
        }
    }
    private static void muzzle(Sink out,Vec3 at,Vec3 axis,double step,double size,boolean released,int color){
        if(axis.lengthSqr()<.8 || size<.01)return;
        var end=at.add(axis.scale(released?.35+.60*step:.54));
        tube(out,at,end,size*.42,size*.12,6,released?CURRENT:CRYSTAL,tint(color,released?183*step:116+53*step),true);
        var u=RiftSpellGeometry.orthogonal(axis);var v=axis.cross(u);
        for(int i=0;i<4;i++){
            double a=Math.PI*.5*i+.14;
            var atFace=plane(at.add(axis.scale(.11)),u,v,size*(released?.62:.87),a);
            crystal(out,atFace,axis,.043,.12+.17*step,4,CRYSTAL,tint(IVORY,released?165*step:95+61*step));
        }
    }
    private static void burst(Sink out,Vec3 at,double scale,double yaw,double t,int detail,int color,int style){
        double r=Math.clamp(scale,.25,3.8);
        int count=(style==0?7:style==1?6:5)+2*detail;
        double life=1-t;
        for(int i=0;i<count;i++){
            double a=yaw+(i-(count-1)*.5)*.62;
            double flight=r*(.25+(i%3)*.10)*2.8*t;
            double rise=(style==0?.58:style==1?.40:.23)+.096*(i%4);
            var q=az(at,flight,a,rise*4*t*life-(style==1?.45*t*t:.11*t*t));
            var axis=new Vec3(Math.cos(a)*(.76+t),.6+Math.cos(6*t+i),Math.sin(a)*(.76+t));
            double size=(style==0?.18:style==1?.16:.09)+.022*(i%3);
            crystal(out,q,axis,size,r*(style==0?.59:.36)*(1-.26*t),style==1?6:4,
                    i%3==0?CRYSTAL:STONE,tint(i%3==0?color:OXIDE,220*life));
        }
    }

    /** Render only the part of the footprint allowed by a bounded local occlusion lease. */
    public static void fault(Protocol.Shock packet,double age,Vec3 camera,int segments,boolean[] clear,Sink out){
        if(age<0 || age>=BEAT_FRONT_TICKS || segments<8 || segments>64)return;
        double step=FRONT_MAX_RADIUS/BEAT_FRONT_TICKS,far=Math.min(FRONT_MAX_RADIUS,(age+1)*step),near=Math.max(.016,far-step);
        if(far<=near+.01)return;
        var p=new Vec3(packet.x(),packet.y()+.047,packet.z()).subtract(camera);
        double alpha=202*Math.min(1,(BEAT_FRONT_TICKS-age)/4);
        int tone=packet.finale()?0xE2B480:VIOLET;
        for(int i=0;i<segments;i++){
            if(clear!=null && (!clear[i] || !clear[(i+1)%segments]))continue;
            double a=TAU*i/segments,b=TAU*(i+1)/segments;
            double fold=packet.finale()?.32:.19;
            double h0=fold*(.52+.48*Math.pow(Math.sin(a*7+.78),2));
            double h1=fold*(.52+.48*Math.pow(Math.sin(b*7+.78),2));
            var a0=az(p,far,a,0);var b0=az(p,far,b,0);
            var ar=az(p,far-step*.25,a,h0);var br=az(p,far-step*.25,b,h1);
            var a1=az(p,near,a,.015);var b1=az(p,near,b,.015);
            out.face(a0,ar,br,b0,STONE,tint(OXIDE,alpha));
            out.face(a1,b1,br,ar,CRYSTAL,tint(tone,alpha));
            if(i%5==1 && far>1 && alpha>78){
                var root=az(p,far-step*.53,a+.28*(b-a),.045);
                crystal(out,root,UP,.058,.17+fold*.48,4,CURRENT,tint(tone,alpha*.79));
            }
        }
    }
    private static Vec3 plane(Vec3 p,Vec3 x,Vec3 z,double r,double a){return p.add(x.scale(r*Math.cos(a))).add(z.scale(r*Math.sin(a)));}
    private static Vec3 az(Vec3 p,double r,double a,double h){return p.add(r*Math.cos(a),h,r*Math.sin(a));}
}
