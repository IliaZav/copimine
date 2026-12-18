package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.Protocol;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** Bounded, depth-tested world-space effects, driven only by the server's committed frames. */
public final class RiftVfx {
    private static final int MAX_EFFECTS=24;
    private record Entry(Protocol.Fx fx,long start){}
    private static volatile List<Entry> entries=List.of();
    private static volatile Entry crown;
    private static volatile List<Protocol.Shock> fronts=List.of();
    private static ClientLevel visualWorld;
    private static final Identifier TENDRIL=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/end_rift_tentacle_hd.png");
    private static final Identifier WHITE=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png");
    private static final Identifier MATERIALS=Identifier.fromNamespaceAndPath("copimine","textures/effect/spell_materials.png");

    public static void accept(Protocol.Fx fx){
        var level=Minecraft.getInstance().level;
        if(!moveWorld(level))return;
        long now=level.getGameTime();
        if(fx.kind()==Protocol.Fx.CROWN){crown=fx.ticks()==0?null:new Entry(fx,now);return;}
        var next=new ArrayList<>(entries);
        next.removeIf(e->now-e.start>e.fx.ticks());
        if(fx.label().equals("guardian_clear") && fx.ticks()==0){
            next.removeIf(e->e.fx.label().startsWith("guardian_"));entries=List.copyOf(next);return;
        }
        if(fx.label().equals("guardian_seal_beam_warn"))
            next.removeIf(e->e.fx.label().equals("guardian_seal_beam_warn"));
        if(fx.label().equals("guardian_beam_live"))
            next.removeIf(e->e.fx.label().equals("guardian_beam_live") || e.fx.label().equals("guardian_seal_beam_warn"));
        if(fx.kind()==Protocol.Fx.BATTERY && fx.ticks()==0){
            next.removeIf(e->SiegeFxIds.terminal(e.fx,fx));
            entries=List.copyOf(next);return;
        }
        if(fx.ticks()<=0 || fx.ticks()>800 || !RiftSpellGeometry.effect(fx.kind()))return;
        if(fx.kind()==Protocol.Fx.RING && SiegeFxIds.warning(fx.label()))next.removeIf(e->SiegeFxIds.refresh(e.fx,fx));
        if(next.size()>=MAX_EFFECTS){
            int evict=-1,best=priority(fx);
            for(int i=0;i<next.size();i++){
                int p=priority(next.get(i).fx);
                if(p<best || p==best && evict<0){evict=i;best=p;}
            }
            // Decorative debris must never evict a pending hit marker or a live cut beam.
            if(evict<0)return;
            next.remove(evict);
        }
        next.add(new Entry(fx,now));entries=List.copyOf(next);
    }
    private static int priority(Protocol.Fx f){
        String label=f.label();
        if(label.equals("guardian_beam_live") || f.kind()==Protocol.Fx.FRONT || f.kind()==Protocol.Fx.SWEEP)return 3;
        if(label.contains("warn") || label.equals("guardian_fan_ray") || label.equals("guardian_root_rise"))return 2;
        if(f.kind()==Protocol.Fx.DEBRIS || f.kind()==Protocol.Fx.SPAWN)return 0;
        return 1;
    }
    private static boolean moveWorld(ClientLevel next){
        if(visualWorld!=next){clear();visualWorld=next;}
        return next!=null;
    }
    public static void accept(Protocol.Shock f){
        if(!moveWorld(Minecraft.getInstance().level))return;
        if(f.tick()<0){fronts=List.of();return;}
        if(!Double.isFinite(f.x()) || !Double.isFinite(f.y()) || !Double.isFinite(f.z()))return;
        var array=new ArrayList<>(fronts);
        if(array.size()>=3)array.removeFirst();array.add(f);fronts=List.copyOf(array);
    }
    public static void clear(){entries=List.of();crown=null;fronts=List.of();}


    public static void register(){
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
            if(!moveWorld(Minecraft.getInstance().level))return;
            var list=entries;var footfalls=fronts;
            var camera=ctx.levelState().cameraRenderState.pos;
            var pose=new PoseStack();
            double now=ctx.levelState().gameTime+ctx.levelState().worldPartialTicks;
            var scene=crown;
            if(scene!=null && now>=scene.start && now-scene.start<scene.fx.ticks()){
                var f=scene.fx;
                if(f.label().equals("abyss"))
                    ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityCutout(TENDRIL),
                            (matrix,out)->ArenaCrown.draw(matrix,out,f,now-scene.start,camera,false));
                ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityTranslucentEmissive(WHITE),
                        (matrix,out)->ArenaCrown.draw(matrix,out,f,now-scene.start,camera,true));
            }
            if(list.isEmpty()&&footfalls.isEmpty())return;
            if(list.stream().anyMatch(e->EliteGeometry.supported(e.fx.label()) && now-e.start<=e.fx.ticks()))
                ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityTranslucentEmissive(WHITE),(matrix,out)->{
                    for(var e:list){
                        var fx=e.fx;double age=now-e.start;
                        if(age>=0 && age<=fx.ticks() && camera.distanceToSqr(fx.x(),fx.y(),fx.z())<=160*160)
                            RiftEliteMesh.draw(matrix,out,fx,age,camera);
                    }
                });
            ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityTranslucentEmissive(MATERIALS),(matrix,out)->{
                for(var entry:list){
                    var fx=entry.fx;
                    double age=now-entry.start,distance=camera.distanceToSqr(fx.x(),fx.y(),fx.z());
                    if(age<0 || age>fx.ticks() || distance>160*160 || EliteGeometry.supported(fx.label()))continue;
                    int detail=distance<35*35?2:distance<68*68?1:0;
                    RiftSpellGeometry.emit(fx,age,camera,detail,(a,b,c,d,material,color)->
                            textured(matrix,out,a,b,c,d,material,color));
                }
                for(var foot:footfalls){
                    double d=camera.distanceToSqr(foot.x(),foot.y(),foot.z());
                    if(d<96*96)RiftSpellGeometry.trample(foot,now-foot.tick(),camera,d<35*35?2:1,
                            (a,b,c,e,material,color)->textured(matrix,out,a,b,c,e,material,color));
                }
            });
        });
    }
    private static void textured(PoseStack.Pose matrix,VertexConsumer out,Vec3 a,Vec3 b,Vec3 c,Vec3 d,
                                 RiftSpellGeometry.Material material,int color){
        var normal=b.subtract(a).cross(c.subtract(a)).normalize();
        if(normal.lengthSqr()<1e-8)return;
        float u0=.5f/64,u1=63.5f/64;
        int row=material.ordinal()*16;
        float v0=(row+1.5f)/64,v1=(row+14.5f)/64;
        vertex(matrix,out,a,normal,u0,v0,color);vertex(matrix,out,b,normal,u1,v0,color);
        vertex(matrix,out,c,normal,u1,v1,color);vertex(matrix,out,d,normal,u0,v1,color);
    }
    private static void vertex(PoseStack.Pose matrix,VertexConsumer out,Vec3 p,Vec3 normal,float u,float v,int color){
        out.addVertex(matrix,(float)p.x,(float)p.y,(float)p.z).setColor(color).setUv(u,v)
           .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
           .setNormal(matrix,(float)normal.x,(float)normal.y,(float)normal.z);
    }
}
