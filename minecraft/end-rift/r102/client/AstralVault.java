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
        if(radius<30||height<12||reveal<=0||opacity<.005)return;
        double r=Math.min(128,radius),h=Math.min(52,height);
        int count=detail>0?8:5;
        int light=switch(family){case 1,3->0xffad6b;case 4,6->0xf1a9ff;default->0xa7cdff;};
        for(int i=0;i<12;i++){
            double a=TAU*i/12;
            double power=accent(family,i,a,clock);
            double show=ease((reveal-.17*(i%3))/.66), fade=opacity*show;
            if(fade<.005)continue;
            var outward=spoke(a);var x=spoke(a+Math.PI*.5);
            var pad=archPoint(c,r,h,a,0,show);
            var top=pad.add(0,h*.14*show,0);
            var foot=pad.add(0,-h*.23*show,0);
            facet(s,foot,pad,.055,1.28,0x423268,fade);
            facet(s,pad,top,1.28,.08,0x66518c,fade);
            var gem=pad.subtract(outward.scale(1.38));
            jewel(s,gem,.57,1.29+.55*power,light,fade);
            for(int sign:new int[]{-1,1}){
                var elbow=gem.add(x.scale(sign*1.67)).add(0,1.03,0);
                line(s,foot,elbow,.048,.17,rgba(0xe4b47d,.88*fade));
                line(s,elbow,top,.17,.028,rgba(0xffe4ad,.84*fade));
                var tip=elbow.add(x.scale(sign*.85)).add(0,1.9+power*1.5,0);
                facet(s,elbow,tip,.41,.026,0x9f87cf,fade);
            }
            var prev=pad;
            for(int j=1;j<=count;j++){
                double u=(double)j/count;
                var point=archPoint(c,r,h,a,u,show);
                double pulse=accent(family,i,a+u*TAU/12,clock);
                double bevel=.34+.21*Math.abs(Math.cos(Math.PI*u));
                facet(s,prev,point,bevel,bevel*.94,0x493167,.9*fade);
                line(s,prev.add(0,-.52,0),point.add(0,-.52,0),.067,.063,rgba(light,fade*(.37+.63*pulse)));
                if(detail>0)line(s,prev.add(0,.64,0),point.add(0,.64,0),.053,.053,rgba(0xf8ce92,.62*fade));
                if(j==count/2)jewel(s,point.add(0,-1.02,0),.38,.88,0xe2c3ff,.9*fade);
                prev=point;
            }
            // Stained-glass vanes track the active family, suspended above the playable deck.
            var pivot=c.add(spoke(a+.19).scale(.57*r)).add(0,h*(.87+.02*Math.sin(a+clock*.033)),0);
            var edge=gem.lerp(pivot,.58).add(0,h*.16,0);
            line(s,gem,edge,.095,.15,rgba(0xc8abfe,fade*(.24+.47*power)));
            line(s,edge,pivot,.15,.035,rgba(light,fade*(.40+.48*power)));
            Vec3 left=edge.add(x.scale(1.7+power*1.24)),right=edge.subtract(x.scale(1.7+power*1.24));
            s.face(gem,left,pivot,right,3,rgba(light,fade*(.085+.15*power)),true);
            if(detail>0){
                double k=clock*.016+i*.23;k-=Math.floor(k);
                var point=k<.5?gem.lerp(edge,k*2):edge.lerp(pivot,k*2-1);
                jewel(s,point,.18,.43,0xffdea6,fade*Math.sin(k*Math.PI));
            }
        }
    }
    // A charge travels above eye level from the stones to the crown. After
    // impact the front reverses. Keep the floor clear for actual damage lanes.
    static void surge(Sink s,ArenaFrame f,Vec3 crown,double dt,double fade){
        var q=f.clock();
        double t=q.wind()>0?q.age()+dt:f.age()+dt;
        double release=q.wind()>0?q.wind():f.impact();
        double total=q.wind()>0?release+q.active()+q.recover():f.duration();
        if(release<2||total<3||t<=0||t>=total)return;
        double phase=(t-release)/(t<release?release:Math.max(1,total-release));
        double pulse=Math.abs(phase),opacity=fade*(1-ease((pulse-.76)/.24));
        int stride=f.family()==2?1:f.family()==5?4:f.family()==6?6:3;
        int hue=phase<0?0xcbb1ff:0xffdd94;
        for(int i=f.family()%stride;i<12;i+=stride){
            var end=archPoint(f.center(),f.radius(),40,i*TAU/12,0,1);
            Vec3 prev=null;
            for(int j=0;j<=9;j++){
                double p=sat(pulse-Math.signum(phase)*j*.029);
                Vec3 point=crown.lerp(end,p).add(0,Math.sin(p*Math.PI)*12,0);
                if(j==0)jewel(s,point,.31,.52,hue,opacity);
                else line(s,prev,point,.18-.017*j,.16-.017*j,rgba(hue,opacity*(1-j*.095)));
                prev=point;
            }
        }
    }

    static void seal(Sink s,Vec3 pos,int slot,double t,double alpha,boolean collected,Vec3 target,double returnAge){
        if(collected){
            if(returnAge>=30)return;
            Vec3 from=pos.add(0,1,0);
            for(int j=0;j<12;j++){
                double p=sat((returnAge-j*.67)/22),q=sat((returnAge-(j+1)*.67)/22);
                Vec3 a=from.lerp(target,p).add(0,Math.sin(p*Math.PI)*9,0);
                Vec3 b=from.lerp(target,q).add(0,Math.sin(q*Math.PI)*9,0);
                line(s,a,b,.21-j*.015,.20-j*.015,rgba(0x7affdc,1.-j/12.));
            }
            return;
        }
        if(alpha<.01)return;
        for(int j=0;j<36;j++){
            double a=TAU*j/36;
            var p=pos.add(spoke(a).scale(2.25));
            line(s,p,pos.add(spoke(a+TAU/36).scale(2.25)),.055,.055,rgba(0x5dffe0,alpha));
            if(j%3==0)line(s,p,p.subtract(spoke(a).scale(j%9==0?.62:.26)),.075,.022,rgba(0xfaf2b9,alpha));
        }
        // Countdown retreats around the existing seal, entirely inside its real pickup radius.
        double left=sat((372-((t-1)%400))/356);
        for(int j=0;j<20;j++){
            double lit=sat(left*20-j);
            if(lit<=.001)break;
            double a=TAU*j/20;
            var a0=pos.add(spoke(a).scale(1.81)).add(0,.045,0);
            var a1=pos.add(spoke(a+lit*.254).scale(1.81)).add(0,.045,0);
            line(s,a0,a1,.064,.043,rgba(left<.15?0xffde9c:0x74ffce,alpha*.85));
        }
        var c=pos.add(0,1.52+.19*Math.sin(t*.1+slot),0);
        jewel(s,c,.39,.86,0x43f8cd,alpha);
        for(int sign:new int[]{-1,1}){
            var d=spoke(.044*t+slot).scale(.88*sign);
            line(s,c.add(0,1.17,0),c.add(d),.024,.08,rgba(0xffe6ad,alpha));
            line(s,c.add(d),c.add(0,-1.17,0),.08,.024,rgba(0x75fff1,alpha));
        }
        line(s,c.add(0,1.3,0),c.add(0,11,0),.19,.018,rgba(0x78ffd8,.46*alpha));
    }
    static void body(Sink s,ArenaFrame f,Vec3 base,double yaw,double height,double dt,double time,double fade){
        int phase=f.phase();
        double t=f.age()+dt,hit=f.impact(),u=sat(t/Math.max(1,f.duration()));
        double attack=f.cast()==0||f.cast()==16?0:Math.sin(Math.PI*u);
        double kick=attack*Math.exp(-Math.pow((t-hit)/4.2,2));
        Vec3 right=spoke(yaw),front=spoke(yaw+Math.PI*.5);
        var back=base.add(0,height*.68,0).subtract(front.scale(height*.17));
        if(phase==2){
            if(f.cast()>=8&&f.cast()<=11){
                for(int side:new int[]{-1,1}){
                    for(int i=0;i<5;i++){
                        double t0=t-i*1.35,t1=t0-1.35;
                        if(t1<0)break;
                        var p=KilnMotion.handAnchor(base.x,base.y,base.z,(float)Math.toDegrees(yaw),1,f.cast(),t0,time-i*1.35,side);
                        var q=KilnMotion.handAnchor(base.x,base.y,base.z,(float)Math.toDegrees(yaw),1,f.cast(),t1,time-(i+1)*1.35,side);
                        Vec3 start=new Vec3(p.x(),p.y(),p.z()),end=new Vec3(q.x(),q.y(),q.z());
                        if(start.distanceToSqr(end)>.015)line(s,start,end,.13-i*.021,.11-i*.021,
                            rgba(i<2?0xffdb75:0xe75212,fade*attack*(1-i*.17)));
                    }
                }
                return;
            }
            if(f.cast()<28||f.cast()>30)return;
            for(int side:new int[]{-1,1}){
                var anchor=KilnMotion.handAnchor(base.x,base.y,base.z,(float)Math.toDegrees(yaw),1,f.cast(),t,time,side);
                var wrist=new Vec3(anchor.x(),anchor.y(),anchor.z());
                var axis=new Vec3(anchor.dirX(),anchor.dirY(),anchor.dirZ());
                var x=axis.cross(Math.abs(axis.y)>.93?EAST:UP).normalize();
                var z=x.cross(axis);
                double local=f.cast()==30?t-(side<0?0:65):t;
                double pull=f.cast()==30?ease((local-23)/30)*(1-ease((local-59)/17)):attack;
                if(pull<.01)continue;
                for(int j=0;j<8;j++){
                    double a=j*TAU/8+side*(time*.036+pull*.83);
                    Vec3 d=x.scale(Math.cos(a)).add(z.scale(Math.sin(a)));
                    var pin=wrist.add(d.scale(.48+.20*pull));
                    var tail=pin.subtract(axis.scale(.85+.75*pull));
                    facet(s,pin,tail,.106,.017,0x9f3f21,pull*fade);
                    line(s,pin.add(d.scale(.08)),tail,.057,.012,rgba(j%2==0?0xffdc7a:0xff6a24,pull*fade));
                }
            }
            return;
        }
        if(phase==3)Sovereign.mantle(s,base,yaw,height,time,1,f.family(),f.clock(),dt,fade);
        int blades=phase==0?2:phase==1?4:0;
        int core=phase==0?0x8be5ff:phase==1?0xffb55a:0xffd878;
        double size=height*(phase==0?.44:phase==1?.64:1.08);
        for(int side:new int[]{-1,1})for(int j=0;j<blades;j++){
            double v=(j+.5)/blades;
            double beat=.055*Math.sin(.079*time-3*v);
            double opening=.76+attack*.44+kick*.18+beat;
            var root=back.add(right.scale(side*.27*size)).add(0,size*(.22-.46*v),0);
            var bend=root.add(right.scale(side*size*(.38+.28*v)*opening)).subtract(front.scale(size*.36))
                    .add(0,size*(.22-.28*v+beat),0);
            var tip=bend.add(right.scale(side*size*(.44+.38*Math.sin(v*Math.PI))*opening))
                    .add(front.scale(size*(kick*.72-.34))).add(0,size*(1.05-1.38*v+.28*attack),0);
            double w=size*(phase==3?.088+.024*attack:.062+.018*attack);
            facet(s,root,bend,w*.62,w,phase==0?0x245768:phase==1?0x5e2518:0x1b0b2e,.96*fade);
            facet(s,bend,tip,w,.012,phase==3?0x5d1d82:phase==1?0x8a3016:0x56408c,.94*fade);
            line(s,bend.add(0,w,0),tip,.052+.036*attack,.012,rgba(core,fade*(.60+.40*attack)));
            if(phase>0)jewel(s,bend.add(0,w,0),phase==3?.14:.085,phase==3?.32:.18,core,fade);
        }
        // R92 Phase IV Sovereign Dual Astrolabe Eclipse Halo + Orbiting Rift Monoliths
        if(phase==3){
            Vec3 crownHub=base.add(0,height*1.16,0).subtract(front.scale(height*.10));
            double haloR=height*.58*(1.0+.14*attack);
            int segs=24;
            for(int i=0;i<segs;i++){
                double a0=TAU*i/segs+time*.018, a1=TAU*(i+1)/segs+time*.018;
                Vec3 p0=crownHub.add(right.scale(Math.cos(a0)*haloR)).add(0,Math.sin(a0)*haloR*.70,0);
                Vec3 p1=crownHub.add(right.scale(Math.cos(a1)*haloR)).add(0,Math.sin(a1)*haloR*.70,0);
                line(s,p0,p1,.11,.11,rgba(i%3==0?0xffe49c:0xc96eff,.90*fade));
                // Inner counter-rotating golden astrolabe ring
                double b0=TAU*i/segs-time*.031, b1=TAU*(i+1)/segs-time*.031;
                double inR=haloR*.64;
                Vec3 ip0=crownHub.add(right.scale(Math.cos(b0)*inR)).add(0,Math.sin(b0)*inR*.66,0).add(front.scale(.14));
                Vec3 ip1=crownHub.add(right.scale(Math.cos(b1)*inR)).add(0,Math.sin(b1)*inR*.66,0).add(front.scale(.14));
                line(s,ip0,ip1,.07,.07,rgba(i%2==0?0xffdc85:0x82ebff,.82*fade));
                if(i%3==0){
                    double spireScale=1.52+.36*attack+.25*kick;
                    Vec3 spire=crownHub.add(right.scale(Math.cos(a0)*haloR*spireScale)).add(0,Math.sin(a0)*haloR*.98*spireScale,0);
                    facet(s,p0,spire,.22,.015,0x220c38,.94*fade);
                    line(s,p0,spire,.055,.014,rgba(0xffd4ff,.86*fade));
                }
            }
            // Ground-level abyssal sovereignty sigil + 6 floating obsidian rift monoliths tilting outward on impacts
            double sigR=Math.max(4.4,height*.80);
            for(int i=0;i<24;i++){
                double a0=TAU*i/24-time*.014, a1=TAU*(i+1)/24-time*.014;
                Vec3 g0=base.add(spoke(a0).scale(sigR)).add(0,.16,0);
                Vec3 g1=base.add(spoke(a1).scale(sigR)).add(0,.16,0);
                line(s,g0,g1,.10,.10,rgba(i%4==0?0xffcf7a:0x9b4dff,.74*fade));
                if(i%4==0){
                    double hover=1.85+.45*Math.sin(time*.08+i)+.95*attack;
                    Vec3 obBase=base.add(spoke(a0).scale(sigR*1.06)).add(0,.35+.25*Math.sin(time*.08+i),0);
                    Vec3 obTop=base.add(spoke(a0).scale(sigR*(1.14+.16*kick))).add(0,hover+1.45,0);
                    facet(s,obBase,obTop,.34,.025,0x1d0b30,.92*fade);
                    line(s,obBase,obTop,.075,.02,rgba(0xe8a4ff,.88*fade));
                    jewel(s,obTop.add(0,.22,0),.18,.42,0xffd682,.90*fade);
                }
            }
        }
    }

    /** R92 Outer 58-radius Arena Horizon Crown: 16 boundary obelisks + floating runic perimeter arcs. */
    static void horizonCrown(Sink s,Vec3 center,double radius,double clock,int family,double fade){
        if(radius<35||fade<.01)return;
        double r=Math.min(120,radius*.955);
        int hue=switch(family){
            case 1->0xffc06a;
            case 2->0x72e6ff;
            case 3->0xff5e9c;
            case 4->0xd480ff;
            case 5->0xa86bff;
            case 6->0xfff2c2;
            default->0xb68aff;
        };
        int n=16;
        for(int i=0;i<n;i++){
            double a0=TAU*i/n, a1=TAU*(i+1)/n;
            double wave=.5+.5*Math.sin(clock*.055+i*.78);
            double h=6.4+2.2*(i%2)+1.6*wave+(family>0?2.4:0);
            Vec3 p0=center.add(spoke(a0).scale(r));
            Vec3 p1=center.add(spoke(a1).scale(r));
            Vec3 top0=p0.add(0,h,0);
            // Outer boundary obsidian pylon + radiant crystal apex (strictly on the perimeter wall!)
            facet(s,p0.add(0,.8,0),top0,.62,.06,0x1e0d33,.88*fade);
            line(s,p0.add(0,1.2,0),top0,.12,.03,rgba(hue,(.48+.42*wave)*fade));
            jewel(s,top0.add(0,.55,0),.32,.78,hue,.90*fade);
            // Floating runic horizon rail linking perimeter pylons into one monumental 58-radius amphitheater
            Vec3 rail0=p0.add(0,3.2+.35*Math.sin(clock*.04+i),0);
            Vec3 rail1=p1.add(0,3.2+.35*Math.sin(clock*.04+i+1),0);
            line(s,rail0,rail1,.13,.13,rgba(hue,(.34+.32*wave)*fade));
        }
    }
}
