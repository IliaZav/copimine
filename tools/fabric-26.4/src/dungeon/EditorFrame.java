package me.copimine.fabric.dungeon;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record EditorFrame(SelectionFrame selection,boolean wand,List<String> names) implements CustomPacketPayload {
    public static final Type<EditorFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","builder_v1"));
    public EditorFrame(RegistryFriendlyByteBuf in){this(new SelectionFrame(in),in.readBoolean(),readNames(in));}
    private static List<String> readNames(RegistryFriendlyByteBuf in){
        int count=in.readVarInt();
        if(count<0||count>256)throw new IllegalArgumentException("Invalid area count");
        var result=new ArrayList<String>(count);
        for(int i=0;i<count;i++)result.add(in.readUtf(54));
        return List.copyOf(result);
    }
    public void write(RegistryFriendlyByteBuf out){
        selection.write(out);
        out.writeBoolean(wand);
        out.writeVarInt(names.size());
        for(var name:names)out.writeUtf(name,54);
    }
    public Type<EditorFrame> type(){return ID;}
}
