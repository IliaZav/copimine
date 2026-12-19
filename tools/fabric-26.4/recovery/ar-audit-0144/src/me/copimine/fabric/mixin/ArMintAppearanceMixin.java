package me.copimine.fabric.mixin;

import me.copimine.fabric.economy.ArAppearance;
import me.copimine.fabric.economy.ArNote;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=ArNote.class,remap=false)
public abstract class ArMintAppearanceMixin {
    @Inject(method="create",at=@At("RETURN"),require=1)
    private static void copimine$arTitleOnMint(String serial,long amount,CallbackInfoReturnable<ItemStack> out){
        // Presentation only; notably, no change to the signed custom data.
        var stack=out.getReturnValue();
        if(ArAppearance.isCurrency(stack))stack.set(DataComponents.CUSTOM_NAME,ArAppearance.title());
    }
}
