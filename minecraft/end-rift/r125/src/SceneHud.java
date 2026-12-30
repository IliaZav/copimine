package me.copimine.r6rig.mixin;

import me.copimine.client.SceneFraming;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Suppress extraction for this frame only. Never toggle the player's F1 setting. */
@Mixin(value=Hud.class, remap=false)
public abstract class SceneHud {
    @Inject(method="isHidden",at=@At("HEAD"),cancellable=true)
    private void r125$camera(CallbackInfoReturnable<Boolean> ci) {
        if (SceneFraming.film()) ci.setReturnValue(true);
    }

    @Inject(method="extractRenderState",at=@At("HEAD"),cancellable=true)
    private void r125$hud(CallbackInfo ci) {
        if (SceneFraming.film()) ci.cancel();
    }
}
