package me.copimine.fabric.narcotics;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.world.item.ItemStack;
import io.netty.buffer.Unpooled;
import me.copimine.fabric.artifacts.Artifacts;
public final class ItemCodecTrial115 implements DedicatedServerModInitializer {
 @Override public void onInitializeServer(){ServerLifecycleEvents.SERVER_STARTED.register(server->{try{
  var out=java.nio.file.Path.of("qa-wire-catalog");java.nio.file.Files.createDirectories(out);
  var registryCounter=new java.util.concurrent.atomic.AtomicInteger();
  net.minecraft.core.RegistrySynchronization.packRegistries(net.minecraft.resources.RegistryOps.create(net.minecraft.nbt.NbtOps.INSTANCE,server.registryAccess()),server.registryAccess(),java.util.Set.of(),(key,entries)->{
   var buf=new net.minecraft.network.FriendlyByteBuf(Unpooled.buffer());net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket.STREAM_CODEC.encode(buf,new net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket(key,entries));byte[] bytes=new byte[buf.readableBytes()];buf.readBytes(bytes);buf.release();try{java.nio.file.Files.write(out.resolve("registry-"+registryCounter.getAndIncrement()+".bin"),bytes);}catch(java.io.IOException e){throw new RuntimeException(e);}
  });
  var tags=new net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket(net.minecraft.tags.TagNetworkSerialization.serializeTagsToNetwork(server.registries()));
  var tagBuf=Unpooled.buffer();net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket.STREAM_CODEC.encode(tagBuf,tags);byte[] tagBytes=new byte[tagBuf.readableBytes()];tagBuf.readBytes(tagBytes);tagBuf.release();java.nio.file.Files.write(out.resolve("tags.bin"),tagBytes);
  var all=new java.util.LinkedHashMap<String,net.minecraft.world.item.Item>();
  all.putAll(NarcoticsModule.ITEMS);all.putAll(Artifacts.ITEMS); int n=0;
  for(var row:all.entrySet()){
    ItemStack src=new ItemStack(row.getValue(),row.getValue() instanceof NarcoticsModule.DrugItem?4:1);
    var p=new ClientboundSetPlayerInventoryPacket(4,src);
    var b=new RegistryFriendlyByteBuf(Unpooled.buffer(),server.registryAccess());
    ClientboundSetPlayerInventoryPacket.STREAM_CODEC.encode(b,p);
    byte[] wire=new byte[b.readableBytes()];b.getBytes(b.readerIndex(),wire);
    var decoded=ClientboundSetPlayerInventoryPacket.STREAM_CODEC.decode(b);
    if(decoded.slot()!=4||!ItemStack.matches(src,decoded.contents())||b.readableBytes()!=0)throw new AssertionError(row.getKey());
    if(row.getValue() instanceof NarcoticsModule.DrugItem)System.out.println("R115_ITEM "+row.getKey()+" raw="+BuiltInRegistries.ITEM.getId(row.getValue())+" bytes="+java.util.HexFormat.of().formatHex(wire));
    java.nio.file.Files.write(out.resolve("item-"+row.getKey()+".bin"),wire);b.release();n++;
  }
  if(n!=55)throw new AssertionError("Expected 55 existing items: "+n);
  System.out.println("ITEM_CODEC115 PASS native inventory packet roundtrip items="+n+" registries="+registryCounter.get());server.halt(false);
 }catch(Throwable e){e.printStackTrace();System.exit(1);}});}
}
