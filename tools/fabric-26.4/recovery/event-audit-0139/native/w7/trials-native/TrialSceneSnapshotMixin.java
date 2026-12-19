package me.copimine.fabric.test.mixin;

import java.util.Map;
import java.util.UUID;
import me.copimine.fabric.WaveSevenCastFrame;
import me.copimine.fabric.test.TrialSceneSnapshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="me.copimine.fabric.event.WaveSevenScenes",remap=false)
abstract class TrialSceneSnapshotMixin {
    @Shadow private Map<UUID,?> missiles;
    @Inject(method="snapshot",at=@At("RETURN"),require=1)
    private void witnessNativeSnapshot(UUID forOwner,CallbackInfoReturnable<WaveSevenCastFrame> result){
        TrialSceneSnapshot.capture(result.getReturnValue(),missiles.values());
    }
}
