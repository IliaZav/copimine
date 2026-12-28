package me.copimine.fabric.packmixin;
import me.copimine.fabric.brew.BrewSoot;import net.minecraft.world.entity.LivingEntity;import net.minecraft.world.item.*;import net.minecraft.world.level.Level;import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Vanilla brushes stop when looking at an entity. Only keep using for our active cleaning gesture. */
@Mixin(BrushItem.class) abstract class BoundBrushMixin{
 @Inject(method="onUseTick",at=@At("HEAD"),cancellable=true) private void cm$brush(Level w,LivingEntity e,ItemStack held,int left,CallbackInfo ci){if(BrewSoot.replacingVanillaTick(w,e))ci.cancel();}
}
