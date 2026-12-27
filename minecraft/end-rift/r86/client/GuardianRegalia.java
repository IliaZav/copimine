package me.copimine.client;

import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.ArenaFrame;
import me.copimine.fabric.SealSceneTimeline;
import me.copimine.client.SealSceneMesh.Sink;
import static me.copimine.client.AstralVault.*;

/** Rigid lamellae rotate on paired shoulder pins. No billboard or camera dependency. */
final class GuardianRegalia {
    static double beat(int id,double t,int impact){
        return switch(id){
            case 27 -> 340;
            case 28 -> t<102.5?96:t<115.5?109:122;
            case 29 -> 64;
            case 30 -> t<90.5?58:123;
            default -> impact;
        };
    }
    static void emit(Sink sink,ArenaFrame f,Vec3 feet,double yaw,double h,double dt,double alpha){
        int p=f.phase(),id=f.cast();
        if(id==16||alpha<.01)return;
        boolean kiln=p==2,sky=p==3;
        int metal=switch(p){case 0->0x454667;case 1->0x46205a;case 2->0x4b221f;default->0x382344;};
        int fire=switch(p){case 0->0x82eafc;case 1->0xec77fb;case 2->0xff731b;default->0xffd692;};
        double t=f.age()+dt,clock=f.tick()+dt;
        if(id==27)t=t*720/Math.max(1,f.duration());
        double hit=beat(id,t,f.impact()),since=t-hit;
        boolean cast=id>0&&hit>0&&t<=(id==27?720:f.duration());
        double pressure=cast?ease((since+24)/23)*(1-ease(since/6)):0;
        double recoil=cast?InfernalCourt.bell(since,4,3.8):0;
        double rise=id==27?ease((t-180)/160):1;
        if(rise<.001)return;
        var front=spoke(yaw+TAU/4);
        var right=spoke(yaw);
        int vanes=p+2;
        for(int side=-1;side<=1;side+=2){
            var outer=right.scale(side);
            double pull=id==30&&((side<0)==(t<90.5))?pressure:0;
            var pivot=feet.add(0,h*(.71+.009*Math.sin(clock*.086)),0)
                    .add(outer.scale(.215*h)).subtract(front.scale(.126*h));
            for(int j=0;j<vanes;j++){
                double layer=j/(vanes-1.);
                double show=id==27?ease((t-180-j*24)/84):1;
                if(show<.01)continue;
                double spread=.5+layer*1.41-.34*pressure+.38*recoil+.26*pull;
                var axis=outer.scale(Math.sin(spread)).add(0,Math.cos(spread),0)
                    .subtract(front.scale(.32+layer*.35)).normalize();
                var pin=pivot.add(0,-layer*.105*h,0).add(outer.scale((1-show)*h*.9));
                double length=h*(.145+.034*p)*(1-.19*layer);
                var edge=pin.add(axis.scale(length));
                var tip=edge.add(axis.scale(length*.39)).add(0,h*.052,0);
                facet(sink,pin,edge,h*.032,h*.061,metal,alpha*show);
                facet(sink,edge,tip,h*.061,.004,metal,alpha*show);
                var ridge=edge.add(front.scale(.063*h));
                line(sink,pin,ridge,h*.004,h*.012,rgba(fire,(.48+.43*pressure)*show*alpha));
                line(sink,ridge,tip,h*.012,.004,rgba(fire,show*alpha));
                if(cast){
                    double u=(since-1-j*1.8)/16;
                    if(u>0&&u<1){
                        var ash=tip.add(outer.scale(h*.32*u)).add(0,h*(.53*u-.64*u*u),0);
                        line(sink,ash,ash.add(axis.scale(h*.086*(1-u))),h*.011,.002,
                            rgba(kiln?0xffd682:fire,alpha*(1-u*u)));
                    }
                }
            }
        }
        // Split circlet evolves distinctly across all 4 phases while leaving face and fists unobstructed.
        double scale=h*(sky?.46:kiln?.39:p==1?.34:.30)*rise;
        var hub=feet.add(0,h*(sky?.89:kiln?.88:.85),0).subtract(front.scale(.27*h));
        int count=sky?13:kiln?9:p==1?7:5;
        for(int i=0;i<count;i++){
            double angle=TAU*(.05+.40*i/(count-1.));
            var d=right.scale(Math.cos(angle)).add(0,Math.sin(angle),0);
            double step=(i%2==0?(sky||kiln?.22:.16):(.07+.02*p))+.18*pressure+.04*Math.sin(i+clock*.064);
            var base=hub.add(d.scale(scale*(1+.095*recoil)));
            var tip=base.add(d.scale(scale*step));
            facet(sink,base,tip,h*(sky||kiln?.023:.018),.001,metal,rise*alpha*(sky||kiln?1:.88));
            line(sink,base.add(front.scale(h*.025)),tip,.012*h,.002,rgba(fire,rise*alpha*(sky||kiln?1:.72)));
        }
    }

    /** Return stroke after each ceiling discharge. Fragments stay outside the inner combat lanes. */
    static void keystones(Sink s,Vec3 roof,double radius,double height,double age,double fade){
        for(int i=0;i<8;i++){
            double local=age-SealSceneTimeline.impact(i);
            if(local<=0||local>=64)continue;
            double a=TAU*i/8;
            for(int j=-1;j<=1;j++){
                double u=sat((local-4*Math.abs(j))/58);
                double alpha=ease(u*8)*(1-ease((u-.75)*4))*fade;
                if(alpha<.01)continue;
                double r=radius*(.82-.55*ease(u));
                var d=spoke(a+j*.12*u+.46*u*u);
                var pos=roof.add(d.scale(r)).add(0,height*(-.63+.55*u+.125*Math.sin(Math.PI*u)),0);
                var axis=spoke(a+u*5).scale(.62).add(0,Math.sin(4*u+j),0).normalize();
                double size=(j==0?1.18:.64)*Math.min(1,radius/42);
                facet(s,pos.subtract(axis.scale(size)),pos,.01,.46*size,0x442941,alpha);
                facet(s,pos,pos.add(axis.scale(size)),.46*size,.01,0x834262,alpha);
                var tail=pos.add(d.scale(2.6*u)).add(0,-2.8,0);
                line(s,tail,pos,.012,.16*size,rgba(0xff785d,.79*alpha));
                line(s,pos.subtract(axis.scale(size)),pos.add(axis.scale(size*1.2)),.07,.02,rgba(0xffde9d,alpha));
            }
        }
    }
}
