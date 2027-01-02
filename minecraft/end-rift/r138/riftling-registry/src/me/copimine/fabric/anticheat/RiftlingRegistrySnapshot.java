package me.copimine.fabric.anticheat;
import java.util.Map;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import me.copimine.fabric.RiftMobs;

/** Native identity and base dimensions of the three exact Riftling registry types. */
public final class RiftlingRegistrySnapshot implements DedicatedServerModInitializer {
 public record Row(String name,int rawId,float baseWidth,float baseHeight,int updateInterval){}
 private static volatile Map<String,Row> rows=Map.of();
 public static Map<String,Row> current(){return rows;}
 public static boolean supported(){return CarrierRegistrySnapshot.supported();}
 private static Row certify(String key,EntityType<RiftMobs.Riftling> type,float width,float height){
   var reg=BuiltInRegistries.ENTITY_TYPE;var size=type.getDimensions();int id=reg.getId(type);
   if(!key.equals(reg.getKey(type).toString())||id<0||size.fixed()||size.width()!=width||size.height()!=height||type.updateInterval()!=1)
     throw new IllegalStateException("Riftling definition changed: "+key);
   return new Row(key,id,size.width(),size.height(),type.updateInterval());
 }
 @Override public void onInitializeServer(){
  if(!supported())return;
  ServerLifecycleEvents.SERVER_STARTED.register(s->{
   Row e=certify("copimine:rift_ender",RiftMobs.RIFT_ENDER,.65f,2.6f);
   Row p=certify("copimine:rift_spider",RiftMobs.RIFT_SPIDER,1.2f,1f);
   Row k=certify("copimine:rift_skeleton",RiftMobs.RIFT_SKELETON,.65f,2f);
   if(e.rawId()==p.rawId()||e.rawId()==k.rawId()||p.rawId()==k.rawId())throw new IllegalStateException("duplicate Riftling registry id");
   rows=Map.of(e.name(),e,p.name(),p,k.name(),k);
   System.out.println("COPIMINE_PE_RIFTLING_GEOMETRY_READY "+rows.values());
  });
  ServerLifecycleEvents.SERVER_STOPPED.register(s->rows=Map.of());
 }
}
