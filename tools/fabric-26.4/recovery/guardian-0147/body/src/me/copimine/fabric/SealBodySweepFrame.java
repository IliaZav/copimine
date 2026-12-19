package me.copimine.fabric;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** A short, body-attached strike, separate from the rare summoned ground hammer. */
public record SealBodySweepFrame(long generation,long castId,long startTick,int bossId,byte mode,
        String dimension,double x,double feet,double z,double heading,int side) implements CustomPacketPayload {
    public static final byte START=0,CLEAR=1;
    public static final Type<SealBodySweepFrame> TYPE=new Type<>(Identifier.fromNamespaceAndPath("copimine","seal_body_sweep_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SealBodySweepFrame> CODEC=
        StreamCodec.ofMember(SealBodySweepFrame::write,SealBodySweepFrame::read);
    public SealBodySweepFrame {
        if(generation<=0||castId<=0||startTick<0||bossId<=0||(mode!=START&&mode!=CLEAR)||(side!=1&&side!=-1)||
           dimension==null||dimension.length()>128||!dimension.contains(":")||Identifier.tryParse(dimension)==null||
           !bound(x,30_000_000)||!bound(z,30_000_000)||!bound(feet,4096)||!bound(heading,Math.PI))
            throw new IllegalArgumentException("Invalid Last Seal body limb sweep");
    }
    private static boolean bound(double x,double m){return Double.isFinite(x)&&Math.abs(x)<=m;}
    @Override public Type<SealBodySweepFrame> type(){return TYPE;}
    public SealBodySweepFrame clear(){return new SealBodySweepFrame(generation,castId,startTick,bossId,CLEAR,dimension,x,feet,z,heading,side);}
    private void write(RegistryFriendlyByteBuf out){
        out.writeVarLong(generation);out.writeVarLong(castId);out.writeVarLong(startTick);out.writeVarInt(bossId);
        out.writeByte(mode);out.writeUtf(dimension,128);out.writeDouble(x);out.writeDouble(feet);out.writeDouble(z);out.writeDouble(heading);out.writeByte(side);
    }
    private static SealBodySweepFrame read(RegistryFriendlyByteBuf in){
        try{return new SealBodySweepFrame(in.readVarLong(),in.readVarLong(),in.readVarLong(),in.readVarInt(),in.readByte(),in.readUtf(128),
              in.readDouble(),in.readDouble(),in.readDouble(),in.readDouble(),in.readByte());}
        catch(IllegalArgumentException ex){throw new DecoderException("Invalid body sweep lease",ex);}
    }
}
