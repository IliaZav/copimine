package me.copimine.client.mixin;

import me.copimine.client.SkyFrameQueue;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "btw.lowercase.skyboxify.skybox.SkyboxManager", remap = false)
public abstract class SkyboxifyExtractionMixin {
    // LevelRenderer.addSkyPass exits before endFrame during blindness, darkness,
    // lava and powder snow. Never let those skipped frames reach the next pass.
    @Inject(method = "extractSkyboxes(Lbtw/lowercase/skyboxify/skybox/renderer/SkyFeatureRenderer;Lnet/minecraft/client/multiplayer/ClientLevel;F)V",
            at = @At("HEAD"), require = 0, remap = false)
    private void copimine$startSky(@Coerce Object renderer, ClientLevel level, float partialTick, CallbackInfo ci) {
        if (renderer instanceof SkyFrameQueue queue) queue.copimine$beginSky();
    }
}
