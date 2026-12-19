package me.copimine.fabric.admin;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Optional S2C operator module status. No request or mutation packet is defined. */
public record OperatorStatus(boolean bankReady,boolean mapAvailable,int blockCount,int memoryMiB)
        implements CustomPacketPayload, ModInitializer {
    public static final Type<OperatorStatus> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","operator_status_v1"));
    public OperatorStatus(){this(false,false,0,0);}
    private OperatorStatus(RegistryFriendlyByteBuf b){this(b.readBoolean(),b.readBoolean(),b.readVarInt(),b.readVarInt());}
    private void write(RegistryFriendlyByteBuf b){
        b.writeBoolean(bankReady);b.writeBoolean(mapAvailable);b.writeVarInt(blockCount);b.writeVarInt(memoryMiB);
    }
    @Override public Type<OperatorStatus> type(){return ID;}
    @Override public void onInitialize(){
        PayloadTypeRegistry.clientboundPlay().register(ID,CustomPacketPayload.codec(OperatorStatus::write,OperatorStatus::new));
    }
}
