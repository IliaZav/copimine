package qa;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
public final class NativeItemServer implements DedicatedServerModInitializer {
 int t=0,stage=0,start=0;boolean seen=false,authReported=false;java.util.UUID uuid;
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{
   t++;var p=s.getPlayerList().getPlayerByName("LabPlayer");
   if(p==null){if(seen){seen=false;authReported=false;System.out.println("NATIVE_ITEM disconnected stage="+stage);}return;}
   if(!seen){seen=true;start=t;System.out.println("NATIVE_ITEM joined stage="+stage);}
   if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return;
   if(!authReported){authReported=true;p.sendSystemMessage(net.minecraft.network.chat.Component.literal("QA_NATIVE_AUTHENTICATED"));System.out.println("NATIVE_ITEM authenticated stage="+stage);}
   if(t-start<100)return;
   if(stage==0){
    p.getInventory().clearContent();var id=Identifier.fromNamespaceAndPath("copimine","narcotic_girion");var it=BuiltInRegistries.ITEM.getValue(id);if(it==null)throw new AssertionError(id);
    p.getInventory().setItem(4,new ItemStack(it,4));p.inventoryMenu.broadcastChanges();s.getPlayerList().saveAll();stage=1;System.out.println("NATIVE_ITEM given girion=4");
   }else if(stage==1&&t-start>=400){System.out.println("NATIVE_ITEM connected with girion after give="+p.getInventory().getItem(4).getCount());}
 });}
}
