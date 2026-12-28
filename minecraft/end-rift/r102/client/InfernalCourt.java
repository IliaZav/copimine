package me.copimine.client;

import me.copimine.fabric.event.ArenaFrame;
import me.copimine.fabric.SealSceneTimeline;
import net.minecraft.world.phys.Vec3;
import static me.copimine.client.AstralVault.*;
import me.copimine.client.SealSceneMesh.Sink;

/** Cosmetic meshes only. No replacement floor and no imaginary damage circles. */
final class InfernalCourt {
    static double bell(double t,double peak,double spread){
        double x=(t-peak)/spread;
        return Math.exp(-x*x);
    }
    // Each corner receives one shackle. Link pitch is measured in world space.
    static void shackles(Sink s,ArenaFrame f,Vec3 boss,double yaw,double t,double alpha){
        double age=t*720/Math.max(1,f.duration());
        if(age<24||age>=412)return;
        // The server already renders the four real ropes. Draw the forged sockets
        // and their fracture fronts at the same wall coordinates and contact ticks.
        for(int i=0;i<4;i++){
            int side=(i&1)==0?-1:1;
            double impact=i<2?251:268;
            double u=age-impact;
            double r=Math.clamp(f.radius()-1.5,14.,33.);
            Vec3 out=i<2?new Vec3(side,0,0):new Vec3(0,0,side);
            Vec3 tangent=out.cross(UP);
            Vec3 hub=new Vec3(f.center().x,boss.y+(i<2?5.8:6.2),f.center().z).add(out.scale(r));
            if(i<2&&age<150){
                double k=age-(i==0?32:52);
                var hand=me.copimine.fabric.KilnMotion.handAnchor(boss.x,boss.y,boss.z,(float)Math.toDegrees(yaw),1,27,t,f.tick(),side);
                var wrist=new Vec3(hand.x(),hand.y(),hand.z());
                double a=ease((k-10)/8)*(1-ease((age-99)/42))*alpha;
                for(int j=0;j<8;j++){
                    var d=spoke(j*TAU/8+.15*ease(k/18));
                    var at=wrist.add(d.scale(.49+.46*(1-ease(k/18))));
                    facet(s,at,at.add(0,.45,0),.154,.13,0x52251c,a);
                    line(s,at,at.add(0,.48,0),.041,.032,rgba(0xffc258,a));
                }
            }
            double a=alpha*ease((u+26)/26)*(1-ease((age-355)/57));
            if(a<.006)continue;
            double shock=bell(u,0,7)+.62*bell(age,340,9);
            jewel(s,hub,.58+shock,1.08+shock,0xff8421,a);
            for(int j=0;j<10;j++){
                double angle=j*TAU/10;
                Vec3 d=tangent.scale(Math.cos(angle)).add(0,Math.sin(angle),0);
                Vec3 last=hub.subtract(out.scale(.16));
                for(int k=0;k<4;k++){
                    double span=(.6+k*(1.06+.29*Math.sin(j*31)))*(1+.31*shock);
                    var next=hub.add(d.scale(span)).subtract(out.scale(.14+.13*k))
                        .add(tangent.scale(.27*Math.sin(j*7+k*4)));
                    double grow=ease((u+12-3*k)/10);
                    if(k==0)facet(s,last,next,.39,.61,0x442123,a);
                    line(s,last,next,.17-.03*k,.14-.032*k,rgba(k<2?0xffdc87:0xff591b,a*grow));
                    last=next;
                }
                var ejected=last.subtract(out.scale(2.4*shock));
                facet(s,last,ejected.add(d.scale(.78)),.48,.014,0x652921,a);
            }
        }
    }

    static void coronation(Sink s,ArenaFrame f,double elapsed,double alpha){
        double reveal=ease(elapsed/52),surge=bell(elapsed,61,24);
        if(reveal<.001)return;
        for(int i=0;i<8;i++){
            double a=i*TAU/8,phase=elapsed*.045+i*1.6;
            Vec3 dir=spoke(a),side=spoke(a+TAU/4);
            var base=f.center().add(dir.scale(f.radius()*.949)).add(0,3.8,0);
            var cap=base.add(0,(12+3*(i%2)+Math.sin(phase))*reveal,0);
            var gem=cap.add(0,1.65+.38*Math.cos(phase),0);
            for(int sign:new int[]{-1,1}){
                var root=base.add(side.scale(2.6*sign));
                var shoulder=cap.add(side.scale((1.45+surge)*sign)).subtract(dir.scale(1.65));
                facet(s,root,shoulder,1.08,.32,0x382050,alpha*reveal);
                line(s,shoulder,gem,.17,.025,rgba(0xe4b3ff,alpha*reveal));
            }
            jewel(s,gem,.64+surge,1.4+surge,0xffc97a,alpha*reveal);
            if(elapsed<120){
                var origin=f.center().add(0,15,0);
                double q=ease((elapsed-4*i)/64);
                if(q>.01&&q<.99)line(s,origin.lerp(gem,Math.max(0,q-.22)),origin.lerp(gem,q),
                    .051,.245,rgba(0xffe6aa,alpha*Math.sin(q*Math.PI)));
            }
        }
    }

    static void furnace(Sink sink,ArenaFrame f,double dt,double alpha){
        double t=f.age()+dt,clock=f.tick()+dt;
        boolean intro=f.cast()==27;
        double age=intro?t*720/Math.max(1,f.duration()):720;
        double draw=ease((age-20)/120),tear=bell(age,268,24)+bell(age,340,22);
        if(draw<.005)return;
        double radius=Math.clamp(f.radius()*.94,14,34);
        var center=f.center();
        double burst=switch(f.cast()){
            case 28->bell(t,86,7)+bell(t,98,7)+bell(t,110,7);
            case 29->bell(t,58,11);
            case 30->bell(t,62,8)+bell(t,127,8);
            default->f.cast()>0?bell(t,f.impact(),6):0;
        };
        for(int i=0;i<16;i++){
            double a=TAU*i/16;
            var out=spoke(a);var side=spoke(a+Math.PI*.5);
            double fill=ease((age-30-9*(i%8))/64);
            if(fill<.01)continue;
            double pulse=.5+.5*Math.cos(a*4-clock*.036);
            double heat=.38+.36*pulse+.32*burst+.48*tear;
            double height=5.8+2.0*(i%3)+1.4*heat;
            double wall=radius/Math.max(Math.abs(out.x),Math.abs(out.z));
            var base=center.add(out.scale(wall)).add(0,2.1,0);
            var knee=base.add(0,fill*height*.61,0).subtract(out.scale(.57));
            var tip=knee.add(0,fill*height*.39,0).subtract(out.scale(1.63+tear*1.05));
            double opacity=alpha*fill;
            // Black iron ribs with an open, incandescent inner seam.
            facet(sink,base,knee,.075,1.08,0x402121,opacity);
            facet(sink,knee,tip,1.08,.031,0x361b21,opacity);
            for(int sign:new int[]{-1,1}){
                var root=base.add(side.scale(.12*sign)).subtract(out.scale(.13));
                var socket=knee.add(side.scale(.56*sign)).subtract(out.scale(.66));
                var point=tip.add(side.scale(.09*sign));
                line(sink,root,socket,.043,.15,rgba(0xff4313,opacity*(.48+.38*heat)));
                line(sink,socket,point,.15,.021,rgba(0xffb335,opacity*(.48+.38*heat)));
                var spur=socket.add(side.scale(sign*(.85+heat))).add(0,1.07,0);
                facet(sink,socket,spur,.35,.025,0x8f3621,opacity);
            }
            // Molten perimeter seam rail tying neighboring kiln ribs into one roaring furnace wall (cosmetic only)
            var nout=spoke(TAU*((i+1)%16)/16);
            var nextBase=center.add(nout.scale(radius/Math.max(Math.abs(nout.x),Math.abs(nout.z)))).add(0,2.1,0);
            line(sink,base.subtract(out.scale(.25)),nextBase.subtract(spoke(TAU*((i+1)%16)/16).scale(.25)),
                .09+.06*heat,.09+.06*heat,rgba(0xff5214,opacity*(.34+.34*heat)));
            // Liquid threads descend from the hot ribs. Their ends evaporate above the floor.
            if(age>208){
                double k=clock*.027+i*.618;k-=Math.floor(k);
                var from=knee.subtract(out.scale(1.08));
                double pouring=ease((age-208)/120)*opacity;
                var drop=from.add(.07*Math.sin(a+clock*.18),-k*k*(from.y-center.y-1.42),0);
                line(sink,from,drop,.055,.105,rgba(0xff7514,pouring*(1-k*k)));
                jewel(sink,drop,.109,.22,0xff9b24,pouring*Math.sin(Math.PI*k));
            }
            // A wave of embers races around the room, then draws inward at the rupture.
            for(int j=0;j<3;j++){
                double q=clock*(.011+.002*j)+i*.381+j*.32;q-=Math.floor(q);
                var p=center.add(spoke(a+.11*Math.sin(6*q+i)).scale(radius*(.96-.24*q-.26*tear)))
                    .add(0,.37+q*(6.8+heat),0);
                line(sink,p,p.add(side.scale(.06)).add(0,.18+.38*heat,0),.046,.003,
                    rgba(j==0?0xffdda2:0xff5717,alpha*draw*Math.sin(Math.PI*q)));
            }
        }
        // Immediate blazing transformation waves sweeping along all 4 square arena walls right as the 4 wall chains lock in!
        double wallIgnite=ease((age-245)/55);
        if(wallIgnite>.01){
            double sq=radius;
            for(int side=0;side<4;side++){
                Vec3 c0=center.add((side==0||side==3?-sq:sq),1.2,(side<2?-sq:sq));
                Vec3 c1=center.add((side==0||side==1?sq:-sq),1.2,(side==1||side==2?sq:-sq));
                for(int seg=0;seg<8;seg++){
                    double u0=seg/8.,u1=(seg+1)/8.;
                    Vec3 p0=c0.lerp(c1,u0),p1=c0.lerp(c1,u1);
                    double lift=4.5*wallIgnite*(.74+.22*Math.sin((8*side+seg)*TAU/8+clock*.052));
                    double next=4.5*wallIgnite*(.74+.22*Math.sin((8*side+seg+1)*TAU/8+clock*.052));
                    line(sink,p0,p1,.22*wallIgnite,.22*wallIgnite,rgba(0xff6b14,alpha*wallIgnite*.85));
                    line(sink,p0.add(0,lift,0),p1.add(0,next,0),.16*wallIgnite,.16*wallIgnite,rgba(0xffcf6e,alpha*wallIgnite*.75));
                }
            }
        }
        if(!intro)return;
        for(int i=0;i<8;i++){
            double k=sat((age-252-i*3)/110);
            if(k<=0||k>=1)continue;
            var d=spoke(i*TAU/8);
            var prev=center.add(d.scale(radius)).add(0,6.5,0);
            for(int j=0;j<10;j++){
                double p=sat(k-.035*(9-j));
                var cur=center.add(d.scale(radius*(1-ease(p)))).add(0,6.5+4.5*Math.sin(Math.PI*p)-3.2*p,0);
                if(j>0)line(sink,prev,cur,.028*j,.032*j,rgba(j<6?0xff4b0d:0xffdf8a,alpha*Math.sin(Math.PI*k)));
                prev=cur;
            }
        }
    }

    static void cast(Sink s,ArenaFrame f,Vec3 boss,double yaw,double height,double dt,double opacity){
        int id=f.cast();
        if(id<=0||id==27||id==16||f.duration()<3||f.phase()<2)return;
        double t=f.age()+dt,hit=Math.max(2,f.impact()),end=f.duration();
        if(id==30)hit=t<90?58:123;
        if(id==28)hit=t<103?96:t<116?109:122;
        if(id==29)hit=64;
        double progress=sat(t/end),wind=ease(t/Math.min(hit,14))*(1-ease((t-end+10)/10));
        if(wind<.01)return;
        double peak=bell(t,hit,4.7);
        boolean kiln=f.phase()==2;
        int hue=kiln?0xff8019:0xe9a4ff,bright=kiln?0xffe6a3:0xffe7c7;
        var front=spoke(yaw+Math.PI*.5);var right=spoke(yaw);
        var hub=boss.add(0,height*.77,0);
        // Keep each pattern close to the caster. Actual hazard lanes are drawn by the game.
        int pattern=f.family()>0?f.family():switch(id){
            case 8,9,11,15->1;case 2,10,29->2;case 5,13,28->3;
            case 3,6,14->4;case 30->5;default->6;
        };
        double w=opacity*wind,scale=Math.clamp(height*.46,1.5,4);
        int count=switch(pattern){case 1->2;case 2->3;case 3->8;case 4->7;case 5->2;default->12;};
        for(int i=0;i<count;i++){
            double a=i*TAU/count;
            switch(pattern){
                case 1->{
                    Vec3 prev=null;
                    for(int j=0;j<15;j++){
                        double q=j/14.,turn=yaw+a+progress*4.85-q*1.54;
                        var p=hub.add(spoke(turn).scale(scale*(1+.47*peak+.16*q))).add(0,(q-.5)*scale*(id==9?1.27:.66),0);
                        if(prev!=null)line(s,prev,p,.17*(1-q)+.01,.14*(1-q)+.008,rgba(j<4?bright:hue,w*(1-q)));
                        prev=p;
                    }
                }
                case 2->{
                    double y=scale*(i*.37+.56-1.5*ease((t-hit+9)/12));
                    double r=scale*(.52+i*.15+peak*.91);
                    for(int j=0;j<18;j++){
                        double b=j*TAU/18+a*.12;
                        line(s,hub.add(spoke(b).scale(r)).add(0,y,0),hub.add(spoke(b+.32).scale(r)).add(0,y,0),
                            .04+.07*peak,.026,rgba(i==2?bright:hue,w*.81));
                    }
                }
                case 3->{
                    var d=spoke(a+t*.032);
                    var root=hub.add(d.scale(scale*.83)).add(0,-.8,0);
                    var tip=root.add(d.scale(.4+peak)).add(0,scale*(.7+peak+.21*Math.sin(t*.21+i)),0);
                    facet(s,root,tip,.23,.012,0x633040,w);
                    line(s,root.add(d.scale(.23)),tip,.082,.017,rgba(bright,w));
                }
                case 4->{
                    double spread=(i-3)*(.31-.13*progress);
                    var dir=front.yRot((float)spread);
                    var p=hub.add(dir.scale(scale*(.81+peak))).add(0,(i%2)*.45,0);
                    jewel(s,p,.135,.35,hue,w);
                    line(s,p,p.subtract(dir.scale(.55+peak)),.091,.011,rgba(bright,w));
                }
                case 5->{
                    double hand=i==0?-1:1;
                    var prev=hub.add(right.scale(hand*scale*.43));
                    for(int j=1;j<=11;j++){
                        double q=j/11.;
                        var next=hub.add(right.scale(hand*scale*(.43+.75*Math.sin(q*2.7))))
                           .add(front.scale(scale*q*(1+peak))).add(0,Math.sin(4*q+t*.096),0);
                        facet(s,prev,next,.123,.082,kiln?0xb23613:0x852970,w);
                        line(s,prev.add(0,.1,0),next.add(0,.1,0),.045,.022,rgba(hue,w));
                        prev=next;
                    }
                }
                default->{
                    var d=right.scale(Math.cos(a+t*.064)).add(0,Math.sin(a+t*.064),0);
                    var focus=hub.add(front.scale(.62*scale));
                    var p=focus.add(d.scale(scale*(.65-.38*progress+peak*.43)));
                    line(s,p,p.add(front.scale(.7+peak)).add(d.scale(-.24)),.096,.008,rgba(i%3==0?bright:hue,w));
                }
            }
        }
    }

    static void eclipse(Sink s,Vec3 roof,double radius,double height,double age,double alpha){
        double reveal=ease((age-32)/84)*(1-ease((age-510)/62));
        if(reveal<.005||radius<10||height<10)return;
        GuardianRegalia.keystones(s,roof,radius,height,age,reveal*alpha);
        double r=Math.min(15,radius*.32)*reveal;
        double impact=0;
        for(int i=0;i<8;i++)impact+=bell(age,SealSceneTimeline.impact(i),3.7);
        var center=roof.add(0,-.72,0);
        for(int i=0;i<48;i++){
            double a=i*TAU/48+age*.0036,b=a+TAU/48;
            var d=spoke(a);var next=spoke(b);
            Vec3 p=center.add(d.scale(r)),q=center.add(next.scale(r));
            // Hollow iris leaves the existing fracture and the rising actor visible.
            double iris=.54+.085*Math.sin(6*a+age*.032)-.08*impact;
            var inside=center.add(d.scale(r*iris)).add(0,-.54,0);
            var edge=center.add(next.scale(r*(.54+.085*Math.sin(6*b+age*.032)-.08*impact))).add(0,-.54,0);
            s.face(p,q,edge,inside,0,rgba(0x160c26,.92*reveal*alpha),false);
            line(s,inside,edge,.10,.079,rgba(0xff4076,(.72+.28*impact)*reveal*alpha));
            if(i%3==0){
                var tip=inside.add(d.scale(-r*.103)).add(0,-(.82+1.6*impact)*reveal,0);
                facet(s,inside,tip,.32,.01,0x82244d,reveal*alpha);
                line(s,tip,p,.024,.09,rgba(0xff97ac,.69*reveal*alpha));
            }
        }
        for(int i=0;i<8;i++){
            double t=age-SealSceneTimeline.impact(i);
            if(t< -16||t>22)continue;
            var d=spoke(i*Math.PI/4);
            var start=center.add(d.scale(r));
            var end=roof.add(d.scale(radius*.82)).add(0,-height*.63,0);
            var last=start;
            for(int j=1;j<=16;j++){
                double p=j/16.;
                var cur=start.lerp(end,p).add(0,Math.sin(Math.PI*p)*.09*height,0);
                double flash=bell(t+16-16*p,0,4.6);
                line(s,last,cur,.062+.19*flash,.049+.17*flash,rgba(0xffcf98,alpha*(.23+flash)*ease((t+16)/5)*(1-ease(t/22))));
                last=cur;
            }
            if(t>0)jewel(s,end,.62,1.42,0xffaf9a,alpha*(1-ease(t/22)));
        }
    }
}
