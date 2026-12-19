package me.copimine.patch.wave7.client;
import java.util.List;
import java.util.function.IntFunction;
import me.copimine.client.WaveSevenTrialLegibility0149;
import me.copimine.fabric.WaveSevenCastFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "me.copimine.client.WaveSevenTrialMesh", remap = false)
abstract class WaveSevenMesh0149Mixin {
    @Inject(method = "sample(Lme/copimine/fabric/WaveSevenCastFrame;DZLme/copimine/client/WaveSevenTrialMesh$P;Ljava/util/function/IntFunction;)Ljava/util/List;",
            at = @At("RETURN"), cancellable = true)
    private static void cm0149$clarify(WaveSevenCastFrame frame, double offset, boolean low, @Coerce Object camera,
                                        IntFunction<?> actorPositions, CallbackInfoReturnable<List<?>> reply) {
        List<?> original = reply.getReturnValue();
        List<?> decorated = WaveSevenTrialLegibility0149.decorate(original, frame, offset, low, camera);
        if (decorated != original) reply.setReturnValue(decorated);
    }
}
