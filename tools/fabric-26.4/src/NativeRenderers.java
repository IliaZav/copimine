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
        bindStructure(RiftMobs.PORTAL,"end_event_ritual_membrane",5,7,5);
        bindStructure(RiftMobs.OBELISK,"end_event_rift_obelisk_full",2.6f,5,2.6f);
        bindStructure(RiftMobs.CORE,"end_event_core_charged",3,3,3);
        bind(RiftMobs.TENTACLE,RiftRenderers.TentacleRenderer::new);
        bind(RiftMobs.FIREBALL,RiftRenderers.FireballRenderer::new);
    }
    private static <T extends Entity> void bind(EntityType<T> type,EntityRendererProvider<T> factory) {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,EntityType.getKey(type),factory);
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    private static <T extends RiftMobs.Structure> void bindStructure(EntityType<T> type,String texture){
        bindStructure(type,texture,3,4,3);
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    private static <T extends RiftMobs.Structure> void bindStructure(EntityType<T> type,String texture,float w,float h,float d){
        EntityRendererProvider<RiftMobs.Structure> provider=c->new RiftRenderers.StructureRenderer(c,texture,w,h,d);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,EntityType.getKey(type),(EntityRendererProvider)provider);
    }
    static Identifier skin(String id) {
        return Identifier.fromNamespaceAndPath("copimineclient","textures/entity/"+id+".png");
    }
    static final class RamRenderer extends MobRenderer<RiftMobs.Ram,RavagerRenderState,RavagerModel> {
        RamRenderer(EntityRendererProvider.Context c) {
            super(c,new SiegeModel(),1);
        }
        public RavagerRenderState createRenderState(){return new SiegeModel.Frame();}
        @Override public void extractRenderState(RiftMobs.Ram actor,RavagerRenderState state,float partial) {
            super.extractRenderState(actor,state,partial);
            var frame=(SiegeModel.Frame)state;
            frame.plates=actor.form();
            frame.beats=actor.beats();
            frame.elapsed=actor.stompTime(partial);
        }
        public Identifier getTextureLocation(RavagerRenderState s){return skin("end_rift_ram_siege");}
    }
    static class EchoState extends HumanoidRenderState {
        Identifier skin;
    }
    static final class EchoRenderer extends HumanoidMobRenderer<RiftMobs.Echo,EchoState,HumanoidModel<EchoState>> {
        EchoRenderer(EntityRendererProvider.Context c) {
            super(c,new HumanoidModel<>(c.bakeLayer(ModelLayers.PLAYER)),.5f);
            var armor=ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR,c.getModelSet(),HumanoidModel<EchoState>::new);
            addLayer(new net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer<>(this,armor,c.getEquipmentRenderer()));
            addLayer(new net.minecraft.client.renderer.entity.layers.ItemInHandLayer<>(this));
            addLayer(new net.minecraft.client.renderer.entity.layers.RenderLayer<EchoState,HumanoidModel<EchoState>>(this) {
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
        }
        public Identifier getTextureLocation(EchoState s){return s.skin;}
        protected int getModelTint(EchoState state){return 0xffc7bed4;}
    }
    static final class FormState extends LivingEntityRenderState { int phase; int cast; }
    static final class GuardianRenderer extends EntityRenderer<RiftMobs.Guardian,FormState> {
        GuardianRenderer(EntityRendererProvider.Context c){super(c);}
        public FormState createRenderState(){return new FormState();}
        public void extractRenderState(RiftMobs.Guardian actor,FormState s,float partial) {
            super.extractRenderState(actor,s,partial);
            s.phase=Math.clamp(actor.form(),0,3);
            s.cast=actor.cast();
            s.bodyRot=actor.getYRot();
            s.walkAnimationSpeed=actor.walkAnimation.speed(partial);
        }
        public void submit(FormState s,PoseStack matrices,SubmitNodeCollector out,CameraRenderState camera) {
            super.submit(s,matrices,out,camera);
            var pose=UserEndBossAnimationPlayer.sample(clip(s),s.ageInTicks);
            matrices.pushPose();
            matrices.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(180-s.bodyRot)));
            matrices.scale(-1,-1,1);
            matrices.translate(0,-1.501,0);
            int light=s.lightCoords;
            out.submitCustomGeometry(matrices,RenderTypes.entityCutout(skin("rift_sovereign_"+s.phase)),(m,b)->
                ChameleonGuardianGeometry.load().faces(pose,0,(x,y,z,u,v,nx,ny,nz)->b
                    .addVertex(m,x/16,y/16+EndRiftBossWorldScalePolicy.modelOriginCorrectionY(),z/16)
                    .setColor(-1).setUv(u/128,v/128).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(m,nx,ny,nz)));
            matrices.popPose();
        }
        private static String clip(FormState s){
            return switch(s.cast){
                case 1->"CHEST_STRIKE";
                case 2->"GROUND_SLAM";
                case 3->"SPELL_RIFT_ARROWS";
                case 4->"SPELL_ARENA_INFERNO";
                case 5->"FINAL_STRIKE";
                case 6->"LAST_STAND";
                case 7->"FINAL_STRIKE";
                default->s.walkAnimationSpeed>.05?"RUN":"IDLE_BREATH";
            };
        }
    }
}
