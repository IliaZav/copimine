package me.copimine.patch.wave7.client;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "me.copimine.client.NativeRenderers$EchoRenderer$1", remap = false)
abstract class WaveSevenEchoEyes0149Mixin {
    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILme/copimine/client/NativeRenderers$EchoState;FF)V",
            at = @At("HEAD"), cancellable = true)
    private void cm0149$removeFullbrightEyes(CallbackInfo ci) { ci.cancel(); }
}
