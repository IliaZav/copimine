package me.copimine.waves.echoeyes.mixin;
import me.copimine.waves.echoeyes.EchoArmorForm;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(HumanoidArmorLayer.class)
abstract class EchoArmorSlot {
 @Inject(method="getArmorModel",at=@At("RETURN"))
 private void vii$slot(HumanoidRenderState s, EquipmentSlot slot,CallbackInfoReturnable<HumanoidModel<?>> ci){EchoArmorForm.register(ci.getReturnValue(),slot);}
}
