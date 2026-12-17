package me.copimine.fabric;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public record Panel(String page,List<String> lines) implements CustomPacketPayload {
    public static final Type<Panel> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","panel_v1"));
    public Panel {lines=List.copyOf(lines);if(lines.size()>24)throw new IllegalArgumentException();}
    Panel(RegistryFriendlyByteBuf b){this(b.readUtf(32),decode(b));}
    static List<String> decode(RegistryFriendlyByteBuf b){
        int n=b.readVarInt();if(n<0||n>24)throw new IllegalArgumentException();
        var out=new ArrayList<String>();while(n-->0)out.add(b.readUtf(1024));return out;
    }
    void write(RegistryFriendlyByteBuf b){b.writeUtf(page,32);b.writeVarInt(lines.size());lines.forEach(s->b.writeUtf(s,1024));}
    public Type<Panel> type(){return ID;}
    public static void show(ServerPlayer p,String page,String... lines){
        if(ServerPlayNetworking.canSend(p,ID))ServerPlayNetworking.send(p,new Panel(page,List.of(lines)));
    }
}
