package me.copimine.fabric.event;

import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * Personal keep-inventory for registered participants only. The world gamerule
 * is never changed and awards cannot duplicate because the saved copy is
 * cleared exactly once on respawn.
 */
public final class PlayerProtection {
    private record Saved(List<ItemStack> items,Map<EquipmentSlot,ItemStack> equipment,int level,int total,float progress){}
    private static final Map<UUID,Saved> saved=new HashMap<>();

    public static void register(){
        ServerPlayerEvents.ALLOW_DEATH.register((player,source,damage)->{
            var state=RiftService.get().state();
            if(state==null||!state.roster.contains(player.getUUID())||"UNLOCKED".equals(state.phase))return true;
            var inventory=player.getInventory();
            var items=new ArrayList<ItemStack>();
            for(int i=0;i<inventory.getContainerSize();i++)items.add(inventory.getItem(i).copy());
            var equipment=new EnumMap<EquipmentSlot,ItemStack>(EquipmentSlot.class);
            for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,
                    EquipmentSlot.FEET,EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND))
                equipment.put(slot,player.getItemBySlot(slot).copy());
            saved.put(player.getUUID(),new Saved(items,equipment,player.experienceLevel,
                    player.totalExperience,player.experienceProgress));
            inventory.clearContent();
            for(var slot:equipment.keySet())player.setItemSlot(slot,ItemStack.EMPTY);
            return true;
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer,newPlayer,alive)->{
            var data=saved.remove(newPlayer.getUUID());
            if(data==null)return;
            var inventory=newPlayer.getInventory();
            for(int i=0;i<Math.min(data.items.size(),inventory.getContainerSize());i++){
                var stack=data.items.get(i);
                if(!stack.isEmpty())inventory.setItem(i,stack);
            }
            for(var entry:data.equipment.entrySet())
                if(!entry.getValue().isEmpty())newPlayer.setItemSlot(entry.getKey(),entry.getValue());
            newPlayer.experienceLevel=data.level;
            newPlayer.totalExperience=data.total;
            newPlayer.experienceProgress=data.progress;
            newPlayer.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Личные вещи сохранены Разломом."));
        });
    }
}