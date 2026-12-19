package me.copimine.fabric.guardiansafety.mixin;

import me.copimine.fabric.event.GuardianHazardSafety;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class GuardianChunkMutationMixin {
    @Inject(method="setBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Lnet/minecraft/world/level/block/state/BlockState;",
            at=@At("RETURN"),require=1)
    private void copimine$invalidateRealTerrain(BlockPos pos,BlockState value,int flags,
            CallbackInfoReturnable<BlockState> cir){
        BlockState prior=cir.getReturnValue();
        if(prior!=null && prior!=value && ((LevelChunk)(Object)this).getLevel() instanceof ServerLevel world)
            GuardianHazardSafety.changed(world,pos,prior,value);
    }
}
