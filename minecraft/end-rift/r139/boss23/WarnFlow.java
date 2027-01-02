package me.copimine.fabric.event.r139mix;
import me.copimine.fabric.event.WarningLava;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(FlowingFluid.class)
abstract class WarnFlow {
 @Inject(method="tick",at=@At("HEAD"),cancellable=true)
 private void cm$hold(ServerLevel w,BlockPos p,BlockState s,FluidState f,CallbackInfo ci){if(WarningLava.owns(w,p))ci.cancel();}
}
