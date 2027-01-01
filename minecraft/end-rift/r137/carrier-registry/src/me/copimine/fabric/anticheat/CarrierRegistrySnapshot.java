package me.copimine.fabric.anticheat;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import me.copimine.fabric.RiftMobs;

/** Native W1 mob type and unscaled geometry. No player or position information is sampled. */
public final class CarrierRegistrySnapshot implements DedicatedServerModInitializer {
 public static final String NAME="copimine:rift_carrier";
 public record Row(int rawId,float baseWidth,float baseHeight,int updateInterval){}
 private static volatile Row row;
 public static Row current(){return row;}
 static boolean version(String id,String expected){return FabricLoader.getInstance().getModContainer(id).map(m->m.getMetadata().getVersion().getFriendlyString().equals(expected)).orElse(false);}
 public static boolean supported(){return version("minecraft","26.4")&&version("packetevents","2.15.2+15c3cc2-SNAPSHOT")&&version("grimac","2.3.76-6fa07ea");}
 @Override public void onInitializeServer(){
  if(!supported())return;
  ServerLifecycleEvents.SERVER_STARTED.register(s->{
   var nativeType=RiftMobs.CARRIER;
   var nativeRegistry=BuiltInRegistries.ENTITY_TYPE;
   var dimensions=nativeType.getDimensions();
   if(!NAME.equals(nativeRegistry.getKey(nativeType).toString())||nativeRegistry.getId(nativeType)<0||
       dimensions.fixed()||dimensions.width()!=.65f||dimensions.height()!=2.9f||nativeType.updateInterval()!=1)
      throw new IllegalStateException("CopiMine carrier definition no longer matches certified native geometry");
   row=new Row(nativeRegistry.getId(nativeType),dimensions.width(),dimensions.height(),nativeType.updateInterval());
   System.out.println("COPIMINE_PE_CARRIER_GEOMETRY_READY native dimensions="+dimensions.width()+"x"+dimensions.height()+" interval="+nativeType.updateInterval());
  });
  ServerLifecycleEvents.SERVER_STOPPED.register(s->row=null);
 }
}
