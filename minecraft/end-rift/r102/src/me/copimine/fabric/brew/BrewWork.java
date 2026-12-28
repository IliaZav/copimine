package me.copimine.fabric.brew;
import net.minecraft.core.BlockPos;import net.minecraft.network.RegistryFriendlyByteBuf;import net.minecraft.network.codec.StreamCodec;import net.minecraft.network.protocol.common.custom.CustomPacketPayload;import net.minecraft.resources.Identifier;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.animal.golem.CopperGolem;import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
/** No clientbound cue can perform work: receipts and inventories are server authoritative. One packet per nearby observed action. */
public record BrewWork(int entity,int action,BlockPos station,long start,int length,int tint) implements CustomPacketPayload{
 public static final Type<BrewWork> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","brew_worker"));
 public static final int CANCEL=0,STIR=1,VALVE_OPEN=2,VALVE_CLOSE=3,PRESS=4,POUR=5,LOAD=6,BOTTLE=7,SCRAPE=8;
 // Longest legitimate motion is a 38-tick valve turn at the minimum heavy-smoke speed.
 public static final int MAX_MOTION_TICKS=120;
 public static final StreamCodec<RegistryFriendlyByteBuf,BrewWork> CODEC=StreamCodec.of((b,f)->{b.writeVarInt(f.entity);b.writeByte(f.action);b.writeBlockPos(f.station);b.writeVarLong(f.start);b.writeByte(Math.clamp(f.length,1,MAX_MOTION_TICKS));b.writeInt(f.tint);},b->new BrewWork(b.readVarInt(),b.readUnsignedByte(),b.readBlockPos(),b.readVarLong(),Math.clamp(b.readUnsignedByte(),1,MAX_MOTION_TICKS),b.readInt()&0xffffff));
 public Type<? extends CustomPacketPayload> type(){return ID;}
 static void send(ServerLevel w,CopperGolem g,BlockPos at,int op,int ticks,int tint){var frame=new BrewWork(g.getId(),op,at,w.getGameTime(),ticks,tint);for(var p:w.players())if(p.distanceToSqr(g)<48*48&&ServerPlayNetworking.canSend(p,ID))ServerPlayNetworking.send(p,frame);}
}
