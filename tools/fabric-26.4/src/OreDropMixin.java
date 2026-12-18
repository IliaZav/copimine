package me.copimine.fabric.mixin;

import java.util.List;
import me.copimine.fabric.economy.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Opt in to minting only when vanilla actually awarded a silk-touch ore block. */
@Mixin(Block.class)
abstract class OreDropMixin {
    @Inject(method="getDrops",at=@At("RETURN"),cancellable=true)
    private static void copimine$assay(BlockState state,ServerLevel world,BlockPos pos,BlockEntity block,
            Entity miner,ItemInstance tool,CallbackInfoReturnable<List<ItemStack>> out){
        if(!(miner instanceof ServerPlayer p) || !p.isShiftKeyDown() || p.isCreative() || p.isSpectator()
            || !EconomyModule.ready() || !me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return;
        if(!state.is(net.minecraft.world.level.block.Blocks.DIAMOND_ORE)
                && !state.is(net.minecraft.world.level.block.Blocks.DEEPSLATE_DIAMOND_ORE))return;
        var drops=out.getReturnValue();
        if(drops.size()==1 && drops.getFirst().getCount()==1 && drops.getFirst().is(state.getBlock().asItem())){
            var stamped=ArNote.mint(1);
            if(!stamped.isEmpty())out.setReturnValue(List.of(stamped));
        }
    }
}
