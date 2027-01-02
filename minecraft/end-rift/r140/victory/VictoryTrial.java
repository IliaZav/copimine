package me.copimine.client;

import java.awt.*;
import java.awt.image.*;
import java.io.*;
import java.util.*;
import java.util.List;
import java.lang.reflect.*;
import javax.imageio.ImageIO;
import me.copimine.fabric.*;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer;

/** Native mesh/skin callback fixture; no Minecraft, display, graphics driver or sound device. */
public final class VictoryTrial {
    static int checks=0;static void ok(boolean v,String m){checks++;if(!v)throw new AssertionError(m);}
    static SealVictoryFrame frame(boolean compact,boolean overhead,double yaw){
        return new SealVictoryFrame(12,2,1000,0,SealVictoryFrame.ACTIVE,9345,4,0,70,0,yaw,5,4,overhead?110:170,58,compact);
    }
    static int sampleVertices(SealVictoryRenderer.Body b,double t,int tier){
        var pose=b.pose();var faces=ChameleonGuardianGeometry.load().faces(pose,tier);
        int[] count={0};
        CustomGeometryRenderer orig=(a,v)->count[0]=faces.stream().mapToInt(f->f.vertices().size()).sum();
        VertexConsumer consumer=(VertexConsumer)Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),new Class<?>[]{VertexConsumer.class},
            (obj,m,args)->{if(m.getName().equals("addVertex"))count[0]++;if(m.getReturnType()==VertexConsumer.class)return obj;if(m.getReturnType()==void.class)return null;throw new IllegalStateException(m.toString());});
        Devour.select(orig,pose,tier,0,15728880,b).render(new PoseStack().last(),consumer);
        return count[0];
    }
    static final class Capture implements SealSceneMesh.Sink{
        int faces,tentacle,dust,blastlike;int maxFlash;double flashArea;
        final List<Quad> quads=new ArrayList<>();
        Vec3 pivot;
        final record Quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int mat,int color,boolean lit){}
        Capture(Vec3 p){pivot=p;}
        public void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int mat,int color,boolean lit){
            faces++;
            int rgb=color&0xffffff, alpha=color>>>24;
            for(var p:List.of(a,b,c,d))if(!Double.isFinite(p.lengthSqr())||p.distanceTo(pivot)>160)throw new AssertionError("invalid point "+p);
            if(mat==SealSceneMesh.ARMOR)tentacle++;
            if(rgb==0x947b9f||rgb==0x77747f||rgb==0xc0aacd)dust++;
            if(rgb==0xffffff||rgb==0xfff0ff){
                maxFlash=Math.max(maxFlash,alpha);flashArea=Math.max(flashArea,b.subtract(a).cross(c.subtract(a)).length()*.5+c.subtract(a).cross(d.subtract(a)).length()*.5);
            }
            quads.add(new Quad(a,b,c,d,mat,color,lit));
        }
    }
    static Capture render(SealVictoryFrame f,double t,int detail){
        var c=new Capture(SealVictoryTimeline.feet(f));
        SealVictoryMesh.render(c,f,t,(x,z)->(double)f.bodyY(),detail);
        return c;
    }
    static Capture seam(SealVictoryFrame f,double t){
        var c=new Capture(SealVictoryTimeline.feet(f));
        if(SealVictoryTimeline.overhead(f))VictorySkyVortex.seam(c,f,t);return c;
    }
    static Vec3 avg(Vec3 a,Vec3 b,Vec3 c,Vec3 d){return a.add(b).add(c).add(d).scale(.25);}
    static void raster(BufferedImage image,SealVictoryFrame f,int t,int px,int py,int wide,int high)throws Exception{
        var c=render(f,t,2);
        // Composite native body faces for diagnostic rendering before the haze.
        var body=SealVictoryRenderer.body(f,t,f.bodyY());
        if(!VictoryConsume.hidden(body))for(var face:ChameleonGuardianGeometry.load().faces(body.pose(),VictoryAsh.FRACTURED)){
            if(!VictoryAsh.bodyVisible(face,t)||face.vertices().size()!=4)continue;
            var pts=face.vertices().stream().map(v->Devour.world(body,new Vec3(v.x(),v.y(),v.z()))).toArray(Vec3[]::new);
            var col=0xff4b4352;
            c.face(pts[0],pts[1],pts[2],pts[3],99,col,false);
        }
        var shot=VictoryCinemaPath.sample(f,t,new Vec3(0,0,1));
        Vec3 eye=shot.eye(),dir=shot.target().subtract(eye).normalize(),right=dir.cross(new Vec3(0,1,0)).normalize(),up=right.cross(dir).normalize();
        c.quads.sort(Comparator.comparingDouble((Capture.Quad q)->avg(q.a(),q.b(),q.c(),q.d()).subtract(eye).dot(dir)).reversed());
        var g=image.createGraphics();g.setClip(px,py,wide,high);g.setColor(new Color(29,25,34));g.fillRect(px,py,wide,high);
        for(var q:c.quads){
            var points=List.of(q.a(),q.b(),q.c(),q.d());int[] xs=new int[4],ys=new int[4];boolean valid=true;int k=0;
            for(var v:points){
                var delta=v.subtract(eye);double depth=delta.dot(dir);if(depth<.1){valid=false;break;}
                xs[k]=px+wide/2+(int)(wide*.83*delta.dot(right)/depth);
                ys[k]=py+high/2-(int)(wide*.83*delta.dot(up)/depth);k++;
            }
            if(!valid)continue;
            int color=q.color();g.setColor(new Color((color>>16)&255,(color>>8)&255,color&255,color>>>24));g.fillPolygon(xs,ys,4);
        }
        g.setColor(Color.WHITE);g.drawString(String.format(Locale.ROOT,"%.1fs  dust=%d limb faces=%d",t/20.,c.dust,c.tentacle),px+10,py+20);g.dispose();
    }
    public static void main(String[] args)throws Exception{
        var f=frame(false,true,25);int tier=VictoryAsh.FRACTURED;
        var full=SealVictoryRenderer.body(f,0,f.bodyY());int n=sampleVertices(full,0,tier);
        ok(n>0,"baseline body missing");
        int prev=n,firstBody=-1,allBody=-1;var times=new ArrayList<String>();
        for(int t=0;t<400;t++){
            var b=SealVictoryRenderer.body(f,t,f.bodyY());int count=VictoryConsume.hidden(b)?0:sampleVertices(b,t,tier);
            ok(count<=prev,"body reassembled unexpectedly tick "+t);
            if(t<=VictoryAsh.LIMB_END)ok(count==n,"body erased before tentacles "+t);
            if(count<n&&firstBody<0)firstBody=t;
            if(count==0&&allBody<0)allBody=t;
            ok(count==0||(count%4)==0,"partial face");
            prev=count;
        }
        ok(firstBody>=VictoryAsh.BODY_BEGIN&&allBody<=VictoryAsh.BODY_END,"body order");
        ok(!VictoryConsume.hidden(SealVictoryRenderer.body(f,175,f.bodyY()))&&VictoryConsume.hidden(SealVictoryRenderer.body(f,176,f.bodyY())),"hide marker");
        int startLimb=-1,doneLimb=-1,allDust=-1,blast=-1,maxQuads=0,maxDust=0;
        int previousLimb=Integer.MAX_VALUE;
        for(int t=0;t<400;t++){
            Capture c=render(f,t,2);maxQuads=Math.max(maxQuads,c.faces);maxDust=Math.max(maxDust,c.dust);
            if(t==0){startLimb=c.tentacle;ok(startLimb>64,"artist geometry absent");}
            if(t>=14){ok(c.tentacle<=previousLimb,"limbs reassembled tick "+t);previousLimb=c.tentacle;}
            if(doneLimb<0&&c.tentacle==0)doneLimb=t;
            if(t>176&&allDust<0&&c.dust==0)allDust=t;
            if(t>=VictoryAsh.ASH_END){ok(c.dust==0,"missed ash arrival");var q=seam(f,t);if(c.faces>q.faces&&blast<0)blast=t;}
            if(t>=VictoryAsh.LIMB_END)ok(c.tentacle==0,"reappeared limb");
            if(t>=394)ok(c.faces==0,"ghost geometry after completion");
            ok(c.maxFlash<=82,"excessive flash");
            if(t%20==0)times.add(t+":"+c.tentacle+"/"+c.dust+"/"+c.faces);
        }
        ok(doneLimb>40&&doneLimb<firstBody,"limbs not first");
        ok(allDust>allBody&&allDust<VictoryAsh.BURST_BEGIN&&blast>=VictoryAsh.BURST_BEGIN,"dust-blast order "+allDust+" "+blast);
        ok(maxQuads<11000&&maxDust>100,"unbounded/weak render budget "+maxQuads+" "+maxDust);
        int seeds=0,steps=0;
        for(boolean compact:new boolean[]{false,true})for(boolean overhead:new boolean[]{true,false})for(int detail=0;detail<=2;detail++){
            var fr=frame(compact,overhead,165);
            Vec3 hole=VictoryAsh.hole(fr);
            for(var d:VictoryAsh.particles(fr,detail)){
                seeds++;
                ok(d.release()<(d.limb()?VictoryAsh.LIMB_END:VictoryAsh.BODY_END),"ash birth");
                ok(d.launch()>=VictoryAsh.BODY_END&&d.arrival()<VictoryAsh.ASH_END&&d.arrival()-d.launch()>40,"ash arrival after body");
                ok(VictoryAsh.dustPosition(d,hole,d.release()).distanceTo(d.source())<1e-8,"detached wrong origin");
                ok(VictoryAsh.dustPosition(d,hole,d.arrival()).distanceTo(hole)<1e-8,"missed rift");
                ok(VictoryAsh.dustAlpha(d,d.arrival())==0,"stale dust");
                for(int k=0;k<=20;k++){
                    double t=d.release()+(d.arrival()-d.release())*k/20.;
                    var p=VictoryAsh.dustPosition(d,hole,t);steps++;ok(Double.isFinite(p.lengthSqr()),"nonfinite ash");
                    var a=t<=d.launch()?d.source():d.gather();var b=t<=d.launch()?d.gather():hole; var u=t<=d.launch()?(t-d.release())/(d.launch()-d.release()):(t-d.launch())/(d.arrival()-d.launch());ok(p.distanceTo(a.lerp(b,VictoryAsh.e(0,1,u)))<4.2,"scattered off funnel");
                }
            }
            ok(render(fr,288,detail).faces>0,"lost blast compact/roof fallback");
            ok(render(fr,399,detail).faces==0,"stale compact");
            for(int t=0;t<400;t++){
                var shot=VictoryCinemaPath.sample(fr,t,new Vec3(-.6,0,.8));
                ok(Double.isFinite(shot.eye().lengthSqr())&&Double.isFinite(shot.target().lengthSqr()),"bad camera");
                ok(shot.eye().distanceTo(SealVictoryTimeline.feet(fr))<130,"camera out-of-bound");
            }
        }
        for(int t=0;t<=400;t++)ok(VictorySpace.strength(t)<=.181f,"unbounded victory post");
        ok(SealVictoryTimeline.Cue.CLOSE.start==284&&SealVictoryTimeline.Cue.RELEASE.end==284&&SealVictoryTimeline.TICKS==400&&SealVictoryTimeline.cue(399)==SealVictoryTimeline.Cue.QUIET&&SealVictoryTimeline.cue(400)==SealVictoryTimeline.Cue.COMPLETE,"server duration changed");
        var im=new BufferedImage(1120,900,BufferedImage.TYPE_INT_RGB);
        int[] sample={0,42,82,103,127,162,200,246,294};
        for(int k=0;k<sample.length;k++)raster(im,f,sample[k],k%3*373,k/3*300,373,300);
        ImageIO.write(im,"jpg",new File(args[0]));
        System.out.printf(Locale.ROOT,"VICTORY_ASH_PASS checks=%d limbsInitial=%d limbAllGone=%d firstBodyLoss=%d bodyAllGone=%d allDustGone=%d explosionStart=%d authoritativeTicks=%d seeds=%d pathSamples=%d maxMeshQuads=%d peakAshQuads=%d bodyVerts=%d timeline=%s%n",checks,startLimb,doneLimb,firstBody,allBody,allDust,blast,SealVictoryTimeline.TICKS,seeds,steps,maxQuads,maxDust,n,String.join(",",times));
    }
}
