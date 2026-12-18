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
import net.minecraft.client.renderer.rendertype.RenderType;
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
        @Override public void extractRenderState(RiftMobs.Warden actor,WardenRenderState s,float partial){
            super.extractRenderState(actor,s,partial);
            s.sniffAnimationState.copyFrom(actor.trialThrust);
            s.roarAnimationState.copyFrom(actor.trialSweep);
            s.sonicBoomAnimationState.copyFrom(actor.trialSonic);
            s.attackAnimationState.copyFrom(actor.trialContact);
        }
        public Identifier getTextureLocation(WardenRenderState s){return tex("end_rift_wave7_warden");}
    }
    static final class MarksmanRenderer extends HumanoidMobRenderer<RiftMobs.Marksman,SkeletonRenderState,SkeletonModel<SkeletonRenderState>> {
        MarksmanRenderer(EntityRendererProvider.Context c){
            super(c,new SkeletonModel<>(c.bakeLayer(ModelLayers.SKELETON)),.6f);
            addLayer(new net.minecraft.client.renderer.entity.layers.ItemInHandLayer<>(this));
        }
        public SkeletonRenderState createRenderState(){return new SkeletonRenderState();}
        @Override public void extractRenderState(RiftMobs.Marksman actor,SkeletonRenderState s,float partial){
            super.extractRenderState(actor,s,partial);
            s.isAggressive=actor.isAggressive();
            s.isHoldingBow=actor.getMainHandItem().is(net.minecraft.world.item.Items.BOW);
        }
        @Override protected HumanoidModel.ArmPose getArmPose(RiftMobs.Marksman actor,net.minecraft.world.entity.HumanoidArm arm){
            if(actor.isUsingItem() && actor.getMainArm()==arm)return HumanoidModel.ArmPose.BOW_AND_ARROW;
            return super.getArmPose(actor,arm);
        }
        public Identifier getTextureLocation(SkeletonRenderState s){return tex("end_rift_wave7_marksman");}
    }
    static final class HarbingerRenderer extends HumanoidMobRenderer<RiftMobs.Harbinger,SkeletonRenderState,SkeletonModel<SkeletonRenderState>> {
        HarbingerRenderer(EntityRendererProvider.Context c){
            super(c,new SkeletonModel<>(c.bakeLayer(ModelLayers.SKELETON)),.72f);
            addLayer(new net.minecraft.client.renderer.entity.layers.ItemInHandLayer<>(this));
        }
        public SkeletonRenderState createRenderState(){return new SkeletonRenderState();}
        @Override public void extractRenderState(RiftMobs.Harbinger actor,SkeletonRenderState s,float partial){
            super.extractRenderState(actor,s,partial);
            s.isAggressive=actor.isAggressive();
            s.isHoldingBow=actor.getMainHandItem().is(net.minecraft.world.item.Items.BOW);
        }
        @Override protected HumanoidModel.ArmPose getArmPose(RiftMobs.Harbinger actor,net.minecraft.world.entity.HumanoidArm arm){
            if(actor.isUsingItem() && actor.getMainArm()==arm)return HumanoidModel.ArmPose.BOW_AND_ARROW;
            return super.getArmPose(actor,arm);
        }
        public Identifier getTextureLocation(SkeletonRenderState s){return tex("end_rift_spire_harbinger");}
    }
    static final class ArchmageState extends HumanoidRenderState {
        int spell;
        float age;
        boolean casting;
    }
    static final class ArchmageModel extends HumanoidModel<ArchmageState> {
        ArchmageModel(net.minecraft.client.model.geom.ModelPart root){super(root);}
        @Override public void setupAnim(ArchmageState state){
            super.setupAnim(state);
            if(!state.casting)return;
            float stage=Math.clamp(state.age/9f,0f,1f);
            stage=stage*stage*(3-2*stage);
            float flutter=.065f*(float)Math.sin(state.age*.44f);
            switch(state.spell){
                case RiftMobs.Archmage.FANGS -> {
                    rightArm.xRot-=1.48f*stage;leftArm.xRot-=.75f*stage;
                    rightArm.zRot+=.26f*stage;leftArm.zRot-=.24f*stage;
                }
                case RiftMobs.Archmage.SPEARS -> {
                    rightArm.xRot-=2.22f*stage;leftArm.xRot-=.96f*stage;
                    rightArm.yRot+=.23f*stage;leftArm.yRot-=.15f*stage;
                }
                case RiftMobs.Archmage.STEP -> {
                    rightArm.xRot-=.67f*stage;leftArm.xRot-=.68f*stage;
                    rightArm.yRot-=.65f*stage;leftArm.yRot+=.65f*stage;
                }
                default -> {
                    rightArm.xRot-=1.57f*stage;leftArm.xRot-=1.56f*stage;
                    rightArm.zRot+=.42f*stage;leftArm.zRot-=.42f*stage;
                }
            }
            rightArm.xRot+=flutter*stage;leftArm.xRot-=flutter*stage;
        }
    }
    static final class ArchmageRenderer extends HumanoidMobRenderer<RiftMobs.Archmage,ArchmageState,ArchmageModel> {
        ArchmageRenderer(EntityRendererProvider.Context c){super(c,new ArchmageModel(c.bakeLayer(ModelLayers.PLAYER)),.7f);}
        public ArchmageState createRenderState(){return new ArchmageState();}
        @Override public void extractRenderState(RiftMobs.Archmage actor,ArchmageState s,float partial){
            super.extractRenderState(actor,s,partial);
            s.casting=actor.isAggressive();
            s.spell=actor.visualCast;
            s.age=actor.visualStart>0?actor.tickCount-actor.visualStart+partial:6;
        }
        public Identifier getTextureLocation(ArchmageState s){return tex("end_rift_wave7_archmage");}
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

    static final class FireballRenderer extends EntityRenderer<RiftMobs.Fireball,EntityRenderState> {
        private final Identifier texture=tex("end_event_rift_fireball");
        private final RenderType layer=RenderTypes.entityTranslucentEmissive(texture);
        FireballRenderer(EntityRendererProvider.Context c){super(c);}
        public EntityRenderState createRenderState(){return new EntityRenderState();}
        @Override public void submit(EntityRenderState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            pose.pushPose();pose.scale(1.2f,1.2f,1.2f);
            out.submitCustomGeometry(pose,layer,(m,b)->{
                quad(m,b,-.6f,-.6f,0,.6f,-.6f,0,.6f,.6f,0,-.6f,.6f,0,0,0,1,1,-1);
                quad(m,b,0,-.6f,-.6f,0,-.6f,.6f,0,.6f,.6f,0,.6f,-.6f,0,0,1,1,-1);
                quad(m,b,-.6f,0,-.6f,.6f,0,-.6f,.6f,0,.6f,-.6f,0,.6f,0,0,1,1,-1);
                quad(m,b,-.6f,.6f,0,.6f,.6f,0,.6f,-.6f,0,-.6f,-.6f,0,0,0,1,1,-1);
                quad(m,b,0,.6f,-.6f,0,.6f,.6f,0,-.6f,.6f,0,-.6f,-.6f,0,0,1,1,-1);
            });
            pose.popPose();
        }
        private static void quad(PoseStack.Pose m,com.mojang.blaze3d.vertex.VertexConsumer b,
                                 float x0,float y0,float z0,float x1,float y1,float z1,
                                 float x2,float y2,float z2,float x3,float y3,float z3,
                                 float u0,float v0,float u1,float v1,int color){
            v(m,b,x0,y0,z0,u0,v0);v(m,b,x1,y1,z1,u1,v0);v(m,b,x2,y2,z2,u1,v1);v(m,b,x3,y3,z3,u0,v1);
        }
        private static void v(PoseStack.Pose m,com.mojang.blaze3d.vertex.VertexConsumer b,
                              float x,float y,float z,float u,float v){
            b.addVertex(m,x,y,z).setColor(-1).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(0xF000F0).setNormal(m,0,1,0);
        }
    }
}