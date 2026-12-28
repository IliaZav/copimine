package me.copimine.fabric.packmixin;
import net.minecraft.core.BlockPos;import net.minecraft.world.level.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.state.properties.BlockStateProperties;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(ComparatorBlock.class) abstract class FactoryComparatorMixin{
 @Inject(method="getInputSignal",at=@At("HEAD"),cancellable=true)
 private void copimine$factoryInput(Level w,BlockPos p,BlockState b,CallbackInfoReturnable<Integer> cb){if(!(w instanceof ServerLevel sl))return;var q=p.relative(b.getValue(BlockStateProperties.HORIZONTAL_FACING));if(!w.hasChunkAt(q))return;int n=me.copimine.fabric.brew.FactoryFittings.analog(sl,q);if(n>=0)cb.setReturnValue(n);}
}