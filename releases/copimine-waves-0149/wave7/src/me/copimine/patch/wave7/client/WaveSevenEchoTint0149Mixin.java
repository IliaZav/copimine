package me.copimine.patch.wave7.client;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "me.copimine.client.NativeRenderers$EchoRenderer", remap = false)
abstract class WaveSevenEchoTint0149Mixin {
    @ModifyReturnValue(method = "getModelTint(Lme/copimine/client/NativeRenderers$EchoState;)I", at = @At("RETURN"))
    private int cm0149$skin(int original) {
        int measuredOpacity = original >>> 24;
        int opacity = Math.clamp(measuredOpacity - 32, 164, 196);
        return (opacity << 24) | 0xC4BBD0;
    }
}
