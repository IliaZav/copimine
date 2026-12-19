package me.copimine.fabric.mixin;

import java.util.List;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.economy.ArNote;
import me.copimine.fabric.economy.EconomyModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A genuine Silk Touch ore drop becomes one native AR unit, regardless of sneaking. */
@Mixin(Block.class)
abstract class OreDropMixin {
    @Inject(method="getDrops",at=@At("RETURN"),cancellable=true)
    private static void copimine$assay(BlockState state,ServerLevel world,BlockPos pos,BlockEntity block,
            Entity miner,ItemInstance tool,CallbackInfoReturnable<List<ItemStack>> out){
        if(!(miner instanceof ServerPlayer p)||p.isCreative()||p.isSpectator()
                ||!EconomyModule.ready()||!AuthModule.isAuthenticated(p))return;
        if(!state.is(Blocks.DIAMOND_ORE)&&!state.is(Blocks.DEEPSLATE_DIAMOND_ORE))return;
        var drops=out.getReturnValue();
        if(drops.size()!=1||drops.getFirst().getCount()!=1||!drops.getFirst().is(state.getBlock().asItem()))return;
        var silk=world.registryAccess().lookup(Registries.ENCHANTMENT)
            .flatMap(registry->registry.get(Enchantments.SILK_TOUCH)).orElse(null);
        if(tool==null||silk==null||EnchantmentHelper.getItemEnchantmentLevel(silk,tool)<1)return;
        var unit=ArNote.mint(1);
        if(!unit.isEmpty())out.setReturnValue(List.of(unit));
    }
}
