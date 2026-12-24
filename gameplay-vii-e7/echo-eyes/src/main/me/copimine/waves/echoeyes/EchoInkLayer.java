package me.copimine.waves.echoeyes.mixin;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import me.copimine.waves.echoeyes.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(LivingEntityRenderer.class)
abstract class EchoInkLayer {
 @Inject(method="submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",at=@At("HEAD"),require=1)
 private void vii$ink(LivingEntityRenderState s,PoseStack pose,SubmitNodeCollector n,CameraRenderState c,CallbackInfo ci){
  var m=EchoPersonalLook.moment(s);if(m!=null&&m.age()>=0&&m.surface())EchoInkGeometry.draw(pose,n,m.age(),m.floor(),s.lightCoords);
 }
 @Inject(method="scale(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V",at=@At("HEAD"),require=1)
 private void vii$rise(LivingEntityRenderState s,PoseStack pose,CallbackInfo ci){
  var m=EchoPersonalLook.moment(s);if(m==null||m.age()<0)return;float t=m.age();
  // Called before vanilla's -1.501 translation, i.e. nonuniform scale anchored at feet, not at head.
  float seize=EchoPersonalLook.ease(t,32,68)*(1-EchoPersonalLook.ease(t,91,129));
  pose.scale(1+.075f*seize,1-.115f*seize,1+.075f*seize);
 }
}
