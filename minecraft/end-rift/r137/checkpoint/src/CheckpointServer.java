package me.copimine.fabric.event;

import java.util.UUID;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.items.EventItems;
import me.copimine.w1vanilla.common.WaveOneCustody;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Prunes paused holds without granting a client any authority over charge progress. */
public final class CheckpointServer {
    private CheckpointServer(){}
    public static int flags(int flags,ChargeChannel channel,ServerPlayer player,EventPhase phase){
        if(phase!=EventPhase.WAVE_1)return flags;
        UUID id=player.getUUID();
        return CheckpointWire.encode(flags,channel.chargeTicks(id),channel.active(id));
    }
    public static void prune(ChargeChannel channel,RiftService service,ServerLevel world,UUID core,long generation){
        boolean sameCore=core!=null&&world.getEntity(core) instanceof RiftMobs.Core c&&c.generation()==generation;
        channel.prune(core,generation,(id,origin)->{
            if(!sameCore)return false;
            ServerPlayer p=world.getServer().getPlayerList().getPlayer(id);
            if(p==null||p.hasDisconnected()||p.level()!=world||!p.isAlive()||p.isSpectator()||!service.participant(p))return false;
            if(!((Object)service instanceof WaveOneCustody.Authority authority))return false;
            var inv=p.getInventory();
            for(int i=0;i<inv.getContainerSize();i++)if(owned(inv.getItem(i),origin,authority))return true;
            return owned(p.getOffhandItem(),origin,authority);
        });
    }
    private static boolean owned(ItemStack stack,String origin,WaveOneCustody.Authority authority){
        if(stack==null||!stack.is(EventItems.CHARGE)||!authority.cmW1$genuine(stack))return false;
        var data=stack.get(DataComponents.CUSTOM_DATA);
        return data!=null&&origin.equals(data.copyTag().getStringOr("copimine_origin",""));
    }
    public static boolean syncTick(ChargeChannel channel,UUID player){
        return channel.active(player)&&(channel.chargeTicks(player)%3)==0;
    }
}
