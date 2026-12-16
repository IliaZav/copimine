package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.monster.enderman.EndermanModel;
import net.minecraft.client.model.monster.phantom.PhantomModel;
import net.minecraft.client.model.monster.skeleton.SkeletonModel;
import net.minecraft.client.model.monster.warden.WardenModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.*;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/** Native renderers for every registered Rift actor and construction. */
public final class RiftRenderers {
    static Identifier tex(String name){return Identifier.fromNamespaceAndPath("copimineclient","textures/entity/"+name+".png");}

    static final class CarrierRenderer extends MobRenderer<RiftMobs.Carrier,EndermanRenderState,EndermanModel<EndermanRenderState>> {
        CarrierRenderer(EntityRendererProvider.Context c){super(c,new EndermanModel<>(c.bakeLayer(ModelLayers.ENDERMAN)),1);}
        public EndermanRenderState createRenderState(){return new EndermanRenderState();}
        public Identifier getTextureLocation(EndermanRenderState s){return tex("end_rift_enderman");}
    }
    static final class EndermanRiftRenderer extends MobRenderer<RiftMobs.Riftling,EndermanRenderState,EndermanModel<EndermanRenderState>> {
        EndermanRiftRenderer(EntityRendererProvider.Context c){super(c,new EndermanModel<>(c.bakeLayer(ModelLayers.ENDERMAN)),.8f);}
        public EndermanRenderState createRenderState(){return new EndermanRenderState();}
        public Identifier getTextureLocation(EndermanRenderState s){return tex("end_rift_enderman");}
    }
    static final class SpiderRiftRenderer extends MobRenderer<RiftMobs.Riftling,LivingEntityRenderState,net.minecraft.client.model.monster.spider.SpiderModel> {
        SpiderRiftRenderer(EntityRendererProvider.Context c){super(c,new net.minecraft.client.model.monster.spider.SpiderModel(c.bakeLayer(ModelLayers.SPIDER)),.7f);}
        public LivingEntityRenderState createRenderState(){return new LivingEntityRenderState();}
        public Identifier getTextureLocation(LivingEntityRenderState s){return tex("end_rift_spider");}
    }
    static final class SkeletonRiftRenderer extends MobRenderer<RiftMobs.Riftling,SkeletonRenderState,SkeletonModel<SkeletonRenderState>> {
        SkeletonRiftRenderer(EntityRendererProvider.Context c){super(c,new SkeletonModel<>(c.bakeLayer(ModelLayers.SKELETON)),.6f);}
        public SkeletonRenderState createRenderState(){return new SkeletonRenderState();}
        public Identifier getTextureLocation(SkeletonRenderState s){return tex("end_rift_skeleton");}
    }
    static final class WardenRiftRenderer extends MobRenderer<RiftMobs.Warden,WardenRenderState,WardenModel> {
        WardenRiftRenderer(EntityRendererProvider.Context c){super(c,new WardenModel(c.bakeLayer(ModelLayers.WARDEN)),1.6f);}
        public WardenRenderState createRenderState(){return new WardenRenderState();}
        public Identifier getTextureLocation(WardenRenderState s){return tex("end_rift_wave7_warden");}
    }
    static final class MarksmanRenderer extends MobRenderer<RiftMobs.Marksman,SkeletonRenderState,SkeletonModel<SkeletonRenderState>> {
        MarksmanRenderer(EntityRendererProvider.Context c){super(c,new SkeletonModel<>(c.bakeLayer(ModelLayers.SKELETON)),.6f);}
        public SkeletonRenderState createRenderState(){return new SkeletonRenderState();}
        public Identifier getTextureLocation(SkeletonRenderState s){return tex("end_rift_wave7_marksman");}
    }
    static final class HarbingerRenderer extends MobRenderer<RiftMobs.Harbinger,SkeletonRenderState,SkeletonModel<SkeletonRenderState>> {
        HarbingerRenderer(EntityRendererProvider.Context c){super(c,new SkeletonModel<>(c.bakeLayer(ModelLayers.SKELETON)),2f);}
        public SkeletonRenderState createRenderState(){return new SkeletonRenderState();}
        public Identifier getTextureLocation(SkeletonRenderState s){return tex("end_rift_spire_harbinger");}
    }
    static final class ArchmageRenderer extends MobRenderer<RiftMobs.Archmage,HumanoidRenderState,HumanoidModel<HumanoidRenderState>> {
        ArchmageRenderer(EntityRendererProvider.Context c){super(c,new HumanoidModel<>(c.bakeLayer(ModelLayers.PLAYER)),.7f);}
        public HumanoidRenderState createRenderState(){return new HumanoidRenderState();}
        public Identifier getTextureLocation(HumanoidRenderState s){return tex("end_rift_wave7_archmage");}
    }
    static final class ShadeRenderer extends MobRenderer<RiftMobs.Shade,EndermanRenderState,EndermanModel<EndermanRenderState>> {
        ShadeRenderer(EntityRendererProvider.Context c){super(c,new EndermanModel<>(c.bakeLayer(ModelLayers.ENDERMAN)),.7f);}
        public EndermanRenderState createRenderState(){return new EndermanRenderState();}
        public Identifier getTextureLocation(EndermanRenderState s){return tex("end_rift_user_enderman");}
    }
    static final class StatueState extends HumanoidRenderState { Identifier skin; }
    static final class StatueRenderer extends HumanoidMobRenderer<RiftMobs.Statue,StatueState,HumanoidModel<StatueState>> {
        StatueRenderer(EntityRendererProvider.Context c){super(c,new HumanoidModel<>(c.bakeLayer(ModelLayers.PLAYER)),.6f);}
        public StatueState createRenderState(){return new StatueState();}
        @Override public void extractRenderState(RiftMobs.Statue actor,StatueState s,float partial){
            super.extractRenderState(actor,s,partial);
            s.skin=actor.level().getEntity(actor.form()) instanceof net.minecraft.client.player.AbstractClientPlayer owner
                    ? owner.getSkin().body().texturePath() : null;
        }
        public Identifier getTextureLocation(StatueState s){
            return s.skin==null?net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin().body().texturePath():s.skin;
        }
    }

    static final class StructureRenderer extends EntityRenderer<RiftMobs.Structure,EntityRenderState> {
        private final String texture;
        private final float width,height,depth;
        StructureRenderer(EntityRendererProvider.Context c,String texture){this(c,texture,3,4,3);}
        StructureRenderer(EntityRendererProvider.Context c,String texture,float width,float height,float depth){
            super(c);this.texture=texture;this.width=width;this.height=height;this.depth=depth;
        }
        public EntityRenderState createRenderState(){return new EntityRenderState();}
        @Override public void submit(EntityRenderState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            var layer=RenderTypes.entityCutout(tex(texture));
            pose.pushPose();
            pose.translate(0,0,0);
            out.submitCustomGeometry(pose,layer,(m,b)->box(m,b,-width/2,0,-depth/2,width,height,depth));
            pose.popPose();
        }
        private static void box(PoseStack.Pose m,com.mojang.blaze3d.vertex.VertexConsumer b,
                                float x0,float y0,float z0,float w,float h,float d){
            float x1=x0+w,y1=y0+h,z1=z0+d;
            q(m,b,x0,y0,z0,x1,y0,z0,x1,y1,z0,x0,y1,z0);
            q(m,b,x1,y0,z1,x0,y0,z1,x0,y1,z1,x1,y1,z1);
            q(m,b,x0,y0,z1,x0,y0,z0,x0,y1,z0,x0,y1,z1);
            q(m,b,x1,y0,z0,x1,y0,z1,x1,y1,z1,x1,y1,z0);
            q(m,b,x0,y1,z0,x1,y1,z0,x1,y1,z1,x0,y1,z1);
            q(m,b,x0,y0,z1,x1,y0,z1,x1,y0,z0,x0,y0,z0);
        }
        private static void q(PoseStack.Pose m,com.mojang.blaze3d.vertex.VertexConsumer b,
                              float x0,float y0,float z0,float x1,float y1,float z1,
                              float x2,float y2,float z2,float x3,float y3,float z3){
            v(m,b,x0,y0,z0,0,0);v(m,b,x1,y1,z1,1,0);v(m,b,x2,y2,z2,1,1);v(m,b,x3,y3,z3,0,1);
        }
        private static void v(PoseStack.Pose m,com.mojang.blaze3d.vertex.VertexConsumer b,float x,float y,float z,float u,float v){
            b.addVertex(m,x,y,z).setColor(-1).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(0xF000F0).setNormal(m,0,1,0);
        }
    }

    static final class FireballRenderer extends EntityRenderer<RiftMobs.Fireball,EntityRenderState> {
        private final Identifier texture=tex("end_event_rift_fireball");
        FireballRenderer(EntityRendererProvider.Context c){super(c);}
        public EntityRenderState createRenderState(){return new EntityRenderState();}
        @Override public void submit(EntityRenderState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            var layer=RenderTypes.entityTranslucentEmissive(texture);
            pose.pushPose();pose.scale(1.2f,1.2f,1.2f);
            out.submitCustomGeometry(pose,layer,(m,b)->{
                b.addVertex(m,-.6f,-.6f,0).setColor(0xFFFFFFFF).setUv(0,0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(m,0,0,1);
                b.addVertex(m,.6f,-.6f,0).setColor(0xFFFFFFFF).setUv(1,0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(m,0,0,1);
                b.addVertex(m,.6f,.6f,0).setColor(0xFFFFFFFF).setUv(1,1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(m,0,0,1);
                b.addVertex(m,-.6f,.6f,0).setColor(0xFFFFFFFF).setUv(0,1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(m,0,0,1);
            });
            pose.popPose();
        }
    }

    /** Tentacles are authored as a curved ribbon, not a flat decal. */
    static final class TentacleRenderer extends EntityRenderer<RiftMobs.Tentacle,EntityRenderState> {
        private final Identifier texture=tex("end_rift_tentacle_hd");
        TentacleRenderer(EntityRendererProvider.Context c){super(c);}
        public EntityRenderState createRenderState(){return new EntityRenderState();}
        @Override public void submit(EntityRenderState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            var layer=RenderTypes.entityCutout(texture);
            out.submitCustomGeometry(pose,layer,(m,b)->{
                int n=14;
                for(int i=0;i<n;i++){
                    float y0=i*1.1f,y1=(i+1)*1.1f;
                    float r0=.9f*(1-i/(float)n*.55f),r1=.9f*(1-(i+1)/(float)n*.55f);
                    float wob= (float)Math.sin(i*.8)*.25f;
                    v(m,b,-r0,y0,wob,0,0);v(m,b,r0,y0,wob,1,0);v(m,b,r1,y1,wob,1,1);v(m,b,-r1,y1,wob,0,1);
                    v(m,b,0,y0,-r0,0,0);v(m,b,0,y0,r0,1,0);v(m,b,0,y1,r1,1,1);v(m,b,0,y1,-r1,0,1);
                }
            });
        }
        private static void v(PoseStack.Pose m,com.mojang.blaze3d.vertex.VertexConsumer b,float x,float y,float z,float u,float v){
            b.addVertex(m,x,y,z).setColor(-1).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(0xF000F0).setNormal(m,0,1,0);
        }
    }
}