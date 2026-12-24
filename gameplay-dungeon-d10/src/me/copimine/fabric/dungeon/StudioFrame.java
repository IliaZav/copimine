package me.copimine.fabric.dungeon;
import com.google.gson.Gson;
import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
/** Bounded server-to-client editor snapshot. Every edit remains a checked native command. */
public record StudioFrame(String json) implements CustomPacketPayload {
 public static final Type<StudioFrame> ID=new Type<>(net.minecraft.resources.Identifier.fromNamespaceAndPath("copimine_dungeon_studio","snapshot_v1"));
 public static final StreamCodec<RegistryFriendlyByteBuf,StudioFrame> CODEC=CustomPacketPayload.codec((p,b)->b.writeUtf(p.json,32767),b->new StudioFrame(b.readUtf(32767)));
 static final Gson JSON=new Gson();
 public StudioFrame{if(json==null||json.length()>32767)throw new IllegalArgumentException("snapshot size");}
 public Type<StudioFrame> type(){return ID;}
 public static class Init implements ModInitializer {public void onInitialize(){PayloadTypeRegistry.clientboundPlay().register(ID,CODEC);}}
 public record Area(String name,String kind,int x1,int y1,int z1,int x2,int y2,int z2,boolean enabled,String arenaRole){}
 public record MobWave(String area,String spawn,String mob,int count,double hp,double damage,double speed){}
 public record Room(String id,String room,String trigger,String entrance,String exit,String gate,int cap,List<MobWave> waves,String reward,int rewardX,int rewardY,int rewardZ,boolean published){}
 public record Spawn(String mob,int x,int y,int z){}
 public record Item(int slot,String id,int count){}
 public record Data(String dimension,List<Area> areas,List<Room> rooms,String selected,List<Area> cloneBoxes,String nonce,boolean undo,
                    List<Spawn> spawns,List<Item> items,String chest,String notice,boolean open){}
 public static StudioFrame encode(Data d){return new StudioFrame(JSON.toJson(d));}
 public Data decode(){
   var d=JSON.fromJson(json,Data.class);
   if(d==null||d.dimension==null||d.areas==null||d.areas.size()>160||d.rooms==null||d.rooms.size()>24||d.cloneBoxes==null||d.cloneBoxes.size()>32
      ||d.spawns==null||d.spawns.size()>64||d.items==null||d.items.size()>54||d.selected==null||d.nonce==null||d.notice==null||d.chest==null)
     throw new IllegalArgumentException("Malformed studio snapshot");
   return d;
 }
}
