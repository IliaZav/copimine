package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SealVictoryFrame;
import me.copimine.fabric.SealVictoryTimeline;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static me.copimine.fabric.SealSceneTimeline.ease;
import static me.copimine.fabric.SealVictoryTimeline.*;

/** Freely observable presentation; no input, camera, entity creation or block writes. */
public final class SealVictoryRenderer {
    private static final Identifier ATLAS=Identifier.fromNamespaceAndPath("copimine","textures/entity/seal_scene.png");
    private record Entry(SealVictoryFrame frame,long received,double age,HashMap<Long,Double> floors) {
        double clock(double local){return predict(age,received,local);}
    }
    private record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 n,int tile,int tint){}
    private record Mesh(long id,long tick,int detail,List<Face> matte,List<Face> light){}
    record Body(Vec3 feet,float yaw,float pitch,ChameleonGuardianGeometry.GuardianPose pose,double mantle){}
    private static Entry entry;
    private static ClientLevel clientWorld;
    private static long generation,id,packet;
    private static boolean tombstone;
    private static Mesh cached;
    private SealVictoryRenderer(){}

    public static void register(){
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
            var level=Minecraft.getInstance().level;
            if(!world(level)||entry==null)return;
            var scene=entry;
            double local=localClock(ctx.levelState().gameTime,ctx.levelState().worldPartialTicks);
            double age=scene.clock(local);
            if(age<Cue.IMPACT.start||age>=Cue.QUIET.start)return;
            var eye=ctx.levelState().cameraRenderState.pos;
            if(eye.distanceToSqr(feet(scene.frame))>126*126)return;
            long time=(long)Math.floor(local*2);
            int detail=switch(Minecraft.getInstance().options.particles().get()){
                case ALL->2;case DECREASED->1;case MINIMAL->0;
            };
            var mesh=cached;
            if(mesh==null||mesh.id!=scene.frame.sceneId()||mesh.tick!=time||mesh.detail!=detail){
                var solid=new ArrayList<Face>();var glow=new ArrayList<Face>();
                SealVictoryMesh.render((a,b,c,d,tile,tint,lit)->{
                    Vec3 n=b.subtract(a).cross(c.subtract(a)).normalize();
                    if(n.lengthSqr()>1e-8)(lit?glow:solid).add(new Face(a,b,c,d,n,tile,tint));
                },scene.frame,age,(x,z)->floor(level,scene,x,z),detail);
                mesh=cached=new Mesh(scene.frame.sceneId(),time,detail,List.copyOf(solid),List.copyOf(glow));
            }
            var matrices=new PoseStack();
            if(!mesh.matte.isEmpty()){
                var faces=mesh.matte;
                ctx.submitNodeCollector().submitCustomGeometry(matrices,RenderTypes.entityCutout(ATLAS),
                    (m,b)->draw(m,b,faces,eye,0xb000a0));
            }
            if(!mesh.light.isEmpty()){
                var faces=mesh.light;
                ctx.submitNodeCollector().submitCustomGeometry(matrices,RenderTypes.entityTranslucentEmissive(ATLAS),
                    (m,b)->draw(m,b,faces,eye,0xf000f0));
            }
        });
    }
    static double localClock(long wholeTick,float partial){
        // Widen first: adding a float to long after months of uptime drops
        // both partial ticks and entire ground-impact ticks.
        return (double)wholeTick+(Float.isFinite(partial)?Math.clamp((double)partial,0,1):0);
    }
    static double predict(double receivedAge,long receivedTick,double local){
        if(receivedAge>=TICKS)return TICKS;
        double age=Math.max(0,receivedAge);
        double frameAge=Math.max(0,local-receivedTick);
        // Receipts arrive every 10 ticks and on every cue. Never preplay an
        // impact or closure that the server has not advanced to yet.
        return Math.min(age+Math.min(10,frameAge),Math.nextDown((double)cue(age).end));
    }

    static boolean accepts(SealVictoryFrame f,long generation,long id,long tick,boolean ended){
        if(f.generation()!=generation)return f.generation()>generation;
        if(f.sceneId()!=id)return f.sceneId()>id;
        return f.tick()>=tick&&!ended;
    }
    public static void accept(SealVictoryFrame frame){
        var level=Minecraft.getInstance().level;
        if(!world(level)||!accepts(frame,generation,id,packet,tombstone))return;
        long local=level.getGameTime();
        boolean same=entry!=null&&entry.frame.generation()==frame.generation()&&entry.frame.sceneId()==frame.sceneId();
        double age=same?Math.max(frame.age(),entry.clock(local)):frame.age();
        var floors=same?entry.floors:new HashMap<Long,Double>();
        generation=frame.generation();id=frame.sceneId();packet=frame.tick();
        if(frame.mode()==SealVictoryFrame.CLEAR){entry=null;cached=null;tombstone=true;return;}
        tombstone=false;
        if(!same)cached=null;
        entry=new Entry(frame,local,age,floors);
    }
    public static void clear(){entry=null;cached=null;generation=0;id=0;packet=0;tombstone=false;clientWorld=null;}
    private static boolean world(ClientLevel next){if(clientWorld!=next){clear();clientWorld=next;}return next!=null;}
    static double age(ClientLevel level,long decorGeneration,double local){
        if(!world(level)||entry==null||entry.frame.generation()!=decorGeneration)return -1;
        return Math.min(TICKS,entry.clock(local));
    }
    static Body capture(RiftMobs.Guardian actor,float partial){
        if(!(actor.level() instanceof ClientLevel level)||!world(level)||entry==null
                ||actor.getId()!=entry.frame.bossId()||actor.role()!=8)return null;
        double age=entry.clock(localClock(level.getGameTime(),partial));
        if(age>=TICKS)return null;
        return body(entry.frame,age,floor(level,entry,entry.frame.bodyX(),entry.frame.bodyZ()));
    }
    static Body body(SealVictoryFrame f,double age,double ground){
        // Reuse the planted layer; older death clips can translate independent limb roots.
        var p=GuardianMotion.sealLayer((float)age,1,(float)(.36*recoil(age)),(float)(.78*brace(age)));
        float pitch=(float)pitch(age);
        var feet=feet(f);
        double initial=Double.isFinite(ground)?Math.min(feet.y,ground):feet.y;
        double grounded=feet.y+(initial-feet.y)*ease((age-7)/74);
        // Preserve the actual mesh above the sampled floor. Solve contact from its
        // widest extremities, not a hardcoded axis or an artificial display pivot.
        double angle=Math.toRadians(pitch), cos=Math.cos(angle), sin=Math.sin(angle);
        double min=0;
        if(age>=16){
            var down=new double[]{0};
            ChameleonGuardianGeometry.load().faces(p,-3,(x,y,z,u,v,nx,ny,nz)->{
                double localY=1.501-EndRiftBossWorldScalePolicy.modelOriginCorrectionY()-y/16.0;
                down[0]=Math.min(down[0],localY*cos-z/16.0*sin);
            });
            min=down[0];
        }
        double support=Math.max(0,-min-.012)*ease((age-16)/15);
        return new Body(new Vec3(feet.x,grounded+support,feet.z),(float)f.yaw(),pitch,p,1-ease((age-151)/100));
    }

    private static double floor(ClientLevel world,Entry scene,double x,double z){
        var frame=scene.frame;
        var pos=new Vec3(x,frame.bodyY(),z);
        if(!world.hasChunkAt(BlockPos.containing(pos)))return Double.NaN;
        // Wet concavities with no solid support stay empty. Quantize to eight
        // samples per block edge instead of raycasting the same plates every frame.
        long key=(Math.round(x*8)<<32)^(Math.round(z*8)&0xffffffffL);
        if(scene.floors.containsKey(key))return scene.floors.get(key);
        var hit=world.clip(new ClipContext(pos.add(0,1.15,0),pos.add(0,-4.75,0),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
        double result=hit.getType()==HitResult.Type.BLOCK&&hit.getDirection()==Direction.UP?hit.getLocation().y:Double.NaN;
        if(scene.floors.size()<1024)scene.floors.put(key,result);
        return result;
    }
    private static void draw(PoseStack.Pose matrix,VertexConsumer out,List<Face> faces,Vec3 camera,int light){
        for(var f:faces){
            float x=(f.tile%4)*32,y=(f.tile/4)*32,u=(x+1.5f)/128,v=(y+1.5f)/64,u1=(x+30.5f)/128,v1=(y+30.5f)/64;
            vertex(matrix,out,f.a,f.n,camera,u,v,f.tint,light);vertex(matrix,out,f.b,f.n,camera,u1,v,f.tint,light);
            vertex(matrix,out,f.c,f.n,camera,u1,v1,f.tint,light);vertex(matrix,out,f.d,f.n,camera,u,v1,f.tint,light);
        }
    }
    private static void vertex(PoseStack.Pose m,VertexConsumer out,Vec3 p,Vec3 n,Vec3 camera,float u,float v,int tint,int light){
        out.addVertex(m,(float)(p.x-camera.x),(float)(p.y-camera.y),(float)(p.z-camera.z))
                .setColor(tint).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(m,(float)n.x,(float)n.y,(float)n.z);
    }
}
