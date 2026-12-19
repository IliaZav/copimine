package me.copimine.fabric.test;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Path;
import java.util.UUID;
import me.copimine.fabric.dungeon.*;
import me.copimine.fabric.artifacts.Artifacts;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

public final class GateOverlapFixture implements DedicatedServerModInitializer {
 static final Path FILE=Path.of("config/copimine/dungeon.layout");
 ServerPlayer p; EmbeddedChannel ch; int stage,clock,panels,emptied;
 boolean done; 
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.test.gateOverlap"))throw new IllegalStateException();ServerTickEvents.END_SERVER_TICK.register(this::test);}
 private static void must(boolean v,String s){if(!v)throw new AssertionError(s);}
 private void move(double x,double z){p.snapTo(x,70,z,0,0);p.setDeltaMovement(0,0,0);p.setOnGround(true);}
 private int count(MinecraftServer s){int q=0;for(int y=70;y<=76;y++)for(int x=5;x<=7;x++)if(s.overworld().getBlockState(new BlockPos(x,y,5)).is(RuneGate.PANEL))q++;return q;}
 private int run(MinecraftServer s,String cmd){
  int[] r={Integer.MIN_VALUE};
  s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withEntity(p).withCallback((ok,v)->r[0]=v),cmd);
  return r[0];
 }
 private void test(MinecraftServer s){
  if(done||s.getTickCount()<25)return;
  try {
   if(p!=null){p.connection.tick();while(ch.readOutbound()!=null){}}
   if(stage==0){
    var w=s.overworld();w.getChunk(0,0);
    for(int x=0;x<=10;x++)for(int z=0;z<=10;z++)w.setBlockAndUpdate(new BlockPos(x,69,z),Blocks.STONE.defaultBlockState());
    var prof=new GameProfile(UUID.fromString("ff761765-f2d7-469a-ade5-fc3ab42aac42"),"GateWitness");
    var cookie=CommonListenerCookie.createInitial(prof,false);
    p=new ServerPlayer(s,w,prof,cookie.clientInformation());
    var con=new Connection(PacketFlow.SERVERBOUND);ch=new EmbeddedChannel(con);
    s.getPlayerList().placeNewPlayer(con,p,cookie);
    p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());move(2.5,2.5);
    var a=Artifacts.ITEMS.get("infinite_torch");
    must(a!=null && run(s,"cmartifacts list")==Artifacts.ITEMS.size() && Artifacts.ITEMS.size()>=43,"artifact registry/list divergence");
    must(run(s,"cmartifacts give GateWitness infinite_torch")==1,"artifact give failed");
    must(p.getInventory().getContainerSize()>0&&java.util.stream.IntStream.range(0,p.getInventory().getContainerSize()).mapToObj(p.getInventory()::getItem).anyMatch(item->item.is(a)),"inventory did not get artifact");
    must(run(s,"cmartifacts give GateWitness nonexistent_item")==0,"unknown artifact not rejected");
    System.out.println("ARTIFACT_NATIVE_GIVE_PASS recognized=1 actual_inventory=1 invalid_rejected=1 registry="+Artifacts.ITEMS.size());
    stage=1;clock=s.getTickCount();return;
   }
   if(stage==1){
    move(2.5,2.5);if(count(s)!=21){must(s.getTickCount()-clock<100,"gate initial close did not finish, count="+count(s));return;}
    must(run(s,"cmdungeon gate open qa_overlap")==1,"actual operator open rejected");
    move(2.5,4.5);must(count(s)>0,"did not enter while opening");
    stage=2;clock=s.getTickCount();return;
   }
   if(stage==2){
    move(2.5,4.5);int current=count(s);
    if(current==0)emptied=1;
    if(s.getTickCount()-clock<105)return;
    must(emptied==1,"did not witness finished opening");
    must(current==21&&DungeonLayout.load(FILE).find(DungeonLayout.Kind.GATE,"qa_overlap").enabled(),"GATE_REENTRY_MISSED actually_open="+(current==0)+" panels="+current+" trigger_stayed_occupied");
    must(run(s,"cmdungeon gate open qa_overlap")==1,"reopen after trigger rejected");
    stage=3;clock=s.getTickCount();return;
   }
   move(2.5,4.5);if(s.getTickCount()-clock<85)return;
   must(count(s)==0&&!DungeonLayout.load(FILE).find(DungeonLayout.Kind.GATE,"qa_overlap").enabled(),"operator reopened consumed trigger but gate reclosed");
   System.out.println("DUNGEON_NATIVE_GATE_PASS real_panels=21 late_entry_closes=1 admin_reopen_holds=1 persisted=1");done=true;s.halt(false);
  }catch(Throwable e){e.printStackTrace();System.err.println("DUNGEON_NATIVE_GATE_FAIL "+e);done=true;s.halt(false);}
 }
}
