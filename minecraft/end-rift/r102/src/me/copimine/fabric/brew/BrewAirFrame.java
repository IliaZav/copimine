package me.copimine.fabric.brew;
import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Visible nearby surface geometry + personal breathing-zone value; never sends recipe, owner or inventory. */
public record BrewAirFrame(String dimension,int local,List<Mark> marks,List<Puff> puffs) implements CustomPacketPayload {
 public record Mark(long pos,byte face,byte layer,int block){}
 public record Puff(long pos,byte level){}
 public static final Type<BrewAirFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","workshop_air"));
 public static final int MARKS=56, PUFFS=16;
 public static final StreamCodec<RegistryFriendlyByteBuf,BrewAirFrame> CODEC=StreamCodec.of(BrewAirFrame::write,BrewAirFrame::read);
 public Type<? extends CustomPacketPayload> type(){return ID;}
 static void write(RegistryFriendlyByteBuf b,BrewAirFrame f){b.writeUtf(f.dimension,128);b.writeByte(f.local);
  b.writeVarInt(f.marks.size());for(var m:f.marks){b.writeLong(m.pos);b.writeByte(m.face);b.writeByte(m.layer);b.writeVarInt(m.block);}
  b.writeVarInt(f.puffs.size());for(var p:f.puffs){b.writeLong(p.pos);b.writeByte(p.level);}}
 static BrewAirFrame read(RegistryFriendlyByteBuf b){String d=b.readUtf(128);int v=b.readUnsignedByte(),n=b.readVarInt();
  if(n<0||n>MARKS)throw new IllegalArgumentException("surface count");var m=new ArrayList<Mark>(n);
  for(int i=0;i<n;i++){long pos=b.readLong();byte face=b.readByte(),a=b.readByte();int block=b.readVarInt();if(face<0||face>5||a<1||a>7||block<0)throw new IllegalArgumentException("surface");m.add(new Mark(pos,face,a,block));}
  n=b.readVarInt();if(n<0||n>PUFFS)throw new IllegalArgumentException("puff count");var p=new ArrayList<Puff>(n);
  for(int i=0;i<n;i++)p.add(new Puff(b.readLong(),b.readByte()));return new BrewAirFrame(d,v,List.copyOf(m),List.copyOf(p));}
}
