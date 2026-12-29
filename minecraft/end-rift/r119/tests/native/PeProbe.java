package qa;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import io.netty.buffer.Unpooled;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.util.mappings.IRegistry;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.util.mappings.IRegistryHolder;
import me.copimine.fabric.anticheat.PacketEventsItemRegistryBridge;
public final class PeProbe implements DedicatedServerModInitializer {
 int t=0; public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{ if(++t!=8)return;
   try {
    var ver=PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();var reg=PacketEventsItemRegistryBridge.registry();
    IRegistryHolder holder=(key,version)->key.equals(reg.getRegistryKey())?reg:null;
    int n=0,protos=0,blockedBlocks=0;
    for(var item:BuiltInRegistries.ITEM){var id=BuiltInRegistries.ITEM.getKey(item);if(id.getNamespace().equals("minecraft"))continue;if(reg.getById(ver,BuiltInRegistries.ITEM.getId(item))==null){if(!(item instanceof net.minecraft.world.item.BlockItem)||me.copimine.fabric.anticheat.PacketEventsBridgeBootstrap.canIssue(new ItemStack(item)))throw new AssertionError("unsafe unsupported item "+id);blockedBlocks++;continue;}
     ItemStack src=new ItemStack(item,item.getDefaultMaxStackSize()>=4?4:1);if(!me.copimine.fabric.anticheat.PacketEventsBridgeBootstrap.canIssue(src))throw new AssertionError("issuance blocked "+id);
     for(boolean named:new boolean[]{false,true}){
      if(named)src.set(DataComponents.CUSTOM_NAME,Component.literal("Native QA"));
      var b=new net.minecraft.network.RegistryFriendlyByteBuf(Unpooled.buffer(),s.registryAccess());ClientboundSetPlayerInventoryPacket.STREAM_CODEC.encode(b,new ClientboundSetPlayerInventoryPacket(4,src));
      var wrap=PacketWrapper.createDummyWrapper(ver);wrap.setRegistryHolder(holder);wrap.setBuffer(b);if(wrap.readVarInt()!=4)throw new AssertionError("slot");var out=wrap.readItemStack();
      if(out.getAmount()!=src.getCount()||!out.getType().getName().toString().equals(id.toString())||b.readableBytes()!=0||out.getType().getMaxAmount()!=src.getMaxStackSize()||out.getType().getMaxDurability()!=src.getMaxDamage())throw new AssertionError(id+" mismatch");
      if(!named) {if(out.getType().getComponents(ver).getKeys().size()!=item.components().size())throw new AssertionError(id+" default components size");protos++;}
      var result=new net.minecraft.network.RegistryFriendlyByteBuf(Unpooled.buffer(),s.registryAccess());wrap.setBuffer(result);wrap.writeVarInt(4);wrap.writeItemStack(out);var decoded=ClientboundSetPlayerInventoryPacket.STREAM_CODEC.decode(result);if(!ItemStack.matches(src,decoded.contents())||result.readableBytes()!=0)throw new AssertionError("native roundtrip "+id);b.release();result.release();n++;
     }
    }
    var wrap=PacketWrapper.createDummyWrapper(ver);wrap.setRegistryHolder(holder);var unknown=Unpooled.buffer();wrap.setBuffer(unknown);wrap.writeVarInt(1);wrap.writeVarInt(100000);wrap.writeVarInt(0);wrap.writeVarInt(0);boolean denied=false;try{wrap.readItemStack();}catch(IllegalArgumentException ex){denied=true;}unknown.release();if(!denied)throw new AssertionError("unregistered raw ID accepted");
    System.out.println("R115_PE_PASS all_native_types="+protos+" packets="+n+" unsupported_block_items="+blockedBlocks+" unknownRejected=true");
   }catch(Throwable e){System.err.println("R115_PE_FAILURE "+e);e.printStackTrace();}finally{s.halt(false);}
 });}
}
