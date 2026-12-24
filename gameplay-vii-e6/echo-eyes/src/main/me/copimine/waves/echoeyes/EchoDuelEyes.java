package me.copimine.waves.echoeyes.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only the personal Echo's private layer bridge; by design it never runs on a normal player.
 * Does not replace the base owner skin/hat/armor, alter slim/wide model, or brighten the whole skin.
 * Depth-tested vanilla cutout: the four marks cannot be seen through a wall/occluding helmet.
 * R7 cancels a stale fullbright pass on the concrete-state method; replace its erased bridge
 * instead of removing that cancellation or racing injection priorities on one HEAD.
 */
@Mixin(targets="me.copimine.client.NativeRenderers$EchoRenderer$1",remap=false)
abstract class EchoDuelEyes extends RenderLayer<EntityRenderState,EntityModel<EntityRenderState>> {
 @Unique private static final Identifier WAVES$UV=Identifier.fromNamespaceAndPath("copimine_wave_echo_eyes","textures/entity/personal_marks.png");
 EchoDuelEyes(RenderLayerParent<EntityRenderState,EntityModel<EntityRenderState>> owner){super(owner);}
 @Inject(method="submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/EntityRenderState;FF)V", at=@At("HEAD"), cancellable=true, require=1, allow=1)
 private void waves$personalMarks(PoseStack pose,SubmitNodeCollector nodes,int light,EntityRenderState state,float headYaw,float headPitch,CallbackInfo ci){
  var t=me.copimine.waves.echoeyes.EchoPersonalLook.moment(state);
  if(!state.isInvisible&&t!=null&&t.age()>=13&&t.age()<101) nodes.submitModel(getParentModel(),state,pose,RenderTypes.entityCutoutZOffset(me.copimine.waves.echoeyes.EchoMaterial.ink(t.age()),false),light,OverlayTexture.NO_OVERLAY,-1);
  if (!state.isInvisible&&me.copimine.waves.echoeyes.EchoPersonalLook.showEyes(state)) nodes.submitModel(getParentModel(),state,pose,RenderTypes.entityCutoutZOffset(WAVES$UV,false),LightCoordsUtil.lightCoordsWithEmission(light,me.copimine.waves.echoeyes.EchoPersonalLook.eyeLight(state)),OverlayTexture.NO_OVERLAY,-1);
  ci.cancel();
 }
}
