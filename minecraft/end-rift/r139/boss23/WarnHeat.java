package me.copimine.fabric.event.r139mix;
import me.copimine.fabric.event.WarningLava;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(LavaFluid.class)
abstract class WarnHeat {
 @Inject(method="entityInside",at=@At("HEAD"),cancellable=true)
 private void cm$telegraph(Level w,BlockPos p,Entity e,InsideBlockEffectApplier a,CallbackInfo ci){if(WarningLava.owns(w,p))ci.cancel();}
 @Inject(method="randomTick",at=@At("HEAD"),cancellable=true)
 private void cm$unspark(ServerLevel w,BlockPos p,FluidState f,RandomSource rng,CallbackInfo ci){if(WarningLava.owns(w,p))ci.cancel();}
}
