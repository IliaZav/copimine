package me.copimine.fabric.event;

import io.netty.buffer.Unpooled;
import java.util.Arrays;
import me.copimine.fabric.RiftMobs;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;

/** A bounded, registry-aware, *private* description of the actual six equipped slots and the entire 36-slot inventory.
 * Exact data components are copied through vanilla's disk-independent wire codec; no inventory or
 * economy API is used. It is not a payout: none of these stacks is ever spawned or returned.
 * Reject rather than silently dropping custom components, substituting items or truncating data. */
final class ShadowOutfit {
 static final int CAP=65536;
 static final EquipmentSlot[] WORN={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.FEET,
        EquipmentSlot.LEGS,EquipmentSlot.CHEST,EquipmentSlot.HEAD};
 final ItemStack[] worn,bar; final int arrows; final float maxHP;
 ShadowOutfit(ItemStack[] worn,ItemStack[] bar,float hp){this.worn=worn;this.bar=bar;
   if(!Float.isFinite(hp)||hp<=0||hp>10000)throw new IllegalArgumentException("Invalid real maximum health");this.maxHP=hp;
   int count=worn[1].is(net.minecraft.tags.ItemTags.ARROWS)?worn[1].getCount():0;for(var stack:bar)if(stack.is(net.minecraft.tags.ItemTags.ARROWS))count+=stack.getCount();
   this.arrows=count;
 }
 static ShadowOutfit capture(ServerPlayer p){
   ItemStack[] w=new ItemStack[WORN.length],b=new ItemStack[net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE];
   for(int i=0;i<w.length;i++)w[i]=p.getItemBySlot(WORN[i]).copy();
   for(int i=0;i<b.length;i++)b[i]=p.getInventory().getItem(i).copy();
   return new ShadowOutfit(w,b,p.getMaxHealth());
 }
 byte[] pack(RegistryAccess registry){
   var raw=Unpooled.buffer(256,CAP);try{
     var buf=new RegistryFriendlyByteBuf(raw,registry);buf.writeByte(2);buf.writeFloat(maxHP);
     for(var stack:worn)ItemStack.OPTIONAL_STREAM_CODEC.encode(buf,stack);
     for(var stack:bar)ItemStack.OPTIONAL_STREAM_CODEC.encode(buf,stack);
     byte[] result=new byte[buf.readableBytes()];buf.readBytes(result);
     ShadowOutfit check=unpack(registry,result);
     for(int i=0;i<worn.length;i++)if(!ItemStack.matches(worn[i],check.worn[i]))throw new IllegalArgumentException("Unrepresentable equipped item");
     for(int i=0;i<bar.length;i++)if(!ItemStack.matches(bar[i],check.bar[i]))throw new IllegalArgumentException("Unrepresentable hotbar item");
     return result;
   }finally{raw.release();}
 }
 static ShadowOutfit unpack(RegistryAccess registry,byte[] bytes){
   if(bytes==null||bytes.length<3||bytes.length>CAP)throw new IllegalArgumentException("Invalid shadow kit");
   var raw=Unpooled.wrappedBuffer(bytes);try{
     var buf=new RegistryFriendlyByteBuf(raw,registry);if(buf.readUnsignedByte()!=2)throw new IllegalArgumentException("Wrong shadow kit");
     float hp=buf.readFloat();
     var w=new ItemStack[WORN.length];var b=new ItemStack[net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE];
     for(int i=0;i<w.length;i++)w[i]=ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
     for(int i=0;i<b.length;i++)b[i]=ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
     if(buf.readableBytes()!=0)throw new IllegalArgumentException("Trailing shadow kit data");
     return new ShadowOutfit(w,b,hp);
   }finally{raw.release();}
 }
 void dress(RiftMobs.Echo e){for(int i=0;i<WORN.length;i++){e.setItemSlot(WORN[i],worn[i].copy());e.setDropChance(WORN[i],0);
   // Apply only the original item health modifier by its vanilla ID now as vanilla will on the following tick.
   // In 26.4 vanilla removes/reinstalls that ID, so no duplicate is ever created.
   worn[i].forEachModifier(WORN[i],(attr,mod)->{if(attr.equals(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH))e.getAttribute(attr).addOrUpdateTransientModifier(mod);});}e.setCanPickUpLoot(false);}
 ItemStack supplySlot(int i){if(i==36)return worn[1];return i>=0&&i<36?bar[i]:ItemStack.EMPTY;}
 private ItemStack find(java.util.function.Predicate<ItemStack> match){if(match.test(worn[0]))return worn[0];return Arrays.stream(bar).filter(match).findFirst().orElse(ItemStack.EMPTY);}
 ItemStack arrowTemplate(int spent){
   if(spent<0)return ItemStack.EMPTY;int n=spent;
   if(worn[1].is(net.minecraft.tags.ItemTags.ARROWS)){if(n<worn[1].getCount())return worn[1].copyWithCount(1);n-=worn[1].getCount();}
   for(ItemStack item:bar)if(item.is(net.minecraft.tags.ItemTags.ARROWS)){if(n<item.getCount())return item.copyWithCount(1);n-=item.getCount();}
   return ItemStack.EMPTY;
 }
 ItemStack fastBlade(){
   ItemStack best=ItemStack.EMPTY;double score=-1;
   for(var st:bar){if(st.isEmpty()||!(st.is(net.minecraft.tags.ItemTags.SWORDS)||st.is(Items.TRIDENT)||me.copimine.fabric.artifacts.EchoCombatKit.blade(st)))continue;
    var mods=st.getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY);
    double d=mods.compute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE,1,EquipmentSlot.MAINHAND),speed=mods.compute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED,4,EquipmentSlot.MAINHAND);
    double value=d*speed;if(value>score){best=st;score=value;}
   }return best;
 }
 ItemStack shield(){if(worn[1].is(Items.SHIELD))return worn[1];return find(s->s.is(Items.SHIELD));}
 ItemStack ranged(){return find(s->s.getItem() instanceof BowItem||s.getItem() instanceof CrossbowItem);}
 ItemStack axe(){return find(me.copimine.fabric.artifacts.EchoCombatKit::axe);}
 ItemStack melee(){var selected=find(s->s.is(net.minecraft.tags.ItemTags.AXES)||s.is(net.minecraft.tags.ItemTags.SWORDS)||s.is(Items.MACE)||s.is(Items.TRIDENT)||me.copimine.fabric.artifacts.EchoCombatKit.blade(s));return selected.isEmpty()&&!(worn[0].getItem() instanceof ProjectileWeaponItem)?worn[0]:selected;}
}
