package me.copimine.client;

import com.mojang.blaze3d.vertex.*;
import java.util.*;
import me.copimine.fabric.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;

final class TowerRenderer extends EntityRenderer<RiftMobs.Tower,TowerRenderer.Frame> {
    static final class Frame extends EntityRenderState {
        int stage;
        float progress;
        boolean collapse;
        final float[] kick=new float[6];
    }
    private record Launch(double x,double z,long tick){}
    private static final Map<Long,List<Launch>> LAUNCHES=new LinkedHashMap<>();
    private static final Identifier STONE=Identifier.fromNamespaceAndPath("copimine","textures/entity/siege_stonework.png");
    private static final int[][] FACES={
        {0,4,6,2,-1,0,0,205},{5,1,3,7,1,0,0,222},{1,0,2,3,0,0,-1,205},
        {4,5,7,6,0,0,1,235},{2,6,7,3,0,1,0,255},{0,1,5,4,0,-1,0,162}};
    TowerRenderer(EntityRendererProvider.Context c){super(c);}
    public Frame createRenderState(){return new Frame();}

    /** One trusted BATTERY launch; no local timer invents an attack. */
    static synchronized void noteLaunch(long towerId,double muzzleX,double muzzleZ,long gameTick){
        if(towerId<=0||!Double.isFinite(muzzleX)||!Double.isFinite(muzzleZ))return;
        LAUNCHES.entrySet().removeIf(x->x.getValue().stream().allMatch(old->old.tick+20<gameTick || old.tick>gameTick));
        if(!LAUNCHES.containsKey(towerId) && LAUNCHES.size()>=24)LAUNCHES.remove(LAUNCHES.keySet().iterator().next());
        var notes=LAUNCHES.computeIfAbsent(towerId,key->new ArrayList<>(6));
        notes.removeIf(event->event.tick+20<gameTick);
        var launch=new Launch(muzzleX,muzzleZ,gameTick);
        if(!notes.contains(launch) && notes.size()<8)notes.add(launch);
    }
    private static synchronized void takeKicks(RiftMobs.Tower actor,Frame f,float partial){
        Arrays.fill(f.kick,0);
        if(f.stage!=3&&f.stage!=4)return;
        var notes=LAUNCHES.get((long)actor.getId());
        if(notes==null)return;
        long tick=actor.level().getGameTime();
        notes.removeIf(evt->evt.tick+20<tick || evt.tick>tick+4);
        for(var evt:notes){
            int joint=TowerPose.muzzle(evt.x-actor.getX(),evt.z-actor.getZ(),f.stage==3);
            f.kick[joint]=Math.max(f.kick[joint],TowerPose.kick(tick-evt.tick+partial));
        }
        if(notes.isEmpty())LAUNCHES.remove((long)actor.getId());
    }
    static synchronized void clearLaunches(){LAUNCHES.clear();}

    @Override protected AABB getBoundingBoxForCulling(RiftMobs.Tower actor,float partial){
        // The large barrel and falling masonry can be visible outside the
        // physical hitbox. Only the render frustum gets this extra envelope.
        var box=super.getBoundingBoxForCulling(actor,partial);
        double extra=(actor.form()==4?2.45:.12)+(actor.collapsing()?(actor.form()==4?2.2:1.35):0);
        return box.inflate(extra,.50,extra);
    }
    @Override public void extractRenderState(RiftMobs.Tower actor,Frame f,float partial){
        super.extractRenderState(actor,f,partial);
        f.stage=actor.form();
        f.collapse=actor.collapsing();
        f.progress=actor.progress(partial);
        takeKicks(actor,f,partial);
    }
    @Override public void submit(Frame f,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
        int stage=f.stage;
        var pieces=TowerMesh.model(stage);
        float progress=f.progress;
        boolean collapse=f.collapse;
        int light=f.lightCoords;
        var kicks=f.kick.clone();
        out.submitCustomGeometry(pose,RenderTypes.entityCutout(STONE),(m,b)->{
            int i=0;
            for(var box:pieces){
                var piece=TowerPose.piece(box,stage,i++,progress,collapse,kicks[box.joint()]);
                float y=piece.y(),h=box.h()*piece.verticalScale();
                if(y+h<=0)continue;
                for(var face:FACES){
                    float w=face[4]==0?box.w():box.d(),v=face[5]==0?h:box.d();
                    for(int j=0;j<4;j++){
                        int mask=face[j],shade=face[7];
                        var uv=TowerPose.uv(box.tile(),w,v,j);
                        b.addVertex(m,piece.x()+((mask&1)==0?-.5f:.5f)*box.w(),
                                Math.max(0,y+((mask&2)==0?0:h)),
                                piece.z()+((mask&4)==0?-.5f:.5f)*box.d())
                            .setColor(0xff000000|shade<<16|shade<<8|shade)
                            .setUv(uv.u(),uv.v()).setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(light).setNormal(m,face[4],face[5],face[6]);
                    }
                }
            }
        });
    }
}
