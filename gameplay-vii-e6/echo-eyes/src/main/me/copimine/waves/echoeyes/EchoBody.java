package me.copimine.waves.echoeyes.mixin;
import me.copimine.waves.echoeyes.EchoPersonalLook;
import me.copimine.fabric.RiftMobs;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
/** R1's typed tint uses a second historical postprocessor that cuts alpha to 164–196.
 * The generic rendering bridge is called after extraction, preserving both translucent legacy
 * echoes and the real selected wide/slim player model. Cutout retains authored transparent hat pixels. */
@Mixin(targets="me.copimine.client.NativeRenderers$EchoRenderer",remap=false)
abstract class EchoBody {
 @Inject(method="extractRenderState(Lme/copimine/fabric/RiftMobs$Echo;Lme/copimine/client/NativeRenderers$EchoState;F)V",at=@At("TAIL"),require=1)
 private void e3$state(RiftMobs.Echo mob,@Coerce LivingEntityRenderState frame,float dt,CallbackInfo ci){EchoPersonalLook.update(mob,frame,dt);if(EchoPersonalLook.owns(frame)){
    // Vanilla normally derives body yaw from the direction the mob walked, which points away during PvP strafing.
    // The E3 server supplies an explicit weapon-facing yaw/pitch. Interpret that rotation instead of the walk vector.
    frame.bodyRot=mob.getYRot(dt);frame.yRot=0;frame.xRot=mob.getXRot(dt);
    var m=EchoPersonalLook.moment(frame);if(m.age()>=0&&m.age()<62){((EchoSkinAccess)frame).vii$skin(me.copimine.waves.echoeyes.EchoMaterial.zombie());((EchoSkinAccess)frame).vii$slim(false);}
  }}
 @Inject(method="getModelTint(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)I",at=@At("HEAD"),cancellable=true,require=1)
 private void e3$tint(LivingEntityRenderState frame,CallbackInfoReturnable<Integer> cb){if(EchoPersonalLook.owns(frame))cb.setReturnValue(EchoPersonalLook.tint(frame));}
 @SuppressWarnings({"rawtypes","unchecked"})
 @Inject(method="getRenderType(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;ZZZ)Lnet/minecraft/client/renderer/rendertype/RenderType;",at=@At("HEAD"),cancellable=true,require=1)
 private void e3$solid(LivingEntityRenderState frame,boolean visible,boolean ghost,boolean glowing,CallbackInfoReturnable<RenderType> cb){
    if(EchoPersonalLook.owns(frame))cb.setReturnValue(visible?RenderTypes.entityCutoutCull(((LivingEntityRenderer)(Object)this).getTextureLocation(frame)):null);
 }
}
