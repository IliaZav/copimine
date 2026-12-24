package me.copimine.fabric.event;
import java.lang.invoke.*;import me.copimine.fabric.RiftMobs;import net.fabricmc.loader.api.FabricLoader;import net.minecraft.server.level.ServerPlayer;
/** Optional exact-version companion. Never creates a vanilla replacement or touches terrain on its own. */
final class EchoCoverBridge{
 private static boolean checked;private static MethodHandle tick;
 static void tick(RiftMobs.Echo e,ServerPlayer p,boolean delayedThreat){
  if(!checked){checked=true;var loader=FabricLoader.getInstance();if(loader.isModLoaded("copimine_echo_cover")){try{
   var type=Class.forName("me.copimine.waves.echo.EchoCoverPlay");tick=MethodHandles.publicLookup().findStatic(type,"tickControlled",MethodType.methodType(void.class,RiftMobs.Echo.class,ServerPlayer.class,boolean.class));
  }catch(ReflectiveOperationException err){System.err.println("[CopiMine] VII terrain disabled: matching EchoCover companion not installed.");}}}
  if(tick!=null)try{tick.invokeExact(e,p,delayedThreat);}catch(Throwable ex){tick=null;System.err.println("[CopiMine] VII terrain disabled; owned blocks time out: "+ex.getClass().getSimpleName());}
 }
}
