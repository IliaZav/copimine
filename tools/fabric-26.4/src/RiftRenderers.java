package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.WeakHashMap;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.GuardianDirector;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Native renderers for every registered Rift actor and construction. */
public final class RiftRenderers {
    static Identifier tex(String name){return Identifier.fromNamespaceAndPath("copimineclient","textures/entity/"+name+".png");}

    static final class CarrierRenderer extends MobRenderer<RiftMobs.Carrier,EndermanRenderState,EndermanModel<EndermanRenderState>> {
        CarrierRenderer(EntityRendererProvider.Context c){super(c,new EndermanModel<>(c.bakeLayer(ModelLayers.ENDERMAN)),1);}
        public EndermanRenderState createRenderState(){return new EndermanRenderState();}
        public Identifier getTextureLocation(EndermanRenderState s){return tex("end_rift_enderman");}
    }
    static final class SiegeEndermanState extends EndermanRenderState { boolean siege; }
    static final class SiegeSkeletonState extends SkeletonRenderState { boolean siege; }
    static final class SiegeSpiderState extends LivingEntityRenderState { boolean siege; }
    static final class EndermanRiftRenderer extends MobRenderer<RiftMobs.Riftling,SiegeEndermanState,EndermanModel<SiegeEndermanState>> {
        EndermanRiftRenderer(EntityRendererProvider.Context c){super(c,new EndermanModel<>(c.bakeLayer(ModelLayers.ENDERMAN)),.8f);}
        public SiegeEndermanState createRenderState(){return new SiegeEndermanState();}
        @Override public void extractRenderState(RiftMobs.Riftling actor,SiegeEndermanState s,float partial){
            super.extractRenderState(actor,s,partial);s.siege=actor.role()==6;
        }
        public Identifier getTextureLocation(SiegeEndermanState s){return tex(s.siege?"siege_garrison_blade":"end_rift_enderman");}
    }
    static final class SpiderRiftRenderer extends MobRenderer<RiftMobs.Riftling,LivingEntityRenderState,net.minecraft.client.model.monster.spider.SpiderModel> {
        SpiderRiftRenderer(EntityRendererProvider.Context c){super(c,new net.minecraft.client.model.monster.spider.SpiderModel(c.bakeLayer(ModelLayers.SPIDER)),.7f);}
        public LivingEntityRenderState createRenderState(){return new SiegeSpiderState();}
        @Override public void extractRenderState(RiftMobs.Riftling actor,LivingEntityRenderState s,float partial){
            super.extractRenderState(actor,s,partial);((SiegeSpiderState)s).siege=actor.role()==6;
        }
        public Identifier getTextureLocation(LivingEntityRenderState s){return tex(s instanceof SiegeSpiderState f && f.siege?"siege_garrison_spider":"end_rift_spider");}
    }
    static final class SkeletonRiftRenderer extends MobRenderer<RiftMobs.Riftling,SiegeSkeletonState,SkeletonModel<SiegeSkeletonState>> {
        SkeletonRiftRenderer(EntityRendererProvider.Context c){super(c,new SkeletonModel<>(c.bakeLayer(ModelLayers.SKELETON)),.6f);}
        public SiegeSkeletonState createRenderState(){return new SiegeSkeletonState();}
        @Override public void extractRenderState(RiftMobs.Riftling actor,SiegeSkeletonState s,float partial){
            super.extractRenderState(actor,s,partial);s.siege=actor.role()==6;
        }
        public Identifier getTextureLocation(SiegeSkeletonState s){return tex(s.siege?"siege_garrison_bow":"end_rift_skeleton");}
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
        public Identifier getTextureLocation(SkeletonRenderState s){return tex("siege_garrison_spire");}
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

    static final class FireballState extends EntityRenderState {
        RiftProjectileMesh.Kind kind;
        RiftProjectileMesh.Basis basis;
    }
    static final class FireballRenderer extends EntityRenderer<RiftMobs.Fireball,FireballState> {
        // This neutral mask is already built into the Fabric JAR. Every visible
        // color and silhouette comes from the tessellation, not a legacy card.
        private static final Identifier MASK=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png");
        private static final RenderType BODY=RenderTypes.entityCutoutCull(MASK);
        private static final RenderType TRAIL=RenderTypes.entityTranslucentEmissive(MASK);
        private static final class History {
            RiftProjectileMesh.Kind kind;
            RiftProjectileMesh.Basis basis;
        }
        private final WeakHashMap<RiftMobs.Fireball,History> histories=new WeakHashMap<>();
        FireballRenderer(EntityRendererProvider.Context c){super(c);}
        public FireballState createRenderState(){return new FireballState();}
        @Override public void extractRenderState(RiftMobs.Fireball actor,FireballState s,float partial){
            super.extractRenderState(actor,s,partial);
            var history=histories.computeIfAbsent(actor,key->new History());
            var received=point(actor.getDeltaMovement());
            var moved=point(actor.position().subtract(actor.oldPosition()));
            var owner=actor.owner()>0?actor.level().getEntity(actor.owner()):null;
            RiftProjectileMesh.Kind hint=null;
            if(owner instanceof RiftMobs.Guardian guardian){
                if(guardian.cast()==GuardianDirector.Skill.CHEST.id)hint=RiftProjectileMesh.Kind.CHEST;
                else if(guardian.cast()==GuardianDirector.Skill.FAN.id)hint=RiftProjectileMesh.Kind.FAN;
            }
            s.kind=RiftProjectileMesh.identify(actor.owner(),actor.target(),received,moved,hint,history.kind);
            var reflection=s.kind==RiftProjectileMesh.Kind.REFLECTED && owner instanceof RiftMobs.Obelisk
                    ? point(owner.position().add(0,2,0).subtract(actor.position())):null;
            s.basis=RiftProjectileMesh.basis(received,moved,reflection,history.basis);
            if(s.kind!=null)history.kind=s.kind;
            if(s.basis!=null)history.basis=s.basis;
        }
        @Override protected AABB getBoundingBoxForCulling(RiftMobs.Fireball actor,float partial){
            // Visual tail outside the physics box is culled only after it leaves view.
            return super.getBoundingBoxForCulling(actor,partial).inflate(1.58);
        }
        @Override public void submit(FireballState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            final var style=s.kind;
            final var basis=s.basis;
            if(style==null || basis==null || s.isInvisible)return;
            final double pulse=Float.isFinite(s.ageInTicks)?1+.075*Math.sin(s.ageInTicks*.56):1;
            // Capture immutable inputs: custom geometry is drawn after extraction.
            out.submitCustomGeometry(pose,BODY,(matrix,vertices)->emit(matrix,vertices,style.hull,basis,pulse,false));
            out.submitCustomGeometry(pose,TRAIL,(matrix,vertices)->emit(matrix,vertices,style.trail,basis,pulse,true));
        }
        private static RiftProjectileMesh.Point point(Vec3 v){
            return new RiftProjectileMesh.Point(v.x,v.y,v.z);
        }
        private static void emit(PoseStack.Pose matrix,VertexConsumer out,RiftProjectileMesh.Mesh mesh,
                                 RiftProjectileMesh.Basis basis,double pulse,boolean translucent){
            for(var face:mesh.faces()){
                var n=basis.transform(face.normal());
                double tone=translucent?.79+face.tone()*.21:face.tone();
                vertex(matrix,out,mesh.vertices().get(face.a()),basis,n,tone,pulse,0,0);
                vertex(matrix,out,mesh.vertices().get(face.b()),basis,n,tone,pulse,1,0);
                vertex(matrix,out,mesh.vertices().get(face.c()),basis,n,tone,pulse,1,1);
                vertex(matrix,out,mesh.vertices().get(face.d()),basis,n,tone,pulse,0,1);
            }
        }
        private static void vertex(PoseStack.Pose matrix,VertexConsumer out,RiftProjectileMesh.Vertex source,
                                   RiftProjectileMesh.Basis basis,RiftProjectileMesh.Point n,
                                   double tone,double pulse,float u,float v){
            var p=basis.transform(source.point());
            out.addVertex(matrix,(float)p.x(),(float)p.y(),(float)p.z())
                    .setColor(RiftProjectileMesh.light(source.argb(),tone,pulse))
                    .setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
                    .setNormal(matrix,(float)n.x(),(float)n.y(),(float)n.z());
        }
    }
}
