package qa;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.network.chat.Component;
import me.copimine.fabric.anticheat.PacketEventsBridgeBootstrap;

/** Real TCP fixture: legitimate survival placement and empty-hand break of each service block. */
public final class NativeItemServer implements DedicatedServerModInitializer{
 static final String[] IDS={"bank_terminal","election_tribune","artifact_shop_counter"};
 int t,stage,start,ready;boolean seen,authReported,prepared;
 static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
 static BlockPos target(int i){return new BlockPos(144+i,85,145);}
 static net.minecraft.world.item.Item item(int i){return BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("copimine",IDS[i]));}
 static net.minecraft.world.level.block.Block block(int i){return BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("copimine",IDS[i]));}
 void inventory(net.minecraft.server.level.ServerPlayer p,int expected){
  for(int i=0;i<3;i++){var stack=p.getInventory().getItem(i);ok(stack.is(item(i))&&stack.getCount()==expected,"slot "+i+" expected "+expected+" actual "+stack);}
 }
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{try{
   if(!"127.0.0.1".equals(s.getLocalIp())||!Files.exists(Path.of("loopback-fixture.marker")))throw new AssertionError("lab only");
   t++;var p=s.getPlayerList().getPlayerByName("LabPlayer");if(p==null){if(seen){seen=false;authReported=false;System.out.println("NATIVE_ITEM disconnected stage="+stage);}return;}
   if(!seen){seen=true;start=t;System.out.println("NATIVE_ITEM joined stage="+stage);}
   if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return;
   if(!authReported){authReported=true;p.sendSystemMessage(Component.literal("QA_NATIVE_AUTHENTICATED"));System.out.println("NATIVE_ITEM authenticated stage="+stage);}
   var w=p.level();
   if(stage==0&&!prepared){
    var cp=new BlockPos(145,84,145);w.setChunkForced(cp.getX()>>4,cp.getZ()>>4,true);
    for(int x=140;x<=150;x++)for(int z=142;z<=151;z++){w.setBlockAndUpdate(new BlockPos(x,84,z),Blocks.STONE.defaultBlockState());for(int y=85;y<89;y++)w.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());}
    p.connection.teleport(145.5,85,147.5,180,28);ready=t;prepared=true;return;
   }
   if(stage==0&&t-ready>=40){
    p.getInventory().clearContent();
    for(int i=0;i<3;i++){
     ok(PacketEventsBridgeBootstrap.canIssue(new ItemStack(item(i))),"native grant still denied "+IDS[i]);
     s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"give LabPlayer copimine:"+IDS[i]+" 2");
    }
    inventory(p,2);p.inventoryMenu.broadcastChanges();p.sendSystemMessage(Component.literal("QA_BLOCK_ITEMS_READY"));stage=1;ready=t;
    System.out.println("NATIVE_ITEM given=3x2 ordinary_player=true through_vanilla_give=true");
   }
   if(stage==1){
    ok(t-ready<400,"placement timeout");
    boolean all=true;for(int i=0;i<3;i++)all&=w.getBlockState(target(i)).is(block(i));
    if(all){
     inventory(p,1);for(int i=0;i<3;i++){var pos=target(i);
      ok(!w.noBlockCollision(p,new AABB(pos.getX()+.1,pos.getY()+.1,pos.getZ()+.1,pos.getX()+.9,pos.getY()+.9,pos.getZ()+.9)),"native collision missing "+IDS[i]);
     }
     stage=2;ready=t;p.sendSystemMessage(Component.literal("QA_BLOCK_PLACED"));
     System.out.println("NATIVE_BLOCK_PLACEMENT PASS real_world=3 paid_inventory=3 native_full_collision=3");
    }
   }else if(stage==2){
    ok(t-ready<2000,"breaking timeout");
    boolean all=true;for(int i=0;i<3;i++)all&=w.getBlockState(target(i)).isAir();
    if(all){
     inventory(p,1);
     for(int i=0;i<3;i++){var pos=target(i);ok(w.noBlockCollision(p,new AABB(pos.getX()+.1,pos.getY()+.1,pos.getZ()+.1,pos.getX()+.9,pos.getY()+.9,pos.getZ()+.9)),"broken collision remains");}
     int drops=w.getEntitiesOfClass(ItemEntity.class,new AABB(140,83,142,151,90,152),e->Arrays.stream(IDS).anyMatch(id->BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).getPath().equals(id))).size();
     ok(drops==0,"empty-hand required-tool break changed drops");
     s.getPlayerList().saveAll();stage=3;p.sendSystemMessage(Component.literal("QA_BLOCK_DONE"));
     System.out.println("NATIVE_BLOCK_BREAK PASS actual_air=3 collision_removed=3 original_required_tool_no_drop=true");
    }
   }else if(stage==3&&t-start>=20&&!p.getInventory().getItem(0).isEmpty()){
    inventory(p,1);
    // Initial connection remains for a short time after done; the client decides when to disconnect.
    if(t-start<100){p.sendSystemMessage(Component.literal("QA_BLOCK_REJOIN_DONE"));System.out.println("NATIVE_BLOCK_REJOIN PASS exact_saved_inventory=3x1");}
   }
 }catch(Throwable failure){failure.printStackTrace();System.out.println("NATIVE_BLOCK_FAIL "+failure);s.halt(false);}});}
}
