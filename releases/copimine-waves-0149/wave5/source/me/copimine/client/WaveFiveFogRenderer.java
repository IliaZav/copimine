package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import me.copimine.client.WaveFiveFogMesh.Face;
import me.copimine.client.WaveFiveFogMesh.P;
import me.copimine.fabric.WaveFiveFogFrame;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ParticleStatus;

/** World-space volumes consume only the signed encounter frame's verified surfaces. */
public final class WaveFiveFogRenderer {
    static final Identifier ATLAS=Identifier.fromNamespaceAndPath("copimine","textures/effect/wave5_black_tide.png");
    private static ClientLevel world;
    private static Receipt active;
    private static WaveFiveFogFrame status;
    private static long statusAt;
    private static WaveFiveFogLease.Stamp order;
    private static boolean registered;
    private WaveFiveFogRenderer(){}

    public static synchronized void accept(WaveFiveFogFrame frame){
        var level=Minecraft.getInstance().level;
        if(level==null){clear();return;}
        if(!frame.dimension().equals(level.dimension().identifier().toString()))return;
        if(world!=level){clear();world=level;}
        var stamp=new WaveFiveFogLease.Stamp(frame.generation(),frame.sceneId(),frame.tick(),frame.stage(),frame.cycle(),frame.stageAge());
        if(!WaveFiveFogLease.accepts(order,stamp))return;
        order=stamp;status=frame.stage()>WaveFiveFogFrame.SUSPEND?frame:null;statusAt=level.getGameTime();
        // Flags report personal exposure, not existence of the signed physical bank.
        if(frame.stage()<WaveFiveFogFrame.WARN){
            active=null;return;
        }
        var allRefuges=frame.refuges().stream().map(r->new WaveFiveFogMesh.Refuge(r.x(),r.z(),r.floor16(),r.ceiling16(),r.side())).toList();
        var refuges=allRefuges.stream().filter(r->loaded(level,r.x(),r.z(),r.floor16(),r.side(),r.side())).toList();
        var banks=frame.banks().stream().map(b->new WaveFiveFogMesh.Bank(b.x(),b.z(),b.width(),b.depth(),b.floor16(),b.ceiling16()))
                .filter(b->WaveFiveFogMesh.exposed(b,allRefuges)&&loaded(level,b.x(),b.z(),b.floor16(),b.width(),b.depth())).toList();
        active=new Receipt(frame,stamp,statusAt,refuges,banks);
    }
    private static boolean loaded(ClientLevel level,int x,int z,int floor,int width,int depth){
        int y=Math.floorDiv(floor,16);
        return level.hasChunkAt(new BlockPos(x,y,z))&&level.hasChunkAt(new BlockPos(x+width-1,y,z+depth-1))
                &&level.hasChunkAt(new BlockPos(x+width-1,y,z))&&level.hasChunkAt(new BlockPos(x,y,z+depth-1));
    }
    public static synchronized WaveFiveFogFrame status(){
        if(world==null||world!=Minecraft.getInstance().level||status==null)return null;
        long age=world.getGameTime()-statusAt;
        return age>=0&&age<=WaveFiveFogLease.TIMEOUT?status:null;
    }
    public static synchronized void clear(){world=null;active=null;order=null;status=null;statusAt=0;}

    public static synchronized void register(){
        if(registered)return;
        registered=true;
        LevelRenderEvents.COLLECT_SUBMITS.register(context->{
            var client=Minecraft.getInstance();var render=context.levelState();
            synchronized(WaveFiveFogRenderer.class){
                if(world!=client.level){clear();return;}
                var receipt=active;
                if(receipt==null||world==null||render.cameraRenderState==null||render.cameraRenderState.pos==null)return;
                double elapsed=WaveFiveFogClock.elapsed(render.gameTime,receipt.arrived,render.worldPartialTicks);
                var frame=receipt.frame;
                double age=WaveFiveFogLease.age(receipt.stamp,frame.stageTicks(),0,elapsed);
                if(age<0)return;
                var eye=render.cameraRenderState.pos;
                P camera=new P(eye.x,eye.y,eye.z);
                boolean low=client.options.particles().get()!=ParticleStatus.ALL||client.options.screenEffectScale().get()<.58;
                var scene=new WaveFiveFogMesh.Scene(frame.stage(),age,frame.stageTicks(),frame.flags(),frame.seed(),
                        Math.floorDiv(frame.arenaX16(),16),Math.floorDiv(frame.arenaZ16(),16),receipt.refuges,receipt.banks);
                enqueue(context.submitNodeCollector(),WaveFiveFogMesh.sample(scene,low,camera),camera,low);
            }
        });
    }
    private static void enqueue(SubmitNodeCollector collector,List<Face> faces,P camera,boolean low){
        if(faces.isEmpty())return;
        var volume=new ArrayList<Face>();var guides=new ArrayList<Face>();
        for(var face:faces)(face.layer()==WaveFiveFogMesh.FOG?volume:guides).add(face);
        Comparator<Face> farFirst=Comparator.comparingDouble((Face f)->f.distance(camera)).reversed();
        var pose=new PoseStack();
        if(!volume.isEmpty()){
            volume.sort(farFirst);
            collector.submitCustomGeometry(pose,WaveFiveFogMaterial.layer(low),(p,b)->emit(p,b,volume,camera,0xC000C0));
        }
        if(!guides.isEmpty()){
            guides.sort(farFirst);
            collector.submitCustomGeometry(pose,RenderTypes.entityTranslucent(ATLAS),
                    (p,b)->emit(p,b,guides,camera,0xC000C0));
        }
    }
    private static void emit(PoseStack.Pose pose,VertexConsumer out,List<Face> faces,P camera,int light){
        for(var f:faces){
            var n=f.b().minus(f.a()).cross(f.c().minus(f.a()));
            double length=Math.sqrt(n.lengthSqr());if(length<1e-8)continue;
            float nx=(float)(n.x()/length),ny=(float)(n.y()/length),nz=(float)(n.z()/length);
            float u=f.tile()%4*64,v=f.tile()/4*64;
            float u0=(u+1.5f)/256,u1=(u+62.5f)/256,v0=(v+1.5f)/128,v1=(v+62.5f)/128;
            vertex(pose,out,f.a().minus(camera),u0,v1,f.rgba(),nx,ny,nz,light);
            vertex(pose,out,f.b().minus(camera),u1,v1,f.rgba(),nx,ny,nz,light);
            vertex(pose,out,f.c().minus(camera),u1,v0,f.rgba(),nx,ny,nz,light);
            vertex(pose,out,f.d().minus(camera),u0,v0,f.rgba(),nx,ny,nz,light);
        }
    }
    private static void vertex(PoseStack.Pose pose,VertexConsumer out,P p,float u,float v,int color,float nx,float ny,float nz,int light){
        out.addVertex(pose,(float)p.x(),(float)p.y(),(float)p.z()).setColor(color).setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,nx,ny,nz);
    }
    private record Receipt(WaveFiveFogFrame frame,WaveFiveFogLease.Stamp stamp,long arrived,
                           List<WaveFiveFogMesh.Refuge> refuges,List<WaveFiveFogMesh.Bank> banks){}
}
