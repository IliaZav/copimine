package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SealBodySweepFrame;
import me.copimine.fabric.SealBodySweepPose;
import me.copimine.fabric.SealTentacleStrikePose.Joint;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/** Phase-IV body silhouette and a single negotiated shared-pose strike. */
public final class SealBodySweepClient {
    private static final Identifier MARK=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png");
    private final LinkedHashMap<Integer,RiftMobs.Guardian> guardians=new LinkedHashMap<>();
    private ClientLevel world;
    private long generation,castId;
    private boolean stopped;
    private SealBodySweepFrame active;

    public static void register(){new SealBodySweepClient().install();}
    private void install(){
        ClientEntityEvents.ENTITY_LOAD.register((entity,level)->{
            if(entity instanceof RiftMobs.Guardian g){
                guardians.put(g.getId(),g);
                if(guardians.size()>12)guardians.remove(guardians.keySet().iterator().next());
            }
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity,level)->guardians.remove(entity.getId(),entity));
        ClientPlayNetworking.registerGlobalReceiver(SealBodySweepFrame.TYPE,(frame,ctx)->{
            var client=ctx.client();var level=client.level;var connection=ctx.player().connection;
            client.execute(()->{if(client.level==level&&client.getConnection()==connection)accept(frame,level);});
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener,client)->client.execute(()->{
            if(client.getConnection()==null||client.getConnection()==listener){move(null);guardians.clear();}
        }));
        ClientTickEvents.END_CLIENT_TICK.register(client->{if(client.level!=world)move(client.level);});
        LevelRenderEvents.COLLECT_SUBMITS.register(this::collect);
    }
    private void move(ClientLevel next){
        world=next;generation=castId=0;stopped=false;active=null;
        guardians.values().removeIf(g->g.level()!=next||g.isRemoved());
    }
    private void accept(SealBodySweepFrame f,ClientLevel level){
        if(level==null||!f.dimension().equals(level.dimension().identifier().toString()))return;
        if(world!=level)move(level);
        if(f.generation()<generation||f.generation()==generation&&f.castId()<castId)return;
        if(f.mode()==SealBodySweepFrame.CLEAR){generation=f.generation();castId=f.castId();active=null;stopped=true;return;}
        long now=level.getGameTime();
        if(f.startTick()>now+20||now-f.startTick()>=SealBodySweepPose.LIFE||f.generation()==generation&&f.castId()==castId&&(active!=null||stopped))return;
        generation=f.generation();castId=f.castId();active=f;stopped=false;
    }
    private void collect(LevelSubmitContext ctx){
        if(world==null||guardians.isEmpty())return;
        var state=ctx.levelState();var camera=state.cameraRenderState;
        if(camera==null||camera.pos==null)return;
        double tick=state.gameTime+state.worldPartialTicks;
        if(active!=null&&tick-active.startTick()>=SealBodySweepPose.LIFE){active=null;stopped=true;}
        var pose=new PoseStack();
        for(var g:guardians.values()){
            if(g.level()!=world||g.phase()!=3||g.role()!=8||!g.isAlive()||g.isRemoved()||g.cast()==16||
               g.distanceToSqr(camera.pos)>76*76||SealSceneGripRenderer.capture(g,state.worldPartialTicks)!=null)continue;
            Vec3 feet=g.getPosition(state.worldPartialTicks);
            if(!world.hasChunkAt(BlockPos.containing(feet)))continue;
            var head=BlockPos.containing(feet.add(0,1.55,0));
            int light=(Math.max(world.getBrightness(LightLayer.BLOCK,head),7)<<4)|(world.getBrightness(LightLayer.SKY,head)<<20);
            double idle=tick+(g.getId()%15)*3.2;
            double facing=Math.toRadians(g.getYRot())+Math.PI*.5;
            var strike=active!=null&&active.bossId()==g.getId()&&active.generation()==g.generation()&&
                tick>=active.startTick()&&Math.hypot(feet.x-active.x(),feet.z-active.z())<1.10?active:null;
            double age=strike==null?0:tick-strike.startTick();
            for(int side:new int[]{-1,1}){
                boolean moving=strike!=null&&strike.side()==side;
                List<Joint> rail=moving?SealBodySweepPose.sample(strike,age):SealBodySweepPose.idle(feet.x,feet.y,feet.z,facing,side,idle);
                var rig=ArtistTentacleRig.bodySweep(rail,moving?strike.heading():facing,side,moving?age:-idle);
                LastSealLimbRender.draw(rig,g.distanceToSqr(camera.pos)<38*38||moving,camera.pos,light,pose,ctx.submitNodeCollector());
            }
            if(strike!=null&&age<SealBodySweepPose.WINDUP){
                var rim=warningEdge(strike);
                int color=((int)(105+120*age/SealBodySweepPose.WINDUP)<<24)|0x00caa981;
                ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityTranslucent(MARK),(m,b)->guide(m,b,rim,camera.pos,color,light));
            }
        }
    }
    /** A thin outer swipe trace measured on the same captured tip path; no filled sector. */
    static List<Vec3> warningEdge(SealBodySweepFrame f){
        var result=new ArrayList<Vec3>();
        for(int i=0;i<=SealBodySweepPose.SWING*2;i++){
            var tip=SealBodySweepPose.sample(f,SealBodySweepPose.WINDUP+i*.5).getLast();
            var out=new Vec3(tip.x()-f.x(),0,tip.z()-f.z()).normalize().scale(tip.radius());
            result.add(new Vec3(tip.x()+out.x,f.feet()+.043,tip.z()+out.z));
        }
        return List.copyOf(result);
    }
    private static void guide(PoseStack.Pose pose,VertexConsumer out,List<Vec3> edge,Vec3 eye,int color,int light){
        for(int i=1;i<edge.size();i++){
            if(i%4==0)continue; // a dashed line reads as warning, not a blocking wall
            Vec3 a=edge.get(i-1),b=edge.get(i),n=b.subtract(a).normalize().cross(new Vec3(0,1,0)).scale(.036);
            vert(pose,out,a.subtract(n).subtract(eye),0,0,color,light);vert(pose,out,a.add(n).subtract(eye),0,1,color,light);
            vert(pose,out,b.add(n).subtract(eye),1,1,color,light);vert(pose,out,b.subtract(n).subtract(eye),1,0,color,light);
        }
    }
    private static void vert(PoseStack.Pose pose,VertexConsumer out,Vec3 v,float u,float w,int color,int light){
        out.addVertex(pose,(float)v.x,(float)v.y,(float)v.z).setColor(color).setUv(u,w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,0,1,0);
    }
}
