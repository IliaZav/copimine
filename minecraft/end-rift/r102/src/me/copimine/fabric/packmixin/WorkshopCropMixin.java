package me.copimine.fabric.packmixin;
import me.copimine.fabric.brew.BrewAir;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.util.RandomSource;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
/** Only ordinary natural random growth. Bone meal, harvesting, planting and other blocks are unchanged. */
@Mixin({CropBlock.class,StemBlock.class,NetherWartBlock.class}) abstract class WorkshopCropMixin{
 @Inject(method="randomTick",at=@At("HEAD"),cancellable=true,require=1)private void cm$workshopAir(BlockState state,ServerLevel w,BlockPos p,RandomSource random,CallbackInfo ci){if(BrewAir.skipCrop(w,p,random))ci.cancel();}
}
