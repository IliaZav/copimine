package me.copimine.client;

import me.copimine.fabric.GuardianArc;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegeBallistics;
import static me.copimine.endevent.domain.RamMovingEarthquakePolicy.*;
import net.minecraft.world.phys.Vec3;

/** World-space spell meshes. The server already supplies the committed frame, geometry and lifetime. */
public final class RiftSpellGeometry {
    public enum Material { CURRENT, STONE, CRYSTAL, DUST }
    @FunctionalInterface public interface Sink {
        void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Material material,int color);
    }
    private static final double TAU=2*Math.PI;
    private static final int CREAM=0xFFF4DC;
    private static final Vec3 UP=new Vec3(0,1,0),LIGHT=new Vec3(.48,.81,.33).normalize();
    private RiftSpellGeometry(){}

    public static boolean effect(byte kind){
        return switch(kind){
            case Protocol.Fx.ARC,Protocol.Fx.FRONT,Protocol.Fx.RING,Protocol.Fx.GEYSER,Protocol.Fx.BEAM,
                 Protocol.Fx.SWEEP,Protocol.Fx.SLASH,Protocol.Fx.BATTERY,Protocol.Fx.SPAWN,Protocol.Fx.TENTACLE,
                 Protocol.Fx.PROJECTILE,Protocol.Fx.DEBRIS -> true;
            default -> false;
        };
    }
    public static void emit(Protocol.Fx f,double age,Vec3 camera,int detail,Sink vertices){
        if(!effect(f.kind()) || f.ticks()<=0 || !Double.isFinite(age) || age<0 || age>f.ticks()
                || !finite(f.x(),f.y(),f.z(),f.a(),f.b(),f.c(),camera.x,camera.y,camera.z))return;
        // Origins are camera relative before vertices are converted to floats.
        var p=new Vec3(f.x(),f.y(),f.z()).subtract(camera);
        var end=new Vec3(f.a(),f.b(),f.c()).subtract(camera);
        double t=Math.clamp(age/f.ticks(),0,1);
        double r=Math.clamp(f.a(),.02,120);
        double fade=Math.min(1,(1-t)*3.2);
        int n=Math.clamp(detail,0,2), pigment=f.color()&0xffffff;
        String label=f.label();
        switch(f.kind()){
            case Protocol.Fx.GEYSER -> geyser(vertices,p,r,Math.clamp(f.b(),2,32),t,n,pigment,
                    label.equals("guardian_eruption"),label.equals("guardian_fissure_live"));
            case Protocol.Fx.ARC -> arc(vertices,f,p,r,t,n,pigment);
            case Protocol.Fx.FRONT -> front(vertices,p,r,age,f.ticks(),f.b(),n,pigment);
            case Protocol.Fx.RING -> {
                if(SiegeFxIds.warning(label) && SiegeFxIds.identified(label) && f.b()!=1){
                    var face=switch((int)f.b()){
                        case 0->new Vec3(0,-1,0);case 2->new Vec3(0,0,-1);case 3->new Vec3(0,0,1);
                        case 4->new Vec3(-1,0,0);case 5->new Vec3(1,0,0);default->UP;
                    };
                    ring(surface(vertices,p.add(face.scale(.065)),face),Vec3.ZERO,r,t,n,pigment,label);
                }else ring(vertices,p,f.a()>0?r:12,t,n,pigment,label);
            }
            case Protocol.Fx.BEAM -> beam(vertices,p,end,t,n,pigment,label);
            case Protocol.Fx.BATTERY -> battery(vertices,p,end,age,n,pigment,label);
            case Protocol.Fx.SWEEP -> {
                double turn=GuardianArc.heading(f.b(),age);
                var q=angle(p,2.1,turn,0);var e=angle(p,r,turn,0);
                tube(vertices,q,e,.20,.10,6,Material.CURRENT,tint(pigment,210*fade),true);
                var after=angle(p,r,GuardianArc.heading(f.b(),Math.max(0,age-1.6)),0);
                tube(vertices,q.add(0,-.16,0),after,.14,.035,6,Material.CRYSTAL,tint(pigment,141*fade),true);
            }
            case Protocol.Fx.SLASH -> {
                ring(vertices,p,Math.min(r,2.4),t,n,pigment,label);
                shards(vertices,p,Math.min(3,r+.85),t,n,pigment,false);
            }
            case Protocol.Fx.SPAWN -> {
                double target=f.a()>=1?r:3;
                annulus(vertices,p,Math.max(.15,target*(1-.38*t)),.1,.16,0,TAU,24+8*n,
                        Material.CRYSTAL,tint(pigment,174*fade));
                shards(vertices,p,Math.min(4,target),t,n,pigment,false);
            }
            case Protocol.Fx.TENTACLE -> {
                var tip=angle(p,Math.clamp(f.b(),.2,15),Math.toRadians(f.a()),.2+Math.sin(Math.PI*t)*1.3);
                tube(vertices,p,tip,.30,.055,8,Material.CRYSTAL,tint(pigment,195*fade),true);
            }
            case Protocol.Fx.PROJECTILE -> {
                if(p.distanceToSqr(end)<1e-4)break;
                var front=p.lerp(end,t);
                crystal(vertices,front,end.subtract(p),.22,.55,6,Material.CRYSTAL,tint(pigment,233*fade));
            }
            case Protocol.Fx.DEBRIS -> shards(vertices,p,label.startsWith("destruction")?4.7:Math.max(1.0,Math.min(2.7,r)),
                    t,n,pigment,label.startsWith("destruction")||label.equals("rubble"));
            default -> { }
        }
    }

    private static void beam(Sink out,Vec3 p,Vec3 end,double t,int detail,int color,String label){
        double length=p.distanceTo(end);
        if(length<.015 || length>192)return;
        double fade=Math.min(1,3.8*(1-t));
        if(label.equals("guardian_beam_live")){
            // Radius 1.7 is the native contact column. Its translucent outer
            // wall, without decorative expansion, defines the safe limit.
            tube(out,p,end,1.70,1.70,12+detail*2,Material.CURRENT,tint(color,53),false);
            tube(out,p,end,.36,.33,8,Material.CRYSTAL,tint(mix(color,CREAM,.38),180),true);
            tube(out,p,end,.10,.10,6,Material.CURRENT,tint(CREAM,235),true);
            var axis=end.subtract(p).normalize();
            int pulses=detail==0?2:4;
            for(int i=0;i<pulses;i++){
                double progress=(t*2.7+i/(double)pulses)%1;
                var at=p.lerp(end,progress);
                tube(out,at,at.add(axis.scale(Math.min(.27,length*(1-progress)))),1.49,1.59,8,
                        Material.CRYSTAL,tint(color,132),false);
            }
        }else if(label.endsWith("warn") || label.endsWith("warning") || label.equals("guardian_fan_ray")){
            var step=label.equals("guardian_fan_ray")?1.82:1.55;
            var width=label.equals("guardian_fan_ray")?.047:.079;
            if(label.equals("guardian_seal_beam_warn") || label.equals("guardian_root_lash_warning")){
                double boundary=label.equals("guardian_seal_beam_warn")?1.70:1.50;
                tube(out,p,end,boundary,boundary,10,Material.CURRENT,tint(color,29+21*t),false);
            }
            int dashes=Math.clamp((int)Math.ceil(length/step),1,detail==0?15:31);
            for(int i=0;i<dashes;i++){
                var a=p.lerp(end,i/(double)dashes);var b=p.lerp(end,(i+.57+.19*t)/dashes);
                tube(out,a,b,width,width*.74,4,Material.CURRENT,tint(color,115+83*t),true);
            }
        }else if(label.equals("shelter")){
            tube(out,p,end,.24,.11,8,Material.CURRENT,tint(color,122*fade),false);
            tube(out,p,end,.08,.08,6,Material.CRYSTAL,tint(color,190*fade),true);
        }else{
            double width=label.equals("trial_contact_warden")?1.05:label.equals("trial_contact_mage")?.9:
                    label.equals("trial_contact")?.9:label.equals("impact_guardian_beam")?1.45:.37;
            tube(out,p,end,width,width,10,Material.CURRENT,tint(color,40*fade),false);
            tube(out,p,end,.13+.14*(1-t),.13,8,Material.CRYSTAL,tint(mix(color,CREAM,.32),205*fade),true);
        }
    }

    private static void battery(Sink out,Vec3 p,Vec3 target,double age,int detail,int color,String label){
        boolean cannon=SiegeFxIds.cannon(label);
        var flight=new SiegeBallistics(p,target,cannon);
        var at=flight.at(age);
        var past=flight.at(Math.max(0,age-.9));
        var next=flight.at(Math.min(flight.duration(),age+.44));
        var axis=next.subtract(past).normalize();
        if(axis.lengthSqr()<1e-6)axis=target.subtract(p).normalize();
        if(axis.lengthSqr()<1e-6)return;
        var shell=cannon?.39:.49;
        crystal(out,at,axis,shell,cannon?.64:.58,8,Material.STONE,tint(cannon?0xa78a73:0x9c8d82,253));
        tube(out,at.subtract(axis.scale(.13)),at.add(axis.scale(.12)),shell*.99,shell*1.03,8,
                Material.CRYSTAL,tint(color,192),false);
        for(int i=1;i<=2+detail;i++){
            var tail=flight.at(Math.max(0,age-i*.76));
            if(tail.equals(at))continue;
            tube(out,tail,at,.062+.024*(3-i),.06,5,Material.DUST,tint(color,125-22*i),false);
        }
        if(age<7){
            double heat=1-age/7;
            var mouth=flight.at(0);
            tube(out,mouth,mouth.add(axis.scale(.74*heat+.03)),.23+.17*heat,.05,8,
                    Material.CURRENT,tint(mix(color,CREAM,.45),197*heat),true);
        }
        // Old replays have no keyed floor warning. For the new packet the
        // warning coordinates are the visible collision, not this curve's end.
        if(!SiegeFxIds.identified(label))annulus(out,target.add(0,.045,0),3,.082,.065,0,TAU,22,Material.CURRENT,tint(color,154));
    }

    private static void geyser(Sink out,Vec3 base,double radius,double height,double t,int detail,int color,boolean square,boolean fissure){
        double fade=Math.min(1,(1-t)*3.5);
        int angular=square?4:10+detail*2;
        // A 4-sided support frame needs sqrt(2) for axis-aligned x/z extents.
        double support=radius*(square?Math.sqrt(2):1);
        double rotation=square?Math.PI/4:0;
        var floor=base.add(0,.052,0);
        double h=height*(1-.33*t);
        var colorTop=mix(color,CREAM,fissure?.34:.24);
        // The real hit footprint is already at full width on the first frame;
        // only the height, smoke and internal illumination develop after hit.
        vertical(out,floor,h,support,support*.54,support*.18,angular,rotation,
                Material.DUST,tint(color,88*fade));
        vertical(out,floor,h*.74,radius*.61,radius*.28,radius*.10,8,rotation,
                Material.CURRENT,tint(color,177*fade));
        vertical(out,floor,h*.92,radius*.23,radius*.14,radius*.037,6,rotation,
                Material.CRYSTAL,tint(colorTop,226*fade));
        if(square)boxBorder(out,floor,radius,.089,.092,Material.CRYSTAL,tint(colorTop,178*fade));
        else annulus(out,floor,radius,.11,.08,0,TAU,28,Material.CRYSTAL,tint(colorTop,190*fade));
        for(int i=0;i<3+detail;i++){
            double a=rotation+i*2.39996323+t*.45;
            var f=angle(floor,radius*(.42+.065*i),a,.23+height*.48*((t+i*.13)%1));
            crystal(out,f,new Vec3(Math.cos(a)*.42,1,Math.sin(a)*.42),.095+.022*(i%3),.20+.17*fade,
                    5,Material.CRYSTAL,tint(colorTop,(174-i*13)*fade));
        }
    }

    private static void arc(Sink out,Protocol.Fx f,Vec3 p,double r,double t,int quality,int color){
        double fade=Math.min(1,3.4*(1-t));
        String label=f.label();
        if(label.equals("guardian_eruption_box")){
            boxBorder(out,p,r,.095,.075,Material.CRYSTAL,tint(color,150+68*t));return;
        }
        if(label.equals("guardian_fissure_warn")){
            annulus(out,p,r,.073,.060,0,TAU,26,Material.CRYSTAL,tint(color,152+51*t));
            // Draw forked volumetric cracks from the real strike anchor.
            for(int i=0;i<3;i++){
                double a=f.b()+(i-1)*1.42;
                var k=angle(p,r*(.39+i*.06),a,.035);
                var y=angle(p,r*.86,a-.23,.035);
                var z=angle(p,r*.71,a+.48,.027);
                tube(out,p,k,.091,.064,4,Material.CRYSTAL,tint(color,148+68*t),true);
                tube(out,k,y,.064,.035,4,Material.CURRENT,tint(color,150+64*t),true);
                tube(out,k,z,.043,.021,4,Material.CURRENT,tint(color,105+59*t),true);
            }
            return;
        }
        if(label.equals("guardian_root_rise") || label.equals("guardian_root_opening")){
            boolean rising=label.equals("guardian_root_rise");
            annulus(out,p,r,.095,.077,0,TAU,28,Material.CRYSTAL,tint(color,rising?172:178*fade));
            for(int i=0;i<5;i++){
                double a=TAU*(i/5.0)+t*.57;
                var at=angle(p,r*(rising?.51:.65+.14*t),a,rising?.26+.52*t:.29+t*.46);
                crystal(out,at,new Vec3(-Math.cos(a)*.42,1,-Math.sin(a)*.42),.15,
                        rising?.36+.42*t:.46*fade,5,Material.CRYSTAL,tint(color,183*fade));
            }
            return;
        }
        boolean contact=label.equals("hit") || label.equals("guardian_hit");
        double half=Math.clamp(f.c(),.04,Math.PI);
        double from=f.b()-half,to=f.b()+half;
        annulus(out,p,r,contact?.44:.077,contact?.16+.13*(1-t):.079,from,to,22+8*quality,
                contact?Material.CURRENT:Material.CRYSTAL,tint(color,contact?164*fade:142+55*t));
        if(half<3.12 && !contact){
            for(double angle:new double[]{from,to})
                tube(out,p,angle(p,r,angle,0),.044,.051,5,Material.CURRENT,tint(color,140+58*t),true);
        }
    }

    private static void ring(Sink out,Vec3 p,double radius,double t,int detail,int color,String label){
        boolean siege=SiegeFxIds.warning(label);
        boolean fixed=siege || label.endsWith("warn") || label.endsWith("warning");
        boolean burst=label.equals("trial_burst_contact");
        double fade=Math.min(1,(1-t)*3.6);
        double r=fixed?radius:Math.max(.14,radius*t);
        double half=label.equals("slam")?.90:burst?.46:fixed?.083:.14;
        // Slam contact uses a -1.2/+0.6 leading band around the common radius.
        if(label.equals("slam"))r=Math.max(.16,r-.30);
        annulus(out,p,r,half,burst?.36*(1-t)+.03:.11,0,TAU,24+8*detail,
                fixed?Material.CRYSTAL:Material.CURRENT,tint(color,fixed?138+65*t:163*fade));
        if(siege || label.equals("trial_burst_warning")){
            int count=siege?4:6;
            for(int i=0;i<count;i++){
                var at=angle(p,r,TAU*i/count,.06+.33*t);
                crystal(out,at,UP,.065,.132+.19*t,4,Material.CRYSTAL,tint(color,152+42*t));
            }
        }else if(burst)shards(out,p,Math.min(4.5,radius*.72),t,detail,color,false);
    }

    private static void front(Sink out,Vec3 p,double radius,double age,int ticks,double axis,int detail,int color){
        double step=radius/ticks;
        double lead=Math.min(radius,(age+1)*step);
        double inner=Math.max(.024,lead-step-.45),outer=lead+.45;
        double progress=(inner+outer)*.5, half=(outer-inner)*.5;
        double alpha=172*Math.min(1,(1-age/ticks)*4);
        // Two real .38-radian exit gaps, not midpoint-based skipped faces.
        for(int side=0;side<2;side++){
            double a=axis+side*Math.PI+.38,b=axis+(side+1)*Math.PI-.38;
            annulus(out,p,progress,half,.39,a,b,16+6*detail,Material.CURRENT,tint(color,alpha));
            annulus(out,p.add(0,.29,0),progress,.22,.11,a,b,16+6*detail,
                    Material.CRYSTAL,tint(mix(color,CREAM,.34),alpha));
        }
    }

    private static void shards(Sink out,Vec3 base,double radius,double t,int detail,int color,boolean stone){
        double fade=Math.min(1,2.85*(1-t));
        for(int i=0;i<3+detail;i++){
            double a=i*2.39996323+radius*.17;
            double y=(.38+.10*i)*4*t*(1-t);
            var at=angle(base,radius*(.14+.59*t)*(.77+.06*i),a,y);
            var normal=new Vec3(Math.cos(a)*(t+.37),1.0+(.2+i*.18)*Math.cos(TAU*t),Math.sin(a)*(t+.37));
            crystal(out,at,normal,(stone?.14:.09)+i*.012,(stone?.55:.32)*(1-.28*t),
                    stone?6:5,stone?Material.STONE:Material.CRYSTAL,tint(color,(stone?193:170)*fade));
        }
    }

    private static Sink surface(Sink out,Vec3 base,Vec3 normal){
        var u=orthogonal(normal);var w=u.cross(normal).normalize();
        return (a,b,c,d,m,color)->out.face(world(base,u,normal,w,a),world(base,u,normal,w,b),
                world(base,u,normal,w,c),world(base,u,normal,w,d),m,color);
    }
    private static Vec3 world(Vec3 base,Vec3 x,Vec3 y,Vec3 z,Vec3 value){
        return base.add(x.scale(value.x)).add(y.scale(value.y)).add(z.scale(value.z));
    }

    public static void trample(Protocol.Shock f,double age,Vec3 camera,int lod,Sink out){
        if(age<0 || age>=BEAT_FRONT_TICKS || !finite(f.x(),f.y(),f.z(),age,camera.x,camera.y,camera.z))return;
        double step=FRONT_MAX_RADIUS/BEAT_FRONT_TICKS;
        double edge=Math.min(FRONT_MAX_RADIUS,(age+1)*step),behind=Math.max(0,edge-step);
        double fade=Math.min(1,(BEAT_FRONT_TICKS-age)/4);
        var p=new Vec3(f.x(),f.y()+.055,f.z()).subtract(camera);
        int color=f.finale()?0xE5A967:0xBE8FD9;
        int segments=36+8*Math.clamp(lod,0,2);
        annulus(out,p,(edge+behind)*.5,(edge-behind)*.5,f.finale()?.34:.21,0,TAU,segments,
                Material.CRYSTAL,tint(color,208*fade));
        // A shorter, non-damaging dust wake behind the shared leading edge.
        if(behind>.65)annulus(out,p,behind-.25,.25,.11,0,TAU,segments,
                Material.DUST,tint(color,87*fade));
    }

    private static void boxBorder(Sink out,Vec3 p,double radius,double width,double height,Material m,int color){
        Vec3[] corners={p.add(-radius,0,-radius),p.add(radius,0,-radius),p.add(radius,0,radius),p.add(-radius,0,radius)};
        for(int i=0;i<4;i++)tube(out,corners[i],corners[(i+1)%4],width,width,4,m,color,true);
        for(var corner:corners)tube(out,corner,corner.add(0,Math.max(.02,height*2),0),width,width*.55,4,m,color,true);
    }
    private static Vec3 angle(Vec3 p,double r,double a,double lift){return p.add(Math.cos(a)*r,lift,Math.sin(a)*r);}
    private static void annulus(Sink out,Vec3 p,double radius,double half,double h,double from,double to,
                                int n,Material m,int color){
        if(h<=.004 || (color>>>24)==0)return;
        double inside=Math.max(.024,radius-half),outside=Math.max(inside+.018,radius+half);
        for(int i=0;i<n;i++){
            double a=from+(to-from)*i/n,b=from+(to-from)*(i+1)/n;
            var i0=angle(p,inside,a,0);var i1=angle(p,inside,b,0);
            var o0=angle(p,outside,a,0);var o1=angle(p,outside,b,0);
            var it0=i0.add(0,h,0);var it1=i1.add(0,h,0);var ot0=o0.add(0,h,0);var ot1=o1.add(0,h,0);
            out.face(o0,ot0,ot1,o1,m,darken(color,.82));
            out.face(it0,it1,ot1,ot0,m,color);
            out.face(i1,it1,it0,i0,m,darken(color,.89));
            if(i==0 && to-from<TAU-.001)out.face(i0,o0,ot0,it0,m,color);
            if(i==n-1 && to-from<TAU-.001)out.face(o1,i1,it1,ot1,m,color);
        }
    }

    public static void tube(Sink out,Vec3 from,Vec3 to,double r0,double r1,int sides,Material m,int color,boolean caps){
        var axis=to.subtract(from);
        if(axis.lengthSqr()<.00001 || (color>>>24)==0 || sides<4)return;
        var z=axis.normalize();var x=orthogonal(z);var y=z.cross(x);
        var base=radial(from,x,y,Math.max(.006,r0),sides,0);
        var end=radial(to,x,y,Math.max(.006,r1),sides,0);
        join(out,base,end,m,color);
        if(caps && sides%2==0){cap(out,base,m,darken(color,.90),true);cap(out,end,m,color,false);}
    }
    public static void crystal(Sink out,Vec3 p,Vec3 direction,double radius,double length,int sides,Material m,int color){
        if(length<=.016 || radius<=.006 || direction.lengthSqr()<1e-8 || (color>>>24)==0)return;
        var axis=direction.normalize();var u=orthogonal(axis);var v=axis.cross(u);
        var a=radial(p.subtract(axis.scale(length*.68)),u,v,radius*.19,sides,.27);
        var b=radial(p.subtract(axis.scale(length*.29)),u,v,radius,sides,.27);
        var c=radial(p.add(axis.scale(length*.27)),u,v,radius*.79,sides,.27);
        var d=radial(p.add(axis.scale(length*.58)),u,v,radius*.08,sides,.27);
        join(out,a,b,m,darken(color,.78));join(out,b,c,m,color);join(out,c,d,m,darken(color,.94));
        if(sides%2==0){cap(out,a,m,color,true);cap(out,d,m,color,false);}
    }
    private static void vertical(Sink out,Vec3 p,double height,double r0,double r1,double r2,int n,double angle,Material m,int color){
        var x=new Vec3(1,0,0);var z=new Vec3(0,0,-1);
        var floor=radial(p,x,z,r0,n,angle);
        var waist=radial(p.add(0,height*.44,0),x,z,r1,n,angle);
        var tip=radial(p.add(0,height,0),x,z,r2,n,angle);
        join(out,floor,waist,m,color);join(out,waist,tip,m,darken(color,.89));
        if(n%2==0)cap(out,tip,m,darken(color,.92),false);
    }
    static Vec3 orthogonal(Vec3 normal){
        return normal.cross(Math.abs(normal.y)>.86?new Vec3(1,0,0):UP).normalize();
    }
    private static Vec3[] radial(Vec3 p,Vec3 u,Vec3 v,double r,int n,double start){
        Vec3[] ring=new Vec3[n];
        for(int i=0;i<n;i++){
            double a=start+TAU*i/n;
            ring[i]=p.add(u.scale(r*Math.cos(a))).add(v.scale(r*Math.sin(a)));
        }
        return ring;
    }
    private static void join(Sink out,Vec3[] a,Vec3[] b,Material m,int color){
        if((color>>>24)==0)return;
        int n=a.length;
        for(int i=0;i<n;i++){
            int next=(i+1)%n;
            var normal=a[next].subtract(a[i]).cross(b[i].subtract(a[i])).normalize();
            double facet=.74+.25*Math.max(0,normal.dot(LIGHT));
            out.face(a[i],a[next],b[next],b[i],m,darken(color,facet));
        }
    }
    private static void cap(Sink out,Vec3[] points,Material material,int color,boolean reverse){
        for(int i=1;i+2<points.length;i+=2){
            if(reverse)out.face(points[0],points[i+2],points[i+1],points[i],material,color);
            else out.face(points[0],points[i],points[i+1],points[i+2],material,color);
        }
    }
    public static int tint(int rgb,double alpha){return ((int)Math.clamp(alpha,0,255)<<24)|(rgb&0xffffff);}
    private static int mix(int a,int b,double t){
        int r=(int)(((a>>16)&255)*(1-t)+((b>>16)&255)*t);
        int g=(int)(((a>>8)&255)*(1-t)+((b>>8)&255)*t);
        int blue=(int)((a&255)*(1-t)+(b&255)*t);
        return (r<<16)|(g<<8)|blue;
    }
    private static int darken(int argb,double dim){return (argb&0xff000000)|mix(0,argb,dim);}
    private static boolean finite(double... values){for(double v:values)if(!Double.isFinite(v))return false;return true;}
}
