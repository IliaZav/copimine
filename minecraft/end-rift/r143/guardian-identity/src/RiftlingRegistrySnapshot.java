package me.copimine.fabric.anticheat;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import me.copimine.fabric.RiftMobs;

/** Native identity and base dimensions for audited ordinary living actors only. Dynamic and structural actors remain untouched. */
public final class RiftlingRegistrySnapshot implements DedicatedServerModInitializer {
 public record Row(String name,int rawId,float baseWidth,float baseHeight,int updateInterval){}
 private static volatile Map<String,Row> rows=Map.of();
 public static Map<String,Row> current(){return rows;}
 public static boolean supported(){return CarrierRegistrySnapshot.supported();}
 private static Row certify(String key,EntityType<? extends net.minecraft.world.entity.LivingEntity> type,float width,float height){
   var reg=BuiltInRegistries.ENTITY_TYPE;var size=type.getDimensions();int id=reg.getId(type);
   if(!key.equals(reg.getKey(type).toString())||id<0||size.fixed()||size.width()!=width||size.height()!=height||type.updateInterval()!=1)
     throw new IllegalStateException("Rift living definition changed: "+key);
   return new Row(key,id,size.width(),size.height(),type.updateInterval());
 }
 @Override public void onInitializeServer(){
  if(!supported())return;
  ServerLifecycleEvents.SERVER_STARTED.register(s->{
   var approved=List.of(
    certify("copimine:rift_ender",RiftMobs.RIFT_ENDER,.65f,2.6f),
    certify("copimine:rift_spider",RiftMobs.RIFT_SPIDER,1.2f,1f),
    certify("copimine:rift_skeleton",RiftMobs.RIFT_SKELETON,.65f,2f),
    certify("copimine:riftling",RiftMobs.RIFTLING,.8f,1.5f),
    certify("copimine:rift_warden",RiftMobs.WARDEN,1f,2.9f),
    certify("copimine:rift_marksman",RiftMobs.MARKSMAN,.65f,2.1f),
    certify("copimine:rift_archmage",RiftMobs.ARCHMAGE,.65f,2f),
    certify("copimine:spire_harbinger",RiftMobs.HARBINGER,.8f,3.4f),
    certify("copimine:fog_shade",RiftMobs.SHADE,.6f,1.9f),
    certify("copimine:rift_guardian",RiftMobs.GUARDIAN,2.6f,5f));
   var map=new LinkedHashMap<String,Row>();var ids=new HashSet<Integer>();
   for(var row:approved)if(map.putIfAbsent(row.name(),row)!=null||!ids.add(row.rawId()))
     throw new IllegalStateException("duplicate Rift living registry id");
   GuardianPacketState.certify();
   rows=Collections.unmodifiableMap(map);
   System.out.println("COPIMINE_PE_RIFTLING_GEOMETRY_READY "+rows.values());
  });
  ServerLifecycleEvents.SERVER_STOPPED.register(s->rows=Map.of());
 }
}
