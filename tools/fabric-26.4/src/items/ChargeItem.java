package me.copimine.fabric.items;

import me.copimine.fabric.event.RiftService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Genuine Wave 1 charge. Delivery uses the real item-use state: the player
 * must keep using the charge near the Core for the full configured 300 ticks.
 * Releasing, moving away, losing the item, death or reconnect cancels it.
 */
public final class ChargeItem extends Item {
    public static final int USE_TICKS=me.copimine.fabric.event.ChargeChannel.TICKS;
    public ChargeItem(Properties properties){super(properties);}

    @Override public int getUseDuration(ItemStack stack,LivingEntity entity){return USE_TICKS+2; // server end-tick resolves before vanilla clears the use slot
    }

    @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
        if(level.isClientSide())return InteractionResult.SUCCESS;
        if(player instanceof ServerPlayer serverPlayer
                && RiftService.get().beginChargeDelivery(serverPlayer,hand)==1){
            player.startUsingItem(hand);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override public boolean releaseUsing(ItemStack stack,Level level,LivingEntity entity,int remaining){
        if(entity instanceof ServerPlayer player)RiftService.get().cancelChargeDelivery(player);
        return false;
    }
}