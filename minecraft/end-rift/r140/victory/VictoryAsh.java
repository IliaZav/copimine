package me.copimine.client;

import java.util.*;
import net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.*;
import static me.copimine.client.ChameleonGuardianGeometry.*;

/**
 * An authored, completely client-side 400-tick finale. No reward, actor-health or scene authority.
 * The native model stays in place. Four authored rails erode from the tip toward the socket,
 * then the Guardian's textured cubes crumble. Dust seeds arise from those same posed meshes
 * and converge on the signed rift point before the pre-existing victory shockwave.
 */
final class VictoryAsh {
    static final double LIMB_END=100, BODY_BEGIN=106, BODY_END=176, ASH_END=277, BURST_BEGIN=284;
    static final Vec3 UP=new Vec3(0,1,0), EAST=new Vec3(1,0,0), NORTH=new Vec3(0,0,1);
    private VictoryAsh(){}

    static double e(double a,double b,double t){return SealSceneTimeline.ease((t-a)/(b-a));}
    static long h(long x,int salt){return x+0x9E3779B97F4A7C15L*(salt+1L);}
    static double rnd(long x){return VictoryConsume.rnd(x);}
    static int c(int rgb,double alpha){return VictoryConsume.color(rgb,alpha);}
    static double age(SealVictoryRenderer.Body b){return Devour.age(b);}
    static boolean hidden(SealVictoryRenderer.Body b){return b!=null&&age(b)>=BODY_END;}

    static SealVictoryRenderer.Body body(SealVictoryFrame f,double t,double floor){
        double calm=e(0,14,t),sample=Math.min(14,Math.max(0,t));
        var pose=GuardianMotion.sealLayer((float)(sample*.42),1,0,.20f);
        var map=new HashMap<>(pose.deltas());
        Devour.add(map,"body",9*calm,0,-2*calm);
        Devour.add(map,"head",18*calm,0,-2*calm);
        Devour.add(map,"right_hand",-6*calm,0,8*calm);
        Devour.add(map,"left_hand",-6*calm,0,-8*calm);
        return new SealVictoryRenderer.Body(SealVictoryTimeline.feet(f),(float)f.yaw(),2.5f*(float)calm,
            GuardianPose.of(map),-1-Math.max(0,t));
    }

    static long key(Face f){
        return ((long)f.boneName().hashCode()<<32)^(f.cubeIndex()*0x9E3779B9L);
    }
    static double bodyRelease(Face f){
        String n=f.boneName();
        int zone=n.contains("hand")?0:n.contains("leg")||n.startsWith("group")?1:n.equals("head")?3:2;
        return BODY_BEGIN+zone*15+11*rnd(key(f));
    }
    static boolean bodyVisible(Face f,double t){return t<bodyRelease(f);}
    static Vec3 bodyPoint(Face f){
        Vec3 sum=Vec3.ZERO;for(var v:f.vertices())sum=sum.add(v.x(),v.y(),v.z());return sum.scale(1.0/f.vertices().size());
    }

    static CustomGeometryRenderer select(CustomGeometryRenderer original,GuardianPose p,int tier,int overlay,int light,SealVictoryRenderer.Body b){
        if(b==null)return original;
        double t=age(b);
        if(t<BODY_BEGIN-13)return original;
        var faces=ChameleonGuardianGeometry.load().faces(p,tier);
        return (matrix,vc)->{
            for(var f:faces){
                double end=bodyRelease(f);if(t>=end)continue;
                double charred=e(end-12,end,t);
                int r=(int)Math.round(255-149*charred),g=(int)Math.round(255-164*charred),bl=(int)Math.round(255-137*charred);
                int tint=0xff000000|(r<<16)|(g<<8)|bl;
                var n=f.normal();
                for(var v:f.vertices()){
                    vc.addVertex(matrix,v.x()/16,v.y()/16+EndRiftBossWorldScalePolicy.modelOriginCorrectionY(),v.z()/16)
                        .setColor(tint).setUv(v.u()/128,v.v()/128).setOverlay(overlay).setLight(light)
                        .setNormal(matrix,n.x(),n.y(),n.z());
                }
            }
        };
    }

    static Vec3 limbPoint(SealSceneKaguneMesh.Face f){
        Vec3 sum=Vec3.ZERO;for(var v:f.vertices())sum=sum.add(v.source());return sum.scale(1.0/f.vertices().size());
    }
    static double u(SealSceneKaguneMesh.Face f){
        var a=SealSceneKaguneMesh.base();var b=SealSceneKaguneMesh.tip();
        return Math.clamp((limbPoint(f).y-a.y)/(b.y-a.y),0.,1.);
    }
    static long limbKey(SealSceneKaguneMesh.Face f,int slot){
        var p=limbPoint(f);
        return h(Double.doubleToLongBits(p.x)^Long.rotateLeft(Double.doubleToLongBits(p.y),23)^Long.rotateLeft(Double.doubleToLongBits(p.z),41),slot);
    }
    static double limbRelease(SealSceneKaguneMesh.Face f,int slot){
        // Stagger the four rails; distal ends always disappear first.
        return 16+slot*6+(1-u(f))*56+3*rnd(limbKey(f,slot));
    }
    static final List<SealSceneKaguneMesh.Face> LIMBS=SealSceneKaguneMesh.faces().stream().filter(f->f.vertices().size()==4)
        .sorted(Comparator.comparingDouble(VictoryAsh::u)).toList();
    static final int FRACTURED=SealSceneGripRenderer.fractureTier(5);
    static final record Dust(Vec3 source,Vec3 gather,double release,double launch,double arrival,long key,boolean limb){}
    static final record Geometry(SealVictoryRenderer.Body body,Devour.Sample sample,VictoryConsume.Motion[] motions){}

    static Geometry geometry(SealVictoryFrame f,double t){
        var b=body(f,t,f.bodyY());
        var geo=new Devour.Sample(b.pose(),FRACTURED,t);
        var motions=new VictoryConsume.Motion[4];
        if(t<LIMB_END)for(int i=0;i<4;i++)motions[i]=VictoryConsume.motion(f,0,i,b,geo);
        return new Geometry(b,geo,motions);
    }
    static double width(int slot){return slot<2?.49:.43;}

    static void limbs(SealSceneMesh.Sink s,Geometry g,double t){
        if(t>=LIMB_END)return;
        for(int slot=0;slot<4;slot++){
            var m=g.motions()[slot];var cached=new HashMap<Vec3,Vec3>();
            for(var f:LIMBS){
                double gone=limbRelease(f,slot);
                if(t>=gone)continue;
                Vec3[] pts=new Vec3[4];int i=0;
                for(var v:f.vertices()){
                    var src=v.source();
                    var p=cached.get(src);if(p==null){p=VictoryConsume.warp(m,src,width(slot));cached.put(src,p);}
                    pts[i++]=p;
                }
                Vec3 norm=pts[1].subtract(pts[0]).cross(pts[2].subtract(pts[0])).normalize();
                double shine=Math.max(0,norm.dot(new Vec3(.48,.827,.29))),rim=Math.pow(Math.abs(norm.z*.52+norm.y*.21),2.6),ridge=.35+.65*shine;
                double crust=e(gone-10,gone,t);
                int r=(int)((87+111*ridge+21*rim)*(1-.48*crust)),
                    gr=(int)((43+43*ridge+41*rim)*(1-.29*crust)),
                    b=(int)((128+85*ridge+28*rim)*(1-.52*crust));
                s.face(pts[0],pts[1],pts[2],pts[3],SealSceneMesh.ARMOR,c(r<<16|gr<<8|b,1),true);
            }
        }
    }

    static Vec3 hole(SealVictoryFrame f){
        return SealVictoryTimeline.overhead(f)?VictorySkyVortex.hole(f):SealVictoryTimeline.feet(f).add(0,8.0,0);
    }
    static Dust seed(SealVictoryFrame f,Vec3 src,double release,long key,boolean limb){
        // Keep the ashes near the actor until the final body crumbles. Then one coherent cloud
        // is drawn into the fracture with a narrow, steadily tightening upward stream.
        double angle=rnd(h(key,21))*Math.TAU,rad=.58+1.82*rnd(h(key,22));
        Vec3 gather=SealVictoryTimeline.feet(f).add(Math.cos(angle)*rad,
            5.7+2.25*rnd(h(key,24)),Math.sin(angle)*rad);
        double launch=176+8*rnd(h(key,25)),arrival=254+18*rnd(h(key,26));
        return new Dust(src,gather,release,launch,arrival,key,limb);
    }
    static Vec3 dustPosition(Dust d,Vec3 dst,double t){
        if(t<=d.launch()){
            double p=Math.clamp((t-d.release())/(d.launch()-d.release()),0,1);
            double swell=e(0,1,p);
            double a=6.283185307*rnd(h(d.key(),7))+p*5.2;
            double drift=Math.sin(Math.PI*p)*.72;
            return d.source().lerp(d.gather(),swell)
                .add(Math.cos(a)*drift,Math.sin(Math.PI*p)*1.15,Math.sin(a)*drift);
        }
        double p=Math.clamp((t-d.launch())/(d.arrival()-d.launch()),0,1);
        double inward=e(0,1,p);
        Vec3 delta=dst.subtract(d.gather()),dir=delta.normalize();
        Vec3 sideways=dir.cross(UP).normalize();if(sideways.lengthSqr()<.1)sideways=EAST;
        Vec3 vert=sideways.cross(dir).normalize();
        double a=6.283185307*rnd(h(d.key(),7))+p*(4.4+3.1*rnd(h(d.key(),8)));
        // Zero at endpoints. The dust never remains as a proxy sphere.
        double drift=2.2*Math.sin(Math.PI*p)*(1-.55*p);
        return d.gather().lerp(dst,inward)
            .add(sideways.scale(Math.cos(a)*drift))
            .add(vert.scale(Math.sin(a)*drift*.45))
            .add(0,1.05*Math.sin(Math.PI*p),0);
    }
    static double dustAlpha(Dust d,double t){
        if(t<d.release()||t>=d.arrival())return 0;
        double p=(t-d.launch())/(d.arrival()-d.launch());
        return (.36+.45*e(d.release(),d.release()+10,t))*(1-e(.84,1,p));
    }

    // Fixed, deterministic per-scene source sampling. Every seed comes from real geometry.
    static List<Dust> particles(SealVictoryFrame f,int detail){
        var g=geometry(f,14);var out=new ArrayList<Dust>();
        int per=detail>=2?32:detail==1?23:16;
        int layer=detail>=2?2:1;
        for(int slot=0;slot<4;slot++)for(int k=0;k<per;k++){
            var face=LIMBS.get(Math.min(LIMBS.size()-1,(int)((k+.5)*LIMBS.size()/per)));
            double release=limbRelease(face,slot);
            var src=VictoryConsume.warp(g.motions()[slot],limbPoint(face),width(slot));
            for(int j=0;j<layer;j++){
                long id=h(limbKey(face,slot)^f.seed(),j+11);
                out.add(seed(f,src,release,id,true));
            }
        }
        // One surface seed per cube, then secondary face seeds only within a bounded detail budget.
        var bodyFaces=new TreeMap<Long,List<Face>>();
        for(var face:g.sample().faces)bodyFaces.computeIfAbsent(key(face),k->new ArrayList<>()).add(face);
        int limit=detail>=2?170:detail==1?112:70;
        int cube=0,total=bodyFaces.size();
        for(var fs:bodyFaces.values()){
            int before=(int)((long)cube*limit/Math.max(1,total));
            int next=(int)((long)++cube*limit/Math.max(1,total));
            int emit=Math.min(8,Math.max(0,next-before));
            for(int j=0;j<emit;j++){
                var face=fs.get(Math.min(fs.size()-1,j*fs.size()/Math.max(1,emit)));
                double gone=bodyRelease(face);
                Vec3 src=Devour.world(g.body(),bodyPoint(face));
                long id=h(key(face)^f.seed(),j+93);
                out.add(seed(f,src,gone,id,false));
            }
        }
        return out;
    }
    static record Memo(long seed,long generation,long sceneId,Vec3 body,Vec3 hole,double yaw,int detail,List<Dust> dust){}
    static final Memo[] memo=new Memo[3];
    static List<Dust> seeds(SealVictoryFrame f,int detail){
        Vec3 a=SealVictoryTimeline.feet(f),b=hole(f);detail=Math.clamp(detail,0,2);var m=memo[detail];
        if(m==null||m.seed()!=f.seed()||m.generation()!=f.generation()||m.sceneId()!=f.sceneId()||
            !m.body().equals(a)||!m.hole().equals(b)||m.yaw()!=f.yaw()||m.detail()!=detail){
            m=new Memo(f.seed(),f.generation(),f.sceneId(),a,b,f.yaw(),detail,List.copyOf(particles(f,detail)));memo[detail]=m;
        }
        return m.dust();
    }
    static void mote(SealSceneMesh.Sink s,Dust dust,Vec3 dst,double t){
        double a=dustAlpha(dust,t);if(a<.015)return;
        Vec3 p=dustPosition(dust,dst,t);
        double phase=Math.clamp((t-dust.launch())/(dust.arrival()-dust.launch()),0,1);
        double z=(.078+.092*rnd(h(dust.key(),2)))*(1-.55*e(.7,1,phase));
        Vec3 d=dst.subtract(p).normalize();if(d.lengthSqr()<.5)d=UP;
        Vec3 across=d.cross(UP).normalize();if(across.lengthSqr()<.5)across=EAST;
        Vec3 tangent=d.cross(across).normalize();
        double spin=(t-dust.release())*.13+rnd(h(dust.key(),1))*6.28;
        var side=across.scale(Math.cos(spin)).add(tangent.scale(Math.sin(spin))).scale(z);
        var second=d.cross(side).normalize().scale(z*.72);
        double elong=z*(1.1+2.65*e(.05,.70,phase));
        Vec3 top=p.add(d.scale(elong)),base=p.subtract(d.scale(z*.65));
        int ash=c(dust.limb()?0x947b9f:0x77747f,a),edge=c(0xc0aacd,a*.46);
        s.face(base.subtract(side),base.add(side),top.add(side.scale(.22)),top.subtract(side.scale(.22)),SealSceneMesh.CUT,ash,true);
        s.face(base.subtract(second),base.add(second),top.add(second.scale(.18)),top.subtract(second.scale(.18)),SealSceneMesh.VEIN,edge,true);
    }

    static void localBurst(SealSceneMesh.Sink s,Vec3 hub,double t){
        // Compact/malformed historical frame may have no valid roof aperture; never invent a faraway destination.
        if(t<BURST_BEGIN||t>360)return;
        double q=e(BURST_BEGIN,350,t),alpha=(1-e(325,360,t))*e(BURST_BEGIN,290,t)*.62;
        double radius=1+15*q;
        var floor=hub.add(0,-5,0);
        for(int i=0;i<48;i++){
            double a=2*Math.PI*i/48,b=2*Math.PI*(i+1)/48;
            var d=new Vec3(Math.cos(a),0,Math.sin(a));var v=new Vec3(Math.cos(b),0,Math.sin(b));
            s.face(floor.add(d.scale(radius-.16)),floor.add(d.scale(radius+.16)),floor.add(v.scale(radius+.16)),floor.add(v.scale(radius-.16)),SealSceneMesh.EDGE,c(0xc898f0,alpha),true);
        }
    }

    static void render(SealSceneMesh.Sink s,SealVictoryFrame f,double t,int detail){
        if(s==null||f==null||!Double.isFinite(t)||t<0||t>=394)return;
        boolean roof=SealVictoryTimeline.overhead(f);
        if(roof)VictorySkyVortex.seam(s,f,t);
        if(t<LIMB_END)limbs(s,geometry(f,t),t);
        if(t<ASH_END)for(var d:seeds(f,detail))mote(s,d,hole(f),t);
        if(t>=BURST_BEGIN){
            if(roof)VictorySkyVortex.ejecta(s,f,t,detail);
            else localBurst(s,hole(f),t);
        }
    }

    static VictoryCinemaPath.Shot shot(SealVictoryFrame f,double t,Vec3 direction){
        Vec3 center=SealVictoryTimeline.feet(f).add(0,3.8,0),rift=hole(f);
        Vec3 fore=SealVictoryTimeline.forward(f),side=new Vec3(fore.z,0,-fore.x);
        Vec3 desired=direction==null?fore:direction.multiply(1,0,1).normalize();
        if(desired.lengthSqr()<.5)desired=fore;
        double orbit=.22*e(12,82,t)-.16*e(110,170,t);
        Vec3 axis=desired.yRot((float)orbit);
        double wide=e(0,35,t),follow=e(171,201,t),blast=e(264,304,t),end=e(350,392,t);
        double dist=Math.max(4,Math.min(f.radius()*.69,15+2*wide+5*follow+5*blast));
        Vec3 low=center.add(axis.scale(dist)).add(0,.15+1.0*wide,0);
        // Follow the signed ash population, not an imaginary glowing orb. A stable fallback
        // keeps the approach continuous when the last particles are absorbed.
        Vec3 weighted=Vec3.ZERO;double sum=0;
        if(t>=171&&t<ASH_END)for(var d:seeds(f,1)){
            double alpha=dustAlpha(d,t);if(alpha<=.001)continue;
            weighted=weighted.add(dustPosition(d,rift,t).scale(alpha));sum+=alpha;
        }
        Vec3 focus=sum>0?weighted.scale(1/sum):rift;
        focus=focus.lerp(rift,e(250,273,t));
        Vec3 high=focus.add(axis.scale(dist)).add(0,-5-8*blast,0);
        high=new Vec3(high.x,Math.clamp(high.y,f.bodyY()+1.6,Math.max(f.bodyY()+1.6,f.ceilingY()-3)),high.z);
        Vec3 eye=low.lerp(high,follow),aim=center.lerp(focus,follow);
        eye=eye.lerp(center.add(axis.scale(Math.min(f.radius()*.65,12))).add(0,1.3,0),end);
        aim=aim.lerp(center,end);
        return new VictoryCinemaPath.Shot(eye,aim);
    }
}
