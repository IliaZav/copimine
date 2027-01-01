package me.copimine.client;

import me.copimine.fabric.Protocol;
import me.copimine.fabric.event.CheckpointWire;
import me.copimine.fabric.items.EventItems;
import net.minecraft.client.player.LocalPlayer;

public final class CheckpointHud {
    private CheckpointHud(){}
    public static boolean visible(LocalPlayer player,Protocol.State state){
        int flags=state.flags();
        if(CheckpointWire.present(flags))return CheckpointWire.visible(flags);
        return player.isUsingItem()&&player.getUseItem().is(EventItems.CHARGE);
    }
    public static int ticks(LocalPlayer player,Protocol.State state){
        return CheckpointWire.present(state.flags())?CheckpointWire.ticks(state.flags()):player.getTicksUsingItem();
    }
}
