package me.copimine.fabric.packmixin;
import me.copimine.fabric.brew.BrewContracts;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.level.chunk.LevelChunk;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(LevelChunk.class) abstract class BrewAnchorGenerationMixin{
 @Inject(method="setBlockState",at=@At("RETURN"),require=1) private void cm$invalidateBrewAnchor(BlockPos p,BlockState next,int flags,CallbackInfoReturnable<BlockState> ci){LevelChunk c=(LevelChunk)(Object)this;BrewContracts.replaced(c,p,ci.getReturnValue(),next);if(c.getLevel() instanceof net.minecraft.server.level.ServerLevel w)me.copimine.fabric.brew.BrewAir.replaced(w,p,ci.getReturnValue(),next);}
}
