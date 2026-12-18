package me.copimine.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegeVisualFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import static me.copimine.endevent.domain.RamMovingEarthquakePolicy.*;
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
    private record FaultExposure(long sampleTick,int segments,boolean[] clear){}
    private static final HashMap<Protocol.Shock,FaultExposure> exposure=new HashMap<>();
    private static final Identifier TENDRIL=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/end_rift_tentacle_hd.png");
    private static final Identifier WHITE=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png");
    private static final Identifier MATERIALS=Identifier.fromNamespaceAndPath("copimine","textures/effect/spell_materials.png");
    private static final Identifier SIEGE_MATERIALS=Identifier.fromNamespaceAndPath("copimine","textures/effect/siege_spell_materials.png");

    public static void accept(Protocol.Fx fx){
        var level=Minecraft.getInstance().level;
        if(!moveWorld(level))return;
        long now=level.getGameTime();
        if(fx.kind()==Protocol.Fx.CROWN){crown=fx.ticks()==0?null:new Entry(fx,now);return;}
        var next=new ArrayList<>(entries);
        next.removeIf(e->now-e.start>e.fx.ticks());
        if(fx.ticks()==0 && (fx.label().equals(SiegeVisualFrame.CLEAR_CHARGE)||fx.label().equals(SiegeVisualFrame.CLEAR_ALL))){
            boolean all=fx.label().equals(SiegeVisualFrame.CLEAR_ALL);
            next.removeIf(e->all?SiegeSpellMesh.owns(e.fx):e.fx.label().equals(SiegeVisualFrame.CHARGE));
            if(all){fronts=List.of();exposure.clear();TowerRenderer.clearLaunches();}
            entries=List.copyOf(next);return;
        }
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
        if(fx.kind()==Protocol.Fx.BATTERY){
            long tower=SiegeFxIds.tower(fx.label());
            if(tower>0 && SiegeMunitionRenderer.battery(fx,Vec3.ZERO)!=null)
                TowerRenderer.noteLaunch(tower,fx.x(),fx.z(),now);
        }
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
        if(label.contains("warn") || f.kind()==Protocol.Fx.BATTERY || label.equals("guardian_fan_ray")
                || label.equals("guardian_root_rise") || label.equals(SiegeVisualFrame.HORN_PREP)
                || label.equals(SiegeVisualFrame.ORDNANCE_IMPACT))return 2;
        if(f.kind()==Protocol.Fx.DEBRIS || f.kind()==Protocol.Fx.SPAWN)return 0;
        return 1;
    }
    private static boolean moveWorld(ClientLevel next){
        if(visualWorld!=next){clear();visualWorld=next;}
        return next!=null;
    }
    public static void accept(Protocol.Shock f){
        if(!moveWorld(Minecraft.getInstance().level))return;
        if(f.tick()<0){fronts=List.of();exposure.clear();return;}
        if(!Double.isFinite(f.x()) || !Double.isFinite(f.y()) || !Double.isFinite(f.z()))return;
        var array=new ArrayList<>(fronts);
        if(array.size()>=3)exposure.remove(array.removeFirst());array.add(f);fronts=List.copyOf(array);
    }
    public static void clear(){
        entries=List.of();crown=null;fronts=List.of();exposure.clear();TowerRenderer.clearLaunches();
    }


    public static void register(){
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
            var level=Minecraft.getInstance().level;
            if(!moveWorld(level))return;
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
            if(list.stream().anyMatch(e->liveBattery(e,now,camera))){
                ctx.submitNodeCollector().submitCustomGeometry(pose,
                        RenderTypes.entityCutoutCull(SiegeMunitionRenderer.ATLAS),
                        (matrix,out)->drawBattery(list,matrix,out,now,camera,false));
                ctx.submitNodeCollector().submitCustomGeometry(pose,
                        RenderTypes.entityTranslucentEmissive(SiegeMunitionRenderer.ATLAS),
                        (matrix,out)->drawBattery(list,matrix,out,now,camera,true));
            }
            if(list.stream().anyMatch(e->EliteGeometry.supported(e.fx.label()) && now-e.start<=e.fx.ticks()))
                ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityTranslucentEmissive(WHITE),(matrix,out)->{
                    for(var e:list){
                        var fx=e.fx;double age=now-e.start;
                        if(age>=0 && age<=fx.ticks() && camera.distanceToSqr(fx.x(),fx.y(),fx.z())<=160*160)
                            RiftEliteMesh.draw(matrix,out,fx,age,camera);
                    }
                });
            if(list.stream().anyMatch(e->!SiegeSpellMesh.owns(e.fx) && !EliteGeometry.supported(e.fx.label()) && visible(e,now,camera)))
                ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityTranslucentEmissive(MATERIALS),(matrix,out)->{
                    for(var entry:list){
                        var fx=entry.fx;
                        if(!visible(entry,now,camera)||EliteGeometry.supported(fx.label())||SiegeSpellMesh.owns(fx))continue;
                        render(matrix,out,fx,now-entry.start,camera);
                    }
                });
            if(list.stream().anyMatch(e->SiegeSpellMesh.owns(e.fx) && visible(e,now,camera))
                    || footfalls.stream().anyMatch(f->liveFoot(f,now,camera))){
                var masks=new HashMap<Protocol.Shock,FaultExposure>();
                for(var foot:footfalls)if(liveFoot(foot,now,camera)){
                    int n=camera.distanceToSqr(foot.x(),foot.y(),foot.z())<=35*35?44:32;
                    masks.put(foot,faultExposure(level,foot,now,n));
                }
                ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityTranslucentEmissive(SIEGE_MATERIALS),(matrix,out)->{
                    for(var entry:list)if(visible(entry,now,camera)&&SiegeSpellMesh.owns(entry.fx))
                        render(matrix,out,entry.fx,now-entry.start,camera);
                    for(var f:footfalls){
                        var mask=masks.get(f);
                        if(mask!=null)SiegeSpellMesh.fault(f,now-f.tick(),camera,mask.segments,mask.clear,
                                (i,j,k,l,m,color)->textured(matrix,out,i,j,k,l,m,color));
                    }
                });
            }
        });
    }
    private static boolean visible(Entry entry,double now,Vec3 camera){
        var f=entry.fx;double age=now-entry.start;
        return age>=0 && age<=f.ticks() && camera.distanceToSqr(f.x(),f.y(),f.z())<=160*160;
    }
    private static boolean liveBattery(Entry entry,double now,Vec3 camera){
        return entry.fx.kind()==Protocol.Fx.BATTERY && visible(entry,now,camera);
    }
    private static void drawBattery(List<Entry> shots,PoseStack.Pose matrix,VertexConsumer out,
                                    double now,Vec3 camera,boolean trail){
        for(var entry:shots)if(liveBattery(entry,now,camera))
            SiegeMunitionRenderer.drawBattery(matrix,out,entry.fx,now-entry.start,camera,detail(entry.fx,camera),trail);
    }
    private static int detail(Protocol.Fx fx,Vec3 camera){
        double d=camera.distanceToSqr(fx.x(),fx.y(),fx.z());return d<35*35?2:d<68*68?1:0;
    }
    private static void render(PoseStack.Pose matrix,VertexConsumer out,Protocol.Fx fx,double age,Vec3 camera){
        RiftSpellGeometry.emit(fx,age,camera,detail(fx,camera),(a,b,c,d,material,color)->
                textured(matrix,out,a,b,c,d,material,color));
    }
    private static boolean liveFoot(Protocol.Shock f,double now,Vec3 camera){
        double age=now-f.tick();return age>=0 && age<BEAT_FRONT_TICKS && camera.distanceToSqr(f.x(),f.y(),f.z())<=96*96;
    }
    private static FaultExposure faultExposure(ClientLevel level,Protocol.Shock f,double now,int segments){
        long sample=(long)Math.floor(now);
        var old=exposure.get(f);
        if(old!=null && old.segments==segments && old.sampleTick==sample)return old;
        var origin=new Vec3(f.x(),f.y()+.14,f.z());
        // Sample only the current attacking edge, once per level tick and with
        // at most 3 * 44 world clips. A solid wall masks the front as on server.
        double r=frontRadius(Math.clamp((int)(sample-f.tick()+1),1,BEAT_FRONT_TICKS));
        boolean[] clear=new boolean[segments];
        for(int i=0;i<segments;i++){
            double a=2*Math.PI*i/segments;
            var to=new Vec3(f.x()+Math.cos(a)*r,f.y()+.24,f.z()+Math.sin(a)*r);
            clear[i]=level.hasChunkAt(BlockPos.containing(to)) && level.clip(new ClipContext(origin,to,
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty())).getType()==HitResult.Type.MISS;
        }
        var result=new FaultExposure(sample,segments,clear);exposure.put(f,result);return result;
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
