package me.copimine.fabric.packmixin;
import java.util.List;
import me.copimine.fabric.brew.ProductLook;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Also covers old stacks with an old CUSTOM_NAME and LORE, without rewriting inventories or metadata. */
@Mixin(ItemStack.class)
abstract class ProductTooltipMixin {
 @Inject(method="getHoverName",at=@At("HEAD"),cancellable=true,require=1)
 private void review$productName(CallbackInfoReturnable<Component> out){var c=ProductLook.name((ItemStack)(Object)this);if(c!=null)out.setReturnValue(c);}
 @Inject(method="getTooltipLines",at=@At("HEAD"),cancellable=true,require=1)
 private void review$productTooltip(Item.TooltipContext context,Player viewer,TooltipFlag flags,CallbackInfoReturnable<List<Component>> out){
  var c=ProductLook.name((ItemStack)(Object)this);if(c!=null)out.setReturnValue(List.of(c));
 }
}
