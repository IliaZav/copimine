package me.copimine.fabric.anticheat;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.world.level.block.Block;
import io.netty.buffer.Unpooled;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import ac.grim.grimac.utils.collisions.CollisionData;
/** Probe only, never installed on production. Actual original Grim and PacketEvents APIs. */
public final class BlockProbe119 implements DedicatedServerModInitializer {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 int t;
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{if(++t!=8)return;try{
    check("127.0.0.1".equals(s.getLocalIp())&&java.nio.file.Files.exists(java.nio.file.Path.of("loopback-fixture.marker")),"lab only");
    NativeServiceBlockRegistry.install(s);int count=0;
    for(String name:NativeServiceBlockRegistry.ALLOWED){
      var b=BuiltInRegistries.BLOCK.getValue(Identifier.parse(name));var state=b.defaultBlockState();int raw=Block.getId(state);
      var p=new BlockPos(145+count,85,145);var packet=new ClientboundBlockUpdatePacket(p,state);
      var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),s.registryAccess());
      ClientboundBlockUpdatePacket.STREAM_CODEC.encode(buf,packet);
      var wrapper=PacketWrapper.createDummyWrapper(ClientVersion.V_26_4);wrapper.setBuffer(buf);
      check(BlockPos.of(wrapper.readLong()).equals(p),"position decode");
      var pe=WrappedBlockState.read(wrapper);
      check(pe.getGlobalId()==raw&&pe.toString().equals(name)&&buf.readableBytes()==0,"native PE block state decode "+name);
      var collision=CollisionData.getData(pe.getType()).getMovementCollisionBox(null,ClientVersion.V_26_4,pe,0,0,0);
      check(collision.isFullBlock(),"Grim prediction differs from native full cube "+name);
      check(pe.getType().isRequiresCorrectTool()==state.requiresCorrectToolForDrops()&&pe.getType().getHardness()==state.getDestroySpeed(s.overworld(),p),"hardness/tool mapping mismatch");
      var back=new RegistryFriendlyByteBuf(Unpooled.buffer(),s.registryAccess());wrapper.setBuffer(back);wrapper.writeLong(p.asLong());WrappedBlockState.write(wrapper,pe);
      var decoded=ClientboundBlockUpdatePacket.STREAM_CODEC.decode(back);
      check(decoded.getBlockState().equals(state)&&decoded.getPos().equals(p)&&back.readableBytes()==0,"native roundtrip "+name);
      buf.release();back.release();count++;
      System.out.println("R119_BLOCK_ROUNDTRIP "+name+" nativeState="+raw+" grimFullCube=true");
    }
    check(count==3,"3 service blocks expected");
    System.out.println("R119_BLOCK_PROBE PASS nativeBlockStates=3 vanillaMapVerified=true GrimCollisionExact=true");
 }catch(Throwable failure){failure.printStackTrace();System.out.println("R119_BLOCK_PROBE_FAIL "+failure);}finally{s.halt(false);}});}
}
