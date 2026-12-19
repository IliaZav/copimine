package me.copimine.client.waves12mixin;

import me.copimine.fabric.waves12.FocusMaterial;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(targets="me.copimine.client.WaveTwoRuptureRenderer",remap=false)
abstract class WatcherRuptureClockClientMixin {
    /** First double stored by the exact frame callback; use its original long tick. */
    @ModifyVariable(method="lambda$register$0",at=@At("STORE"),ordinal=0,require=1,allow=1)
    private static double cm$exactRuptureClock(double rounded,LevelSubmitContext c){
        var view=c.levelState();
        return FocusMaterial.visualClock(view.gameTime,view.worldPartialTicks);
    }
}
