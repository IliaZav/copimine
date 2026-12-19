package me.copimine.fabric.event.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Keep the actual first collision. A roof forty blocks above the arena is not open sky. */
@Mixin(targets="me.copimine.fabric.event.SealSceneDirector", remap=false)
abstract class SealDirectorRoofSweepMixin {
    @ModifyConstant(method="roof",constant=@Constant(doubleValue=36.5),require=1,allow=1)
    private static double copimine$observeCompleteLowerVault(double oldRange) {
        return 48.0;
    }
}
