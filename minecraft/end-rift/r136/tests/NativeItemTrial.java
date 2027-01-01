package me.copimine.trial;
import ac.grim.grimac.platform.fabric.FabricPlatformServices;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import me.copimine.fabric.anticheat.PacketEventsItemRegistryBridge;
import me.copimine.fabric.items.EventItems;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.UseEffects;
import java.nio.file.*;

public final class NativeItemTrial implements DedicatedServerModInitializer {
  static void req(boolean b,String m){if(!b)throw new AssertionError(m);}
  int tick;
  public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{
    if(++tick!=80)return;
    try {
      req("127.0.0.1".equals(s.getLocalIp()) && Files.exists(Path.of("loopback-fixture.marker")),"isolated lab only");
      var reg=PacketEventsItemRegistryBridge.registry();
      var c=new ItemStack(EventItems.CHARGE,1);
      int raw=BuiltInRegistries.ITEM.getId(c.getItem());
      var actual=BuiltInRegistries.ITEM.getKey(c.getItem()).toString();
      var mapped=reg.getByIdOrThrow(ClientVersion.V_26_4,raw);
      req(actual.equals("copimine:rift_charge")&&actual.equals(mapped.getName().toString()),"native overlay missing");
      System.out.println("NATIVE_OVERLAY_PRESENT "+actual+" #"+raw);
      var conv=FabricPlatformServices.conversionUtil();
      var pc=conv.fromFabricItemStack(c);
      req(!pc.isEmpty()&&pc.getType().equals(mapped)&&pc.getAmount()==1,"Grim native converter lost "+actual+" raw="+raw+" -> "+pc);
      var use=c.getOrDefault(DataComponents.USE_EFFECTS,UseEffects.DEFAULT);
      var pe=pc.getComponentOr(ComponentTypes.USE_EFFECTS,null);
      req(Math.abs(use.speedMultiplier()-(pe==null?.2f:pe.getSpeedMultiplier()))<.00001,"use speed mismatch");
      System.out.println("R136_NATIVE_CHARGE_PASS type="+pc.getType().getName()+" count="+pc.getAmount()+" nativeUseSpeed="+use.speedMultiplier()+" peUseSpeed="+(pe==null?.2f:pe.getSpeedMultiplier()));
      var patched=new ItemStack(EventItems.CHARGE,7);patched.set(DataComponents.CUSTOM_NAME,Component.literal("Native trial"));patched.set(DataComponents.USE_EFFECTS,new UseEffects(false,false,.4f));
      var converted=conv.fromFabricItemStack(patched); var pe2=converted.getComponentOr(ComponentTypes.USE_EFFECTS,null);
      req(converted.getAmount()==7 && converted.getType().equals(mapped)&&converted.hasComponent(ComponentTypes.CUSTOM_NAME)&&pe2!=null&&Math.abs(pe2.getSpeedMultiplier()-.4f)<.00001,"component patch lost");
      req(conv.fromFabricItemStack(ItemStack.EMPTY).isEmpty(),"empty behavior changed");
      var apple=conv.fromFabricItemStack(new ItemStack(Items.GOLDEN_APPLE,3));
      req(apple.getType().getName().toString().equals("minecraft:golden_apple")&&apple.getAmount()==3&&apple.hasComponent(ComponentTypes.CONSUMABLE),"vanilla behavior changed");
      int all=0; for(var i:BuiltInRegistries.ITEM){var stack=new ItemStack(i);var name=BuiltInRegistries.ITEM.getKey(i);if(name.getNamespace().equals("minecraft") || !PacketEventsItemRegistryBridge.canIssue(stack))continue;var x=conv.fromFabricItemStack(stack);req(!x.isEmpty()&&x.getType().getName().toString().equals(name.toString()),"lost native item "+name);all++;}
      System.out.println("R136_NATIVE_ITEMS_PASS mapped="+all+" componentPatch=true empty=true vanillaConsumable=true");
    } catch(Throwable t){System.err.println("R136_FAIL "+t); t.printStackTrace();}finally{s.halt(false);}
  });}
}