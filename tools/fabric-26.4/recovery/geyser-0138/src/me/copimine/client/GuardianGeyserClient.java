package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.GuardianGeyserFrame;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.world.level.LightLayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

/** A single two-pass world renderer, driven only by the live Fabric payload lease. */
public final class GuardianGeyserClient implements ClientModInitializer {
    private static final Identifier ATLAS=Identifier.fromNamespaceAndPath("copimine","textures/effect/guardian_geyser_atlas.png");
    private static final int[] UV_X={0,0,1,1},UV_Y={0,1,1,0};
    private final GuardianGeyserLease lease=new GuardianGeyserLease();
    private ClientLevel world;
    private GuardianGeyserMesh.Plan plan;
    private byte kind=-1;

    @Override public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(GuardianGeyserFrame.TYPE,(frame,ctx)->{
            var client=ctx.client();
            var level=client.level;
            var listener=ctx.player().connection;
            // A callback queued across reconnection must not paint an old world,
            // including worlds which happen to reuse the same dimension id.
            client.execute(()->{
                if(client.level==level&&client.getConnection()==listener)receive(frame,level);
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener,client)->client.execute(()->{
            if(client.getConnection()==null||client.getConnection()==listener)clear();
        }));
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            if(client.level!=world)clear();
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(this::collect);
    }

    private synchronized void receive(GuardianGeyserFrame frame,ClientLevel level){
        if(level==null||!frame.dimension().equals(level.dimension().identifier().toString()))return;
        if(level!=world){clear();world=level;}
        if(!lease.accept(frame,level.getGameTime()))return;
        if(frame.state()==GuardianGeyserFrame.CLEAR){plan=null;return;}
        if(plan==null||kind!=frame.kind()||!plan.input().equals(frame.cells())){
            kind=frame.kind();
            plan=GuardianGeyserMesh.plan(frame.cells(),frame.kind());
        }
    }

    private synchronized void clear(){world=null;plan=null;kind=-1;lease.clear();}

    private record Lit(GuardianGeyserMesh.Face face,GuardianGeyserMesh.P centre,int light) {}

    private synchronized void collect(LevelSubmitContext context){
        var client=Minecraft.getInstance();
        if(world==null||world!=client.level){if(world!=null)clear();return;}
        var level=context.levelState();
        var camera=level.cameraRenderState;
        if(plan==null||camera==null||camera.pos==null)return;
        var current=lease.sample(world.getGameTime(),level.worldPartialTicks);
        if(current==null){plan=null;return;}
        var eye=new GuardianGeyserMesh.P(camera.pos.x,camera.pos.y,camera.pos.z);
        boolean low=client.options.particles().get()!=ParticleStatus.ALL
                || client.options.screenEffectScale().get()<.40;
        var faces=GuardianGeyserMesh.sample(plan,current.frame(),current.age(),low,eye,c->world.hasChunkAt(
                BlockPos.containing(c.x()+.5,c.floor()+.02,c.z()+.5)));
        if(faces.isEmpty())return;
        enqueue(context.submitNodeCollector(),faces,eye,world);
    }

    private static void enqueue(SubmitNodeCollector submits,List<GuardianGeyserMesh.Face> faces,
                                GuardianGeyserMesh.P camera,ClientLevel level){
        var solid=new ArrayList<Lit>(faces.size());
        var clear=new ArrayList<Lit>(Math.min(260,faces.size()));
        var light=new HashMap<Long,Integer>(100);
        for(var face:faces){
            var centre=face.center();
            var pos=BlockPos.containing(centre.x(),centre.y(),centre.z());
            long key=BlockPos.asLong(pos.getX(),pos.getY(),pos.getZ());
            int rgb=light.computeIfAbsent(key,unused->level.getBrightness(LightLayer.BLOCK,pos)<<4
                    |level.getBrightness(LightLayer.SKY,pos)<<20);
            int packed=(rgb&0xffffff00)|Math.max(rgb&255,face.blockLight()<<4);
            (face.translucent()?clear:solid).add(new Lit(face,centre,packed));
        }
        var pose=new PoseStack();
        if(!solid.isEmpty())submits.submitCustomGeometry(pose,RenderTypes.entityCutout(ATLAS),
                (matrix,vertices)->emit(matrix,vertices,solid,camera));
        if(!clear.isEmpty()){
            clear.sort(Comparator.comparingDouble((Lit f)->f.centre.dist2(camera)).reversed());
            submits.submitCustomGeometry(pose,RenderTypes.entityTranslucent(ATLAS),
                    (matrix,vertices)->emit(matrix,vertices,clear,camera));
        }
    }

    private static void emit(PoseStack.Pose matrix,VertexConsumer out,List<Lit> faces,GuardianGeyserMesh.P camera){
        for(var entry:faces){
            var f=entry.face;
            var n=f.normal();
            float u=(f.tile()%4*32+.56f)/128f,v=(f.tile()/4*32+.56f)/64f;
            float du=30.88f/128f,dv=30.88f/64f;
            faceVertex(matrix,out,f.a(),camera,n,f,entry.light,u,v,du,dv,0);
            faceVertex(matrix,out,f.b(),camera,n,f,entry.light,u,v,du,dv,1);
            faceVertex(matrix,out,f.c(),camera,n,f,entry.light,u,v,du,dv,2);
            faceVertex(matrix,out,f.d(),camera,n,f,entry.light,u,v,du,dv,3);
        }
    }

    private static void faceVertex(PoseStack.Pose pose,VertexConsumer out,GuardianGeyserMesh.P p,
                                   GuardianGeyserMesh.P camera,GuardianGeyserMesh.P normal,
                                   GuardianGeyserMesh.Face f,int light,float u,float v,float du,float dv,int index){
        int i=(index+f.rotation())&3;
        out.addVertex(pose,(float)(p.x()-camera.x()),(float)(p.y()-camera.y()),(float)(p.z()-camera.z()))
                .setColor(f.color()).setUv(u+UV_X[i]*du,v+UV_Y[i]*dv).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose,(float)normal.x(),(float)normal.y(),(float)normal.z());
    }
}
