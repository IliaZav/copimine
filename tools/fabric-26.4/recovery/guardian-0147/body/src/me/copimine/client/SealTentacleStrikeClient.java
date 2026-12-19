package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.ArrayList;
import me.copimine.fabric.SealTentacleStrikeFrame;
import me.copimine.fabric.SealTentacleStrikePose;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/** Bounded visual lease. Shared server bones are consumed in world coordinates, never reconstructed. */
public final class SealTentacleStrikeClient implements ClientModInitializer {
    private static final Identifier MARK=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png");
    static SealTentacleStrikeClient instance;
    private ClientLevel world;
    private final Lease lease=new Lease();

    static final class Lease {
        long generation,castId; SealTentacleStrikeFrame active; boolean stopped;
        void accept(SealTentacleStrikeFrame frame,long now) {
            if(frame.generation()<generation||frame.generation()==generation&&frame.castId()<castId)return;
            if(frame.mode()==SealTentacleStrikeFrame.CLEAR){
                generation=frame.generation();castId=frame.castId();
                active=null;stopped=true; // Includes CLEAR received before this cast's first START.
                return;
            }
            if(frame.startTick()>now+20||now-frame.startTick()>=SealTentacleStrikePose.LIFE)return;
            if(frame.generation()==generation&&frame.castId()==castId&&(active!=null||stopped))return;
            generation=frame.generation();castId=frame.castId();
            active=frame;stopped=false;
        }
        SealTentacleStrikeFrame current(double tick){
            if(active!=null&&tick-active.startTick()>=SealTentacleStrikePose.LIFE){active=null;stopped=true;}
            return active;
        }
        void reset(){generation=castId=0;stopped=false;active=null;}
    }

    @Override public void onInitializeClient(){
        instance=this;
        SealBodySweepClient.register();
        ClientPlayNetworking.registerGlobalReceiver(SealTentacleStrikeFrame.TYPE,(frame,ctx)->{
            var client=ctx.client();var level=client.level;var connection=ctx.player().connection;
            client.execute(()->{
                if(client.level==level&&client.getConnection()==connection)receive(frame,level);
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener,client)->client.execute(()->{
            if(client.getConnection()==null||client.getConnection()==listener)clear();
        }));
        ClientTickEvents.END_CLIENT_TICK.register(client->{if(client.level!=world)clear();});
        LevelRenderEvents.COLLECT_SUBMITS.register(this::collect);
    }

    void receive(SealTentacleStrikeFrame f,ClientLevel level) {
        if(level==null||!f.dimension().equals(level.dimension().identifier().toString()))return;
        if(level!=world){clear();world=level;}
        lease.accept(f,level.getGameTime());
    }
    private void clear(){world=null;lease.reset();}

    private void collect(LevelSubmitContext ctx) {
        if(world==null||Minecraft.getInstance().level!=world)return;
        var state=ctx.levelState();var camera=state.cameraRenderState;
        if(camera==null||camera.pos==null)return;
        double tick=state.gameTime+state.worldPartialTicks;
        var frame=lease.current(tick);
        if(frame==null||tick<frame.startTick())return;
        var base=new Vec3(frame.x(),frame.y(),frame.z());
        if(camera.pos.distanceToSqr(base)>130*130)return;
        var anchor=BlockPos.containing(base);
        if(!world.hasChunkAt(anchor))return;
        double age=tick-frame.startTick();
        int light=Math.max(world.getBrightness(LightLayer.BLOCK,anchor),8)<<4
                    | world.getBrightness(LightLayer.SKY,anchor)<<20;
        var pose=new PoseStack();
        LastSealLimbRender.draw(ArtistTentacleRig.giant(frame,age),true,camera.pos,light,pose,ctx.submitNodeCollector());
        if(age<SealTentacleStrikePose.WARN) {
            var path=SealTentacleStrikePose.grounded(frame);
            int alpha=(int)(125+85*Math.clamp(age/SealTentacleStrikePose.WARN,0,1));
            int tint=alpha<<24|0x00d7bca9;
            ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityTranslucent(MARK),(m,b)->
                marks(m,b,path,frame.y()+.049,camera.pos,tint));
        }
    }

    record Mark(int joint,Vec3 p) {}

    /** Full projected tapered footprint, including both rounded ends. */
    static List<Mark> warningOutline(List<SealTentacleStrikePose.Joint> path,double y) {
        var out=new ArrayList<Mark>(48);
        int n=path.size()-1;
        for(int i=0;i<=n;i++)out.add(edge(path,i,y,0));
        for(int k=1;k<=12;k++)out.add(edge(path,n,y,k*Math.PI/12));
        for(int i=n-1;i>=0;i--)out.add(edge(path,i,y,Math.PI));
        for(int k=1;k<12;k++)out.add(edge(path,0,y,Math.PI+k*Math.PI/12));
        return List.copyOf(out);
    }
    private static Mark edge(List<SealTentacleStrikePose.Joint> path,int i,double y,double turn) {
        var here=path.get(i);
        var a=path.get(Math.max(0,i-1));var b=path.get(Math.min(path.size()-1,i+1));
        var heading=new Vec3(b.x()-a.x(),0,b.z()-a.z()).normalize();
        var side=new Vec3(-heading.z,0,heading.x);
        var to=new Vec3(here.x(),y,here.z()).add(side.scale(Math.cos(turn)*here.radius()))
                .add(heading.scale(Math.sin(turn)*here.radius()));
        return new Mark(i,to);
    }
    private static void marks(PoseStack.Pose p,VertexConsumer out,List<SealTentacleStrikePose.Joint> path,
                              double y,Vec3 eye,int color){
        var outline=warningOutline(path,y);
        for(int i=0;i<outline.size();i++){
            var a=outline.get(i).p;var b=outline.get((i+1)%outline.size()).p;
            var tangent=b.subtract(a).normalize();
            var width=new Vec3(-tangent.z,0,tangent.x).scale(.062);
            plate(p,out,a.subtract(width),b.subtract(width),b.add(width),a.add(width),eye,color);
        }
    }
    private static void plate(PoseStack.Pose p,VertexConsumer o,Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 eye,int tint){
        if(b.subtract(a).cross(c.subtract(a)).y<0){var swap=b;b=d;d=swap;}
        vertex(p,o,a.subtract(eye),0,0,tint);vertex(p,o,b.subtract(eye),1,0,tint);
        vertex(p,o,c.subtract(eye),1,1,tint);vertex(p,o,d.subtract(eye),0,1,tint);
    }
    private static void vertex(PoseStack.Pose p,VertexConsumer o,Vec3 v,float u,float w,int tint){
        o.addVertex(p,(float)v.x,(float)v.y,(float)v.z).setColor(tint).setUv(u,w)
          .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00f000f0).setNormal(p,0,1,0);
    }
}
