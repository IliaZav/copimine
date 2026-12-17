package me.copimine.client;

import com.mojang.blaze3d.vertex.*;
import me.copimine.fabric.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

final class TowerRenderer extends EntityRenderer<RiftMobs.Tower,TowerRenderer.Frame> {
    static final class Frame extends EntityRenderState {
        int stage;
        float progress;
        boolean collapse;
    }
    private static final Identifier STONE=Identifier.fromNamespaceAndPath("copimine","textures/citadel.png");
    private static final int[][] FACES={
        {0,4,6,2,-1,0,0},{5,1,3,7,1,0,0},{1,0,2,3,0,0,-1},
        {4,5,7,6,0,0,1},{2,6,7,3,0,1,0},{0,1,5,4,0,-1,0}};
    TowerRenderer(EntityRendererProvider.Context c){super(c);}
    public Frame createRenderState(){return new Frame();}
    public void extractRenderState(RiftMobs.Tower actor,Frame f,float partial){
        super.extractRenderState(actor,f,partial);
        f.stage=actor.form();
        f.collapse=actor.collapsing();
        f.progress=actor.progress(partial);
    }
    public void submit(Frame f,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera) {
        var pieces=TowerMesh.model(f.stage);
        float progress=f.progress;
        boolean collapse=f.collapse;
        int light=f.lightCoords;
        float height=f.stage==7?3:f.stage>=4?17:11;
        out.submitCustomGeometry(pose,RenderTypes.entityCutout(STONE),(m,b)->{
            int i=0;
            for(var box:pieces){
                float phase=(i++*37%29)/29f;
                float age=Math.clamp((progress-.22f*phase)/.78f,0f,1f);
                float y=collapse?box.y()-(box.y()+box.h())*age*age:
                        box.y()-height*(1-age)*(1-age);
                if(y+box.h()<=0)continue;
                float drift=collapse?age*age*.45f:0;
                float cx=box.x()*(1+drift),cz=box.z()*(1+drift);
                for(var face:FACES)for(int j=0;j<4;j++){
                    int mask=face[j];
                    float u=(box.tile()+((j==1||j==2)?.985f:.015f))*.25f;
                    b.addVertex(m,cx+((mask&1)==0?-.5f:.5f)*box.w(),
                            Math.max(0,y+((mask&2)==0?0:box.h())),
                            cz+((mask&4)==0?-.5f:.5f)*box.d())
                        .setColor(-1).setUv(u,j<2?.985f:.015f).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(box.tile()==3?0xf000f0:light).setNormal(m,face[4],face[5],face[6]);
                }
            }
        });
    }
}
