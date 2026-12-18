package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import me.copimine.fabric.RiftMobs;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.monster.ravager.RavagerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.*;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

public final class NativeRenderers {
    public static void register() {
        bind(RiftMobs.TOWER,TowerRenderer::new);
        bind(RiftMobs.BASTION,TowerRenderer::new);
        bind(RiftMobs.RAM,RamRenderer::new);
        bind(RiftMobs.ECHO,EchoRenderer::new);
        bind(RiftMobs.GUARDIAN,GuardianRenderer::new);
        bind(RiftMobs.CARRIER,RiftRenderers.CarrierRenderer::new);
        bind(RiftMobs.RIFT_ENDER,RiftRenderers.EndermanRiftRenderer::new);
        bind(RiftMobs.RIFT_SPIDER,RiftRenderers.SpiderRiftRenderer::new);
        bind(RiftMobs.RIFT_SKELETON,RiftRenderers.SkeletonRiftRenderer::new);
        bind(RiftMobs.WARDEN,RiftRenderers.WardenRiftRenderer::new);
        bind(RiftMobs.MARKSMAN,RiftRenderers.MarksmanRenderer::new);
        bind(RiftMobs.ARCHMAGE,RiftRenderers.ArchmageRenderer::new);
        bind(RiftMobs.HARBINGER,RiftRenderers.HarbingerRenderer::new);
        bind(RiftMobs.SHADE,RiftRenderers.ShadeRenderer::new);
        bind(RiftMobs.STATUE,RiftRenderers.StatueRenderer::new);
        bind(RiftMobs.PORTAL,RiftStructures.PortalRenderer::new);
        bind(RiftMobs.OBELISK,RiftStructures.ObeliskRenderer::new);
        bind(RiftMobs.SEAL,RiftStructures.SealRenderer::new);
        bind(RiftMobs.CORE,RiftStructures.CoreRenderer::new);
        bind(RiftMobs.TENTACLE,RiftStructures.TentacleRenderer::new);
        bind(RiftMobs.FIREBALL,RiftRenderers.FireballRenderer::new);
    }
    private static <T extends Entity> void bind(EntityType<T> type,EntityRendererProvider<T> factory) {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,EntityType.getKey(type),factory);
    }
    static Identifier skin(String id) {
        return Identifier.fromNamespaceAndPath("copimineclient","textures/entity/"+id+".png");
    }
    static final class RamRenderer extends MobRenderer<RiftMobs.Ram,RavagerRenderState,RavagerModel> {
        private static final Identifier[] FORGE=java.util.stream.IntStream.rangeClosed(0,7)
                .mapToObj(i->skin("siege_ram_"+i)).toArray(Identifier[]::new);
        RamRenderer(EntityRendererProvider.Context c) {
            super(c,new SiegeModel(),1);
        }
        public RavagerRenderState createRenderState(){return new SiegeModel.Frame();}
        @Override public void extractRenderState(RiftMobs.Ram actor,RavagerRenderState state,float partial) {
            super.extractRenderState(actor,state,partial);
            var frame=(SiegeModel.Frame)state;
            frame.plates=actor.role()==6?7-actor.armour():0;
            frame.motion=actor.mode();
            frame.beats=actor.beats();
            frame.elapsed=actor.stompTime(partial);
        }
        public Identifier getTextureLocation(RavagerRenderState s){
            return FORGE[s instanceof SiegeModel.Frame f?Math.clamp(f.plates,0,7):0];
        }
    }
    static class EchoState extends HumanoidRenderState {
        Identifier skin;
        boolean slim;
    }
    static final class EchoModel extends HumanoidModel<EchoState> {
        EchoModel(net.minecraft.client.model.geom.ModelPart part){super(part);}
        @Override public void setupAnim(EchoState s){
            super.setupAnim(s);
            float arm=s.slim?.72f:1f;
            rightArm.xScale=arm;leftArm.xScale=arm;
        }
    }
    static final class EchoRenderer extends HumanoidMobRenderer<RiftMobs.Echo,EchoState,EchoModel> {
        EchoRenderer(EntityRendererProvider.Context c) {
            super(c,new EchoModel(c.bakeLayer(ModelLayers.PLAYER)),.5f);
            var armor=ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR,c.getModelSet(),HumanoidModel<EchoState>::new);
            addLayer(new net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer<>(this,armor,c.getEquipmentRenderer()));
            addLayer(new net.minecraft.client.renderer.entity.layers.ItemInHandLayer<>(this));
            addLayer(new net.minecraft.client.renderer.entity.layers.RenderLayer<EchoState,EchoModel>(this) {
                final net.minecraft.client.renderer.rendertype.RenderType eyes=RenderTypes.eyes(
                        Identifier.fromNamespaceAndPath("copimine","textures/entity/end_event_echo_eyes.png"));
                public void submit(PoseStack stack,SubmitNodeCollector out,int light,EchoState s,float yaw,float pitch) {
                    out.submitModel(getParentModel(),s,stack,eyes,0xf000f0,OverlayTexture.NO_OVERLAY,0xffb27cff);
                }
            });
        }
        public EchoState createRenderState(){return new EchoState();}
        public void extractRenderState(RiftMobs.Echo actor,EchoState s,float partial) {
            super.extractRenderState(actor,s,partial);
            var p=actor.level().getEntity(actor.form()) instanceof net.minecraft.client.player.AbstractClientPlayer owner ? owner : null;
            s.skin=(p==null ? net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin() : p.getSkin()).body().texturePath();
            s.slim=p!=null&&p.getSkin().model()==net.minecraft.world.entity.player.PlayerModelType.SLIM;
        }
        @Override protected HumanoidModel.ArmPose getArmPose(RiftMobs.Echo actor,net.minecraft.world.entity.HumanoidArm arm){
            if(actor.isUsingItem()){
                var using=actor.getUsedItemHand()==net.minecraft.world.InteractionHand.MAIN_HAND
                    ? actor.getMainArm():actor.getMainArm().getOpposite();
                if(using==arm){
                    var item=actor.getUseItem();
                    if(item.is(net.minecraft.world.item.Items.SHIELD))return HumanoidModel.ArmPose.BLOCK;
                    if(item.is(net.minecraft.world.item.Items.BOW))return HumanoidModel.ArmPose.BOW_AND_ARROW;
                    if(item.is(net.minecraft.world.item.Items.CROSSBOW))return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
                }
            }
            return super.getArmPose(actor,arm);
        }
        public Identifier getTextureLocation(EchoState s){return s.skin;}
        protected int getModelTint(EchoState state){return 0xffc7bed4;}
    }
    static final class FormState extends LivingEntityRenderState { int phase; int cast; float castAge,hurtRemaining; int duration; int appearance; }
    static final class GuardianRenderer extends EntityRenderer<RiftMobs.Guardian,FormState> {
        private static final Identifier[] ATLAS={
            skin("end_rift_user_boss"),skin("end_rift_user_boss_stage1"),skin("end_rift_user_boss_stage2"),
            skin("end_rift_user_boss_stage3"),skin("end_rift_user_boss_stage4"),skin("end_rift_user_boss_stage5")
        };
        GuardianRenderer(EntityRendererProvider.Context c){super(c);}
        public FormState createRenderState(){return new FormState();}
        public void extractRenderState(RiftMobs.Guardian actor,FormState s,float partial) {
            super.extractRenderState(actor,s,partial);
            s.phase=actor.role()==8?actor.phase():Math.clamp(actor.form(),0,3);
            s.duration=actor.castTicks();s.cast=actor.cast();s.castAge=actor.castAge(partial);
            s.appearance=GuardianMotion.appearance(s.phase,actor.getHealth()/Math.max(1,actor.getMaxHealth()));
            s.bodyRot=actor.getYRot();
            s.hurtRemaining=Math.max(0,actor.hurtTime-partial);
            s.walkAnimationSpeed=actor.walkAnimation.speed(partial);
        }
        public void submit(FormState s,PoseStack matrices,SubmitNodeCollector out,CameraRenderState camera) {
            super.submit(s,matrices,out,camera);
            boolean uncommitted=s.cast==0||s.castAge>=s.duration;
            var frame=uncommitted&&s.walkAnimationSpeed<=.05f
                    ? GuardianMotion.stance(s.phase,s.ageInTicks)
                    : GuardianMotion.sample(s.cast,s.castAge,s.duration,s.ageInTicks,s.walkAnimationSpeed);
            var pose=uncommitted?GuardianMotion.hurt(frame,s.hurtRemaining):frame;
            int overlay=s.cast!=me.copimine.fabric.Protocol.DEATH_CAST && s.hurtRemaining>4
                    ? OverlayTexture.pack(0,OverlayTexture.v(true)):OverlayTexture.NO_OVERLAY;
            matrices.pushPose();
            matrices.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(180-s.bodyRot)));
            matrices.scale(-1,-1,1);
            matrices.translate(0,-1.501,0);
            int light=s.lightCoords;
            out.submitCustomGeometry(matrices,RenderTypes.entityCutout(ATLAS[s.appearance]),(m,b)->
                ChameleonGuardianGeometry.load().faces(pose,Math.max(0,s.appearance-3),(x,y,z,u,v,nx,ny,nz)->b
                    .addVertex(m,x/16,y/16+EndRiftBossWorldScalePolicy.modelOriginCorrectionY(),z/16)
                    .setColor(-1).setUv(u/128,v/128).setOverlay(overlay)
                    .setLight(light).setNormal(m,nx,ny,nz)));
            matrices.popPose();
        }
    }
}
