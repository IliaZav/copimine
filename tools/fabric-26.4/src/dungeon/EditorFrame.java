package me.copimine.fabric.dungeon;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One editor snapshot: current selection, all area boxes and labels. */
public record EditorFrame(SelectionFrame selection,boolean wand,List<String> names,List<Box> boxes)
        implements CustomPacketPayload {
    public record Box(String dimension,int minX,int minY,int minZ,int maxX,int maxY,int maxZ,int color){}
    public static final Type<EditorFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","builder_v1"));
    public EditorFrame(RegistryFriendlyByteBuf in){
        this(new SelectionFrame(in),in.readBoolean(),readNames(in),readBoxes(in));
    }
    private static List<String> readNames(RegistryFriendlyByteBuf in){
        int count=in.readVarInt();
        if(count<0||count>256)throw new IllegalArgumentException("Invalid area count");
        var result=new ArrayList<String>(count);
        for(int i=0;i<count;i++)result.add(in.readUtf(54));
        return List.copyOf(result);
    }
    private static List<Box> readBoxes(RegistryFriendlyByteBuf in){
        int count=in.readVarInt();
        if(count<0||count>256)throw new IllegalArgumentException("Invalid box count");
        var result=new ArrayList<Box>(count);
        for(int i=0;i<count;i++)result.add(new Box(in.readUtf(64),in.readVarInt(),in.readVarInt(),in.readVarInt(),
                in.readVarInt(),in.readVarInt(),in.readVarInt(),in.readInt()));
        return List.copyOf(result);
    }
    public void write(RegistryFriendlyByteBuf out){
        selection.write(out);
        out.writeBoolean(wand);
        out.writeVarInt(names.size());
        for(var name:names)out.writeUtf(name,54);
        out.writeVarInt(boxes.size());
        for(var b:boxes){
            out.writeUtf(b.dimension,64);
            out.writeVarInt(b.minX);out.writeVarInt(b.minY);out.writeVarInt(b.minZ);
            out.writeVarInt(b.maxX);out.writeVarInt(b.maxY);out.writeVarInt(b.maxZ);
            out.writeInt(b.color);
        }
    }
    public Type<EditorFrame> type(){return ID;}
}