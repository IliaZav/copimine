package me.copimine.fabric.dungeon;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record SelectionFrame(String dimension,BlockPos a,BlockPos b) implements CustomPacketPayload {
    public static final Type<SelectionFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","selection_v1"));
    public SelectionFrame(RegistryFriendlyByteBuf in){
        this(in.readUtf(256),in.readBoolean()?in.readBlockPos():null,in.readBoolean()?in.readBlockPos():null);
    }
    public void write(RegistryFriendlyByteBuf out){
        out.writeUtf(dimension,256);
        out.writeBoolean(a!=null);if(a!=null)out.writeBlockPos(a);
        out.writeBoolean(b!=null);if(b!=null)out.writeBlockPos(b);
    }
    public Type<SelectionFrame> type(){return ID;}
}
