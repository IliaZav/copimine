package me.copimine.fabric.event.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.fabric.event.SealPresentationRoof;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "me.copimine.fabric.event.SealSceneDirector", remap = false)
abstract class SealDirectorPresentationRoofMixin {
    @Shadow private ServerLevel level;
    @Shadow private SealSceneFrame plan;
    @Unique private double copimine$scenicRoof;
    @Unique private SealSceneFrame copimine$scenicPlan;

    @Inject(method = "prepare", at = @At("RETURN"), require = 1)
    private void copimine$readScenicRoof(CallbackInfo ci) {
        copimine$scenicRoof = SealPresentationRoof.find(level, plan);
        copimine$scenicPlan = SealPresentationRoof.published(plan, copimine$scenicRoof);
    }

    // This accessor supplies fracture/decor and the optional full-scale victory closure. The
    // director's gameplay methods read the original plan field directly (not this accessor).
    @ModifyReturnValue(method = "frame", at = @At("RETURN"), remap = false, require = 1, allow = 1)
    private SealSceneFrame copimine$scenicFractureAndDecorPlan(SealSceneFrame original) {
        return original == null ? null : copimine$scenicPlan;
    }

    @ModifyExpressionValue(method = "receipt", at = @At(value = "INVOKE",
        target = "Lme/copimine/fabric/SealSceneFrame;current(JIIZI)Lme/copimine/fabric/SealSceneFrame;"),
        remap = false, require = 1, allow = 1)
    private SealSceneFrame copimine$publishScenicRoof(SealSceneFrame outbound) {
        return SealPresentationRoof.published(outbound, copimine$scenicRoof);
    }

    @ModifyExpressionValue(method = "cue", at = @At(value = "INVOKE",
        target = "Lme/copimine/fabric/SealSceneFrame;ceilingY()D"), remap = false, require = 1, allow = 1)
    private double copimine$riftSoundAtScenicRoof(double legacy) {
        return Double.isFinite(copimine$scenicRoof) ? copimine$scenicRoof : legacy;
    }
}
