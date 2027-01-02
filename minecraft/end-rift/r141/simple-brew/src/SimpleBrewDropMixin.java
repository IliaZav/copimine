package me.copimine.fabric.brew.mixin;
import me.copimine.fabric.brew.SimpleBrewModule;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ServerPlayer.class)
abstract class SimpleBrewDropMixin {
    @Inject(method="drop(Z)V",at=@At("HEAD"),cancellable=true)
    private void copimine$dropCauldron(boolean all,CallbackInfo ci){
        if(SimpleBrewModule.throwFromHand((ServerPlayer)(Object)this,all))ci.cancel();
    }
}
