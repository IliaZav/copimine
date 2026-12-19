package me.copimine.fabric.mixin;

import java.util.function.Consumer;
import me.copimine.fabric.economy.ArAppearance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Existing saved notes get the same title without modifying their stored components. */
@Mixin(ItemStack.class)
public abstract class ArStackAppearanceMixin {
    @Inject(method={"getHoverName","getStyledHoverName","getItemName"},at=@At("HEAD"),cancellable=true,require=3)
    private void copimine$arTitle(CallbackInfoReturnable<Component> out){
        if(ArAppearance.isCurrency((ItemStack)(Object)this))out.setReturnValue(ArAppearance.title());
    }

    @Inject(method="addDetailsToTooltip",at=@At("HEAD"),require=1)
    private void copimine$arValue(Item.TooltipContext context,TooltipDisplay display,Player viewer,
            TooltipFlag flags,Consumer<Component> tooltip,CallbackInfo out){
        var stack=(ItemStack)(Object)this;
        if(ArAppearance.isCurrency(stack)&&display.shows(DataComponents.LORE)){
            var value=ArAppearance.denomination(stack);
            if(value!=null)tooltip.accept(value);
        }
    }
}
