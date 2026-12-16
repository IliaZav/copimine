package me.copimine.fabric;

import java.util.List;
import java.util.ArrayList;
import com.mojang.blaze3d.vertex.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import static me.copimine.endevent.domain.RamMovingEarthquakePolicy.*;

public final class RiftClient implements ClientModInitializer {
    private volatile List<Protocol.Shock> fronts=List.of();
    public void onInitializeClient() {
        me.copimine.client.NativeRenderers.register();
        me.copimine.fabric.dungeon.BuilderOverlay.register();
        var layer=RenderTypes.entityTranslucentEmissive(Identifier.fromNamespaceAndPath("copimine","textures/ram_fault.png"));
        ClientPlayConnectionEvents.DISCONNECT.register((handler,game) -> fronts=List.of());
        ClientPlayNetworking.registerGlobalReceiver(Protocol.Shock.ID,(f,ctx) -> {
            if (f.tick()<0) { fronts=List.of(); return; }
            if (!allFinite(f.x(),f.y(),f.z())) return;
            var next=new ArrayList<>(fronts);
            if (next.size()>=3) next.removeFirst();
            next.add(f);
            fronts=List.copyOf(next);
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            var frame=fronts;
            var state=ctx.levelState();
            double time=state.gameTime+state.worldPartialTicks;
            if (frame.isEmpty() || time-frame.getLast().tick()>=BEAT_FRONT_TICKS) return;
            var camera=state.cameraRenderState.pos;
            var pose=new PoseStack();
            pose.translate(-camera.x,-camera.y,-camera.z);
            ctx.submitNodeCollector().submitCustomGeometry(pose,layer,(matrix,out) -> {
                for (var f:frame) {
                    double age=time-f.tick();
                    if (age>=0 && age<BEAT_FRONT_TICKS && camera.distanceToSqr(f.x(),f.y(),f.z())<96*96)
                        draw(matrix,out,f,age);
                }
            });
        });
    }

    private static void draw(PoseStack.Pose pose,VertexConsumer out,Protocol.Shock f,double age) {
        double r=FRONT_MAX_RADIUS*Math.min(1,(age+1)/BEAT_FRONT_TICKS);
        int n=Math.clamp((int)(r*5),32,112);
        float fade=(float)Math.min(1,(BEAT_FRONT_TICKS-age)/4);
        for (int i=0;i<n;i++) {
            for(int band=0;band<3;band++) {
                vertex(pose,out,f,r,fade,i,n,band,0,0);
                vertex(pose,out,f,r,fade,i+1,n,band,1,0);
                vertex(pose,out,f,r,fade,i+1,n,band+1,1,1);
                vertex(pose,out,f,r,fade,i,n,band+1,0,1);
            }
        }
    }

    private static void vertex(PoseStack.Pose pose,VertexConsumer out,Protocol.Shock f,double r,
                               float fade,int i,int n,int row,float u,float v) {
        double a=2*Math.PI*i/n, x=Math.cos(a),z=Math.sin(a);
        double h=.055+(row==1 ? (.48+.21*Math.sin(17*a)+.14*Math.cos(9*a))*(f.finale()?2:1)*fade:0);
        double radius=Math.max(0,r-switch(row){case 0 -> 0; case 1 -> .17; case 2 -> .76; default -> 2.2;});
        int rgb=row==0 ? 0x645776 : f.finale()?0xffb042:0xcf82ff;
        int color=rgb | ((int)(row==3 ? 0 : fade*245)<<24);
        out.addVertex(pose,(float)(f.x()+x*radius),(float)(f.y()+h),(float)(f.z()+z*radius))
            .setColor(color).setUv(v,u).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0)
            .setNormal(pose,(float)x,.4f,(float)z);
    }
}
