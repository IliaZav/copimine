package me.copimine.client.brew.mixin;

import me.copimine.client.brew.FactorySkin;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only the asynchronous terrain *snapshot* sees water/air. The real client and server still see the redstone block. */
@Mixin(RenderSectionRegion.class)
abstract class FactoryTerrainMixin {
    @Shadow @Final private ClientLevel level;
    @Inject(method="getBlockState",at=@At("RETURN"),cancellable=true)
    private void copimine$factoryCarrier(BlockPos pos,CallbackInfoReturnable<BlockState> cb){
        BlockState state=cb.getReturnValue();if(FactorySkin.hide(level,pos,state))cb.setReturnValue(state.getFluidState().createLegacyBlock());
    }
}
