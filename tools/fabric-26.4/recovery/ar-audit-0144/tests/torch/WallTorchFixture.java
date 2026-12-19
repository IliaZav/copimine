package me.copimine.fabric.test;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import me.copimine.fabric.artifacts.Artifacts;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class WallTorchFixture implements DedicatedServerModInitializer {
 boolean done;
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.test.wallTorch"))throw new IllegalStateException();ServerTickEvents.END_SERVER_TICK.register(this::test);}
 private static void must(boolean v,String s){if(!v)throw new AssertionError(s);}
 private void test(MinecraftServer s){
  if(done||s.getTickCount()<25)return;done=true;
  try {
   var w=s.overworld();w.getChunk(0,0);
   var wall=new BlockPos(5,73,4);var onWall=wall.east();
   w.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
   w.setBlockAndUpdate(onWall,Blocks.AIR.defaultBlockState());
   w.setBlockAndUpdate(onWall.below(),Blocks.AIR.defaultBlockState());
   var profile=new GameProfile(UUID.fromString("ff761765-f2d7-469a-ade5-fc3ab42aac42"),"TorchWitness");
   var cookie=CommonListenerCookie.createInitial(profile,false);
   var p=new ServerPlayer(s,w,profile,cookie.clientInformation());
   var con=new Connection(PacketFlow.SERVERBOUND);var ch=new EmbeddedChannel(con);
   s.getPlayerList().placeNewPlayer(con,p,cookie);
   p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());p.snapTo(7.5,73,4.5,0,0);p.setOnGround(true);
   var tool=Artifacts.ITEMS.get("infinite_torch");
   p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(tool));
   var ctx=new UseOnContext(p,InteractionHand.MAIN_HAND,new BlockHitResult(new Vec3(6,73.5,4.5),Direction.EAST,wall,false));
   w.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
   must(!tool.useOn(ctx).consumesAction()&&w.getBlockState(onWall).isAir()&&!p.getCooldowns().isOnCooldown(p.getMainHandItem()),
      "unsupported placement must not change block or cooldown");
   w.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
   var result=tool.useOn(ctx);
   var placed=w.getBlockState(onWall);
   must(result.consumesAction()&&placed.is(Blocks.WALL_TORCH)&&placed.getValue(WallTorchBlock.FACING)==Direction.EAST,
       "INFINITE_TORCH_WALL_MISSING hit=EAST support=stone without floor result="+result+" state="+placed);
   must(p.getMainHandItem().is(tool)&&p.getMainHandItem().getCount()==1,"tool was consumed");
   must(p.getCooldowns().isOnCooldown(p.getMainHandItem()),"successful wall action bypassed cooldown");
   System.out.println("ARTIFACT_NATIVE_WALL_TORCH_PASS wall_facing=east no_floor=1 kept_item=1 cooldown=1 unsupported_denied=1");
  }catch(Throwable e){e.printStackTrace();System.err.println("ARTIFACT_NATIVE_WALL_TORCH_FAIL "+e);}
  finally{s.halt(false);}
 }
}
