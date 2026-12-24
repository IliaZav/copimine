package me.copimine.waves.echoeyes.mixin;
import me.copimine.waves.echoeyes.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ItemInHandLayer.class)
abstract class EchoWeaponForm {
 @Inject(method="submitArmWithItem",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
 private void vii$fromGrip(ArmedEntityRenderState s,ItemStackRenderState itemState,ItemStack stack,HumanoidArm arm,PoseStack pose,SubmitNodeCollector nodes,int light,CallbackInfo ci){
  var m=EchoPersonalLook.moment(s);if(m==null||m.age()<158||m.age()>=183)return;
  float g=EchoPersonalLook.weaponAge(m.age());EchoInkGeometry.grip(pose,nodes,g,light);
  float q=.04f+.96f*g;pose.scale(q,q,q);
 }
}
