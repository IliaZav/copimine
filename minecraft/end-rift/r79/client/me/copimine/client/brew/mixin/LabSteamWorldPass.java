package me.copimine.client.brew.mixin;

import me.copimine.client.brew.BrewSteamState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GameRenderer.class, remap = false)
public abstract class LabSteamWorldPass {
    @Inject(method = "extract", at = @At("TAIL"))
    private void cmBrew$world(DeltaTracker delta, boolean draw, CallbackInfo ci) {
        BrewSteamState.updateShader((GameRenderer) (Object) this, delta.getGameTimeDeltaPartialTick(false), draw);
    }
}
