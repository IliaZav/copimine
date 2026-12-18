package me.copimine.fabric;

import java.util.List;
import java.util.ArrayList;
import com.mojang.blaze3d.vertex.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import me.copimine.client.EventHud;
import me.copimine.client.RiftVfx;
import me.copimine.client.TripVisuals;
import me.copimine.client.WorldScreen;
import me.copimine.client.AdminScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import static me.copimine.endevent.domain.RamMovingEarthquakePolicy.*;

public final class RiftClient implements ClientModInitializer {
    private static final int SEGMENTS=64;
    private static final double[] X=new double[SEGMENTS+1], Z=new double[SEGMENTS+1], RIDGE=new double[SEGMENTS+1];
    static {
        for(int i=0;i<=SEGMENTS;i++) {
            double a=2*Math.PI*(i%SEGMENTS)/SEGMENTS;
            X[i]=Math.cos(a);
            Z[i]=Math.sin(a);
            RIDGE[i]=.48+.21*Math.sin(17*a)+.14*Math.cos(9*a);
        }
    }
    private volatile List<Protocol.Shock> fronts=List.of();
    public void onInitializeClient() {
        me.copimine.client.NativeRenderers.register();
        me.copimine.fabric.dungeon.BuilderOverlay.register();
        RiftVfx.register();
        ClientPlayNetworking.registerGlobalReceiver(Panel.Menu.ID,(menu,ctx)->
            Minecraft.getInstance().gui.setScreen(new ServiceScreen(menu.panel(),true)));
        ClientPlayNetworking.registerGlobalReceiver(Panel.ID,(panel,ctx)->{
            if(panel.page().equals("trip")){TripInput.start(panel.lines().getFirst());return;}
            if(panel.page().equals("recipesChanged")){
                if(Minecraft.getInstance().gui.screen() instanceof LabScreen s && s.selecting())
                    Minecraft.getInstance().gui.setScreen(new LabScreen(new Panel("recipes",panel.lines())));
                return;
            }
            if(panel.page().equals("recipes")||panel.page().equals("labPlay")){
                Minecraft.getInstance().gui.setScreen(new LabScreen(panel));return;
            }
            Minecraft.getInstance().gui.setScreen(new ServiceScreen(panel));
        });
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath("copimine","event_hud"),EventHud.INSTANCE);
        var layer=RenderTypes.entityTranslucentEmissive(Identifier.fromNamespaceAndPath("copimine","textures/ram_fault.png"));
        ClientPlayConnectionEvents.DISCONNECT.register((handler,game) -> {
            TripInput.reset();fronts=List.of();RiftVfx.clear();TripVisuals.clear();EventHud.reset();
        });
        ClientPlayNetworking.registerGlobalReceiver(Protocol.State.ID,(f,ctx) -> {
            // End Rift reset owns only Rift state. Trip visuals have their own packet lease.
            if(f.generation()==0){fronts=List.of();RiftVfx.clear();EventHud.reset();return;}
            EventHud.accept(f);
        });
        ClientPlayNetworking.registerGlobalReceiver(Protocol.Fx.ID,(f,ctx) -> {
            RiftVfx.accept(f);
            if(f.kind()==Protocol.Fx.CINEMATIC)EventHud.acceptCinematic(f.label(),f.ticks());
        });
        ClientPlayNetworking.registerGlobalReceiver(Protocol.Fog.ID,(f,ctx) -> EventHud.accept(f));
        ClientPlayNetworking.registerGlobalReceiver(Protocol.TripVisual.ID,(f,ctx) -> TripVisuals.accept(f));
        ClientPlayNetworking.registerGlobalReceiver(Protocol.WorldFrame.ID,(f,ctx) -> {
            var game=Minecraft.getInstance();
            game.gui.setScreen(new WorldScreen(f));
        });
        ClientPlayNetworking.registerGlobalReceiver(Protocol.AdminFrame.ID,(f,ctx) -> {
            var game=Minecraft.getInstance();
            game.gui.setScreen(new AdminScreen(f));
        });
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
            ctx.submitNodeCollector().submitCustomGeometry(pose,layer,(matrix,out) -> {
                for (var f:frame) {
                    double age=time-f.tick();
                    if (age>=0 && age<BEAT_FRONT_TICKS && camera.distanceToSqr(f.x(),f.y(),f.z())<96*96)
                        draw(matrix,out,f,age,camera);
                }
            });
        });
    }

    private static void draw(PoseStack.Pose pose,VertexConsumer out,Protocol.Shock f,double age,net.minecraft.world.phys.Vec3 camera) {
        double r=FRONT_MAX_RADIUS*Math.min(1,(age+1)/BEAT_FRONT_TICKS);
        // Keep the same angular samples while expanding to avoid shimmering ridges.
        int n=SEGMENTS;
        double cx=f.x()-camera.x,cy=f.y()-camera.y,cz=f.z()-camera.z;
        float fade=(float)Math.min(1,(BEAT_FRONT_TICKS-age)/4);
        for (int i=0;i<n;i++) {
            for(int band=0;band<3;band++) {
                vertex(pose,out,f,cx,cy,cz,r,fade,i,band,0,0);
                vertex(pose,out,f,cx,cy,cz,r,fade,i+1,band,1,0);
                vertex(pose,out,f,cx,cy,cz,r,fade,i+1,band+1,1,1);
                vertex(pose,out,f,cx,cy,cz,r,fade,i,band+1,0,1);
            }
        }
    }

    private static void vertex(PoseStack.Pose pose,VertexConsumer out,Protocol.Shock f,double cx,double cy,double cz,double r,
                               float fade,int i,int row,float u,float v) {
        double x=X[i],z=Z[i];
        double h=.055+(row==1 ? RIDGE[i]*(f.finale()?2:1)*fade:0);
        double radius=Math.max(0,r-switch(row){case 0 -> 0; case 1 -> .17; case 2 -> .76; default -> 2.2;});
        int rgb=row==0 ? 0x645776 : f.finale()?0xffb042:0xcf82ff;
        int color=rgb | ((int)(row==3 ? 0 : fade*245)<<24);
        out.addVertex(pose,(float)(cx+x*radius),(float)(cy+h),(float)(cz+z*radius))
            .setColor(color).setUv(v,u).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0)
            .setNormal(pose,(float)x,.4f,(float)z);
    }
}
