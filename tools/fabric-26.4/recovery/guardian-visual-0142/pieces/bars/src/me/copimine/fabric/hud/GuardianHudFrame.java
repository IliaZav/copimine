package me.copimine.fabric.hud;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Optional private encounter display data; not a new source of game authority. */
public record GuardianHudFrame(long generation,long time,int form,float hp,float max,int protection)
        implements CustomPacketPayload {
    public static final Type<GuardianHudFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","guardian_hud_v1"));
    public static final int OPEN=0,TRANSITION=1;

    public GuardianHudFrame {
        if(generation<=0||time<0||form<0||form>3||!Float.isFinite(hp)||!Float.isFinite(max)
                ||hp<=0||max<=0||hp>max||protection<OPEN||protection>TRANSITION){
            throw new IllegalArgumentException("Invalid Guardian HUD frame");
        }
    }
    GuardianHudFrame(RegistryFriendlyByteBuf b) {
        this(b.readLong(),b.readLong(),b.readUnsignedByte(),b.readFloat(),b.readFloat(),b.readUnsignedByte());
    }
    void write(RegistryFriendlyByteBuf b) {
        b.writeLong(generation);b.writeLong(time);b.writeByte(form);
        b.writeFloat(hp);b.writeFloat(max);b.writeByte(protection);
    }
    @Override public Type<GuardianHudFrame> type(){return ID;}
}
