package me.copimine.fabric.packmixin;
import me.copimine.fabric.brew.BrewSoot;
import net.minecraft.world.entity.LivingEntity;import net.minecraft.world.item.*;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
/** Right-click service time is enabled only during the specific local worker's scraping gesture, not all axe use. */
@Mixin(Item.class) abstract class WorkshopAxeMixin{
 @Inject(method="getUseDuration",at=@At("HEAD"),cancellable=true,require=1)private void cm$workerServiceDuration(ItemStack stack,LivingEntity entity,CallbackInfoReturnable<Integer> cir){if(BrewSoot.usingServiceAxe(stack,entity))cir.setReturnValue(72000);}
}
