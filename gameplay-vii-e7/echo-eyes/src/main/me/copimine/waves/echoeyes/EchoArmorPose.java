package me.copimine.waves.echoeyes.mixin;
import me.copimine.waves.echoeyes.EchoArmorForm;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(HumanoidModel.class)
abstract class EchoArmorPose {
 @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V",at=@At("RETURN"))
 private void vii$grow(HumanoidRenderState s,CallbackInfo ci){EchoArmorForm.form((HumanoidModel<?>)(Object)this,s);}
}
