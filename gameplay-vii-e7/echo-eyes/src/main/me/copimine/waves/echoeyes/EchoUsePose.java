package me.copimine.waves.echoeyes.mixin;
import me.copimine.waves.echoeyes.EchoPersonalLook;
import net.minecraft.client.model.HumanoidModel;import net.minecraft.client.renderer.entity.state.HumanoidRenderState;import net.minecraft.world.InteractionHand;import net.minecraft.world.entity.HumanoidArm;import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.util.Mth;import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** HumanoidMobRenderer handles bow/shield natively, but unlike the player renderer it never brings
 * food/drinks to the mouth. Pose the actual use-hand; no separate fake bottle or scripted combat. */
@Mixin(targets="me.copimine.client.NativeRenderers$EchoModel",remap=false)
abstract class EchoUsePose{
 @Inject(method="setupAnim(Lme/copimine/client/NativeRenderers$EchoState;)V",at=@At("RETURN"),require=1)
 private void vii$use(@Coerce HumanoidRenderState s,CallbackInfo ci){
  if(!EchoPersonalLook.owns(s))return;var m=EchoPersonalLook.moment(s);
  var model=(HumanoidModel<?>)(Object)this;
  if(m.age()>=0){me.copimine.waves.echoeyes.EchoBodyPose.apply(model,m.age());return;}
  if(!s.isUsingItem)return;
  var hand=s.useItemHand==InteractionHand.MAIN_HAND?s.mainArm:s.mainArm.getOpposite();
  var st=hand==HumanoidArm.RIGHT?s.rightHandItemStack:s.leftHandItemStack;var use=st.getUseAnimation();
  if(use!=ItemUseAnimation.EAT&&use!=ItemUseAnimation.DRINK)return;
  var arm=hand==HumanoidArm.RIGHT?model.rightArm:model.leftArm;float handed=hand==HumanoidArm.RIGHT?1f:-1f;
  float elapsed=s.ticksUsingItem,blend=EchoPersonalLook.ease(elapsed,0,5),beat=(float)Math.sin(elapsed*(use==ItemUseAnimation.EAT?1.12:.45));
  float pitch=use==ItemUseAnimation.EAT?-1.66f+.105f*beat:-1.84f+.044f*beat;
  arm.xRot=Mth.lerp(blend,arm.xRot,pitch+model.head.xRot*.32f);arm.yRot=Mth.lerp(blend,arm.yRot,model.head.yRot-.47f*handed);
  arm.zRot=Mth.lerp(blend,arm.zRot,-.13f*handed);model.head.xRot+=blend*(use==ItemUseAnimation.DRINK?-.14f:.05f*beat);
 }
}
