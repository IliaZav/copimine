package me.copimine.client.brew.mixin;
import net.minecraft.client.model.player.PlayerModel;import net.minecraft.client.renderer.entity.state.AvatarRenderState;import me.copimine.client.TripVisuals;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Pose overlay on the normal skin, armour, walk and item use. Never modifies the player's identity,
 * collision shape, attack reach, server position or the camera. Vanilla resets the model every draw. */
@Mixin(PlayerModel.class) public abstract class ElixirAvatarMixin{
 @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V",at=@At("TAIL"))private void cm$pose(AvatarRenderState s,CallbackInfo cb){
  String m=TripVisuals.action(s.id);if(m.isEmpty()||m.equals("SBP"))return;var a=(PlayerModel)(Object)this;
  float k=TripVisuals.intensity(s.id),t=TripVisuals.visualTime(s.id),breath=(float)Math.sin(t*2.35);
  switch(m){
   case "FETA"->{a.body.xRot+=.10f*k;a.leftArm.zRot-=.055f*k;a.rightArm.zRot+=.055f*k;}
   case "KOLA"->{a.body.yScale*=1f+.035f*k*breath;a.head.zRot+=.035f*k*breath;}
   case "GIRION"->{var bounce=(float)Math.sin(t*2.8);a.body.yScale*=1f+.12f*k*bounce;a.body.xScale*=1f-.085f*k*bounce;a.head.zRot+=.045f*k*breath;}
   case "SOS"->{a.body.xScale*=1f+.27f*k;a.body.zScale*=1f+.18f*k;a.leftArm.zRot-=.14f*k;a.rightArm.zRot+=.14f*k;a.head.xRot+=.06f*k;}
   case "DRUN"->{float w=(float)Math.sin(t*1.65);a.body.zRot+=.085f*k*w;a.head.zRot-=.13f*k*w;}
   case "CHUPS"->{a.head.xScale*=1+.17f*k;a.head.yScale*=1+.13f*k;a.head.zScale*=1+.17f*k;a.leftArm.xRot-=.13f*k;a.rightArm.xRot-=.13f*k;}
   case "BORSHEVIK"->{a.head.yRot+=.08f*k*(float)Math.sin(t*1.3);a.body.yRot-=.045f*k*(float)Math.sin(t*1.3);}
   case "ASHVEIL"->{a.body.xScale*=1+.20f*k;a.body.zScale*=1+.14f*k;a.leftArm.xRot-=.12f*k;a.rightArm.xRot-=.12f*k;}
   case "SOULFIRE"->{a.leftArm.zRot-=(.16f+.065f*breath)*k;a.rightArm.zRot+=(.16f+.065f*breath)*k;a.body.yScale*=1+.08f*k;}
   case "VOIDTEAR"->{a.body.xScale*=1-.10f*k;a.body.yScale*=1+.11f*k;a.head.zRot+=.095f*k*breath;a.leftArm.zRot-=.085f*k;a.rightArm.zRot+=.085f*k;}
  }
 }
}
