package me.copimine.client;

import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.*;
import me.copimine.client.SealSceneMesh.Sink;
import static me.copimine.client.AstralVault.*;

/** The articulated mantle never owns collision. Real ground carriers remain separate. */
final class Sovereign {
    static double power(SealClock q,double dt){
        double t=q.age()+dt;
        return ease(t/Math.max(1,q.wind()))*(1-ease((t-q.wind()-q.active())/Math.max(1,q.recover())));
    }
    static void mantle(Sink s,Vec3 base,double yaw,double h,double time,double emerge,int family,
                        SealClock q,double dt,double alpha){
        if(emerge<.005||alpha<.01)return;
        var right=spoke(yaw);
        var front=spoke(yaw+TAU/4);
        var aim=q.heading().horizontalDistanceSqr()>.01?q.heading().multiply(1,0,1).normalize():front;
        var spine=base.add(0,h*.66,0).subtract(front.scale(h*.154));
        double t=q.age()+dt;
        double release=ease((t-q.wind()+6)/10)*(1-ease((t-q.wind()-q.active())/Math.max(1,q.recover())));
        double tension=power(q,dt);
        double beat=bell(t,q.wind()+3,7)*tension;
        int hue=switch(family){
            case 1->0xffab68;case 2->0x88ccff;case 3->0xff6354;
            case 4->0xdf97ff;case 5->0xff5077;case 6->0xffe6ad;default->0xcf76f4;
        };
        for(int n=0;n<6;n++){
            int side=(n&1)*2-1,row=n/2;
            double open=ease((emerge-.11*row)/.78);
            if(open<.002)continue;
            double bloom=alpha*open;
            var anchor=spine.add(right.scale(side*.117*h)).add(0,h*(.12-.104*row),0);
            Vec3 prev=anchor,outer=null,inner=null;
            int links=12;
            for(int j=0;j<=links;j++){
                double u=(double)j/links, bend=u*u, lag=time-u*6-row*3;
                double oscillation=Math.sin(lag*.072+row*1.41+side*.4);
                double sweep=0,y=0,z=0;
                switch(family){
                    case 1 -> { // wind across the torso, unwind in order
                        sweep=side*(-.54*tension+1.12*release);
                        y=-.34*release;z=.39*release;
                    }
                    case 2 -> { // concentric waves, released from the low pair first
                        double crest=Math.sin((t-q.wind())*.24+row*.98-u*3)*release;
                        y=.29*crest+.24*tension;sweep=.27*tension;z=.28*crest;
                    }
                    case 3 -> {y=.69*tension-1.42*release;z=.43*release;sweep=-.11*tension;}
                    case 4 -> {
                        double dart=bell(t,q.wind()+n*3.1,5)*tension;
                        sweep=.28*tension;y=.35*tension-.29*dart;z=.87*dart;
                    }
                    case 5 -> {sweep=.32*tension-.84*release;z=1.03*release;y=(row-1)*.38*release;}
                    case 6 -> {sweep=-.68*tension;z=.47*tension-.25*beat;y=(row-1)*.34*tension;}
                }
                double lateral=side*((.85+.22*row)*u+.28*Math.sin(Math.PI*u)+sweep*bend);
                double vertical=(.99-.53*row)*u+.42*Math.sin(Math.PI*u)+bend*(.12*oscillation+y);
                double behind=-.56*Math.sin(Math.PI*u)-.24*u+.10*bend*Math.cos(lag*.09);
                var p=anchor.add(right.scale(h*open*lateral)).add(front.scale(h*open*behind))
                        .add(aim.scale(h*open*bend*z)).add(0,h*open*vertical,0);
                double w=.096*h*open*(1-.94*Math.pow(u,1.42))*(1+.26*beat);
                var rib=right.scale(side*.28).add(0,.84,0).subtract(front.scale(.31)).normalize();
                Vec3 top=p.add(rib.scale(w)),bottom=p.subtract(rib.scale(w*.75));
                if(j>0){
                    double width=w+.009*h*open;
                    facet(s,prev,p,width,w,j%2==0?0x35143c:0x24102e,bloom);
                    var fin=outer.lerp(top,.56).add(rib.scale(width*(.71+.62*tension)))
                        .add(prev.subtract(p).scale(.32));
                    facet(s,outer,fin,width*.69,.006,0x522056,bloom);
                    line(s,fin,top,.019,.045,rgba(hue,bloom*.81));
                    double pulse=bell(u,((time*.024+row*.25)%1.25)-.1,.145);
                    line(s,inner,bottom,width*.20,w*.20,rgba(hue,bloom*(.48+.38*pulse+.14*tension)));
                    if(j==links){
                        var edge=p.subtract(prev).normalize();
                        var tip=p.add(edge.scale(.22*h*open)).add(rib.scale(.08*h*open));
                        facet(s,prev,tip,.069*h*open,.006,0x813775,bloom);
                        line(s,bottom,tip,.085,.007,rgba(0xffe0b0,bloom));
                    }
                }
                prev=p;outer=top;inner=bottom;
            }
        }
    }
    static double bell(double t,double peak,double width){
        double f=(t-peak)/width;
        return Math.exp(-f*f);
    }
    static void sectors(Sink sink,ArenaFrame f,double dt,double fade){
        double t=VaultSector.age(f.engaged())+dt;
        if(t<VaultSector.WIND||t>VaultSector.END)return;
        double cancel=f.claimed()<0?0:ease((f.returnAge()+dt)/9);
        double k=ease((t-VaultSector.WIND)/10)*(1-ease((t-VaultSector.HIT)/34));
        double alpha=k*fade*(1-cancel);
        if(alpha<.01)return;
        double r=f.radius(),rise=bell(t,VaultSector.HIT,7),charge=ease((t-VaultSector.WIND)/76);
        double near=VaultSector.INNER*r,far=VaultSector.OUTER*r;
        Vec3 floor=f.center().add(0,.126,0);
        int hue=f.claimed()>=0?0x65ffe3:0xff6174;
        for(int i=0;i<3;i++){
            double a=VaultSector.bearing(f.generation(),f.engaged(),i);
            Vec3 prev=null,prevRim=null;
            for(int j=0;j<=8;j++){
                var d=spoke(a+VaultSector.ARC*(j/4.-1));
                var inner=floor.add(d.scale(near));var outer=floor.add(d.scale(far));
                if(j>0){
                    line(sink,prev,inner,.074,.074,rgba(hue,alpha));
                    line(sink,prevRim,outer,.114,.114,rgba(hue,alpha));
                    sink.face(prev,inner,outer,prevRim,0,rgba(hue,alpha*(.07+.07*charge+.18*rise)),true);
                    line(sink,prevRim.lerp(prev,charge),outer.lerp(inner,charge),.14,.14,rgba(0xffc28b,alpha));
                }
                if(j==0||j==8)line(sink,inner,outer,.117,.117,rgba(hue,alpha));
                var hinge=outer.add(0,12+2*Math.cos(j*.78),0);
                var point=outer.lerp(inner,.33).add(0,7-6.95*rise,0);
                facet(sink,hinge,point,.55,.013,0x4a163e,alpha);
                line(sink,hinge.add(0,1,0),point,.21,.036,rgba(hue,alpha));
                if(rise>.035)line(sink,inner,outer.add(0,5*rise,0),.09,.29,rgba(0xffdaae,alpha*rise));
                prev=inner;prevRim=outer;
            }
        }
    }
}
