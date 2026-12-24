package me.copimine.fabric.event;
import java.util.*;import me.copimine.fabric.artifacts.Artifacts;
import net.minecraft.core.component.DataComponents;import net.minecraft.core.registries.Registries;import net.minecraft.resources.ResourceKey;import net.minecraft.network.chat.Component;import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.item.*;import net.minecraft.world.entity.EquipmentSlot;
public final class KitReadback{
 static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
 public static void verify(ServerPlayer p){
   var stacks=new ArrayList<ItemStack>();for(var entry:Artifacts.ITEMS.entrySet()){ItemStack s=new ItemStack(entry.getValue());s.set(DataComponents.CUSTOM_NAME,Component.literal("E2 "+entry.getKey()));stacks.add(s);}
   var ench=p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().toList();for(var holder:ench){var item=new ItemStack(Items.ENCHANTED_BOOK);var mutable=new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);mutable.set(holder,holder.value().getMaxLevel());item.set(DataComponents.STORED_ENCHANTMENTS,mutable.toImmutable());stacks.add(item);}
   var inventory=p.getInventory();var orig=new ItemStack[36];for(int i=0;i<36;i++)orig[i]=inventory.getItem(i).copy();int batches=0,bytes=0,noalias=0;
   try{for(int off=0;off<stacks.size();off+=36){for(int i=0;i<36;i++)inventory.setItem(i,off+i<stacks.size()?stacks.get(off+i).copy():ItemStack.EMPTY);
    var a=ShadowOutfit.capture(p);var b=a.pack(p.level().registryAccess());var c=ShadowOutfit.unpack(p.level().registryAccess(),b);batches++;bytes+=b.length;
    for(int i=0;i<36;i++) {var actual=inventory.getItem(i);var shadow=c.bar[i];check(ItemStack.matches(actual,shadow),"registry item metadata");if(actual.isEmpty())continue;check(actual!=shadow,"owner alias");int held=actual.getCount();shadow.setCount(0);check(actual.getCount()==held,"debit to owner");noalias++;}}
   }finally{for(int i=0;i<36;i++)inventory.setItem(i,orig[i]);}
   check(Artifacts.ITEMS.size()>=43&&ench.size()>40,"empty lookup");System.out.printf("E2_NATIVE_KITS artifacts=%d all-registry-enchantments=%d batches=%d bytes=%d no-alias-no-debit=%d (copy and restore, not activation of economic powers)%n",Artifacts.ITEMS.size(),ench.size(),batches,bytes,noalias);
 }
}
