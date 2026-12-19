package me.copimine.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Optional, read-only S2C catalog; independent of the legacy service menu payload. */
public record ServiceCatalogFrame(List<Entry> entries) implements CustomPacketPayload {
    public static final Type<ServiceCatalogFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","service_catalog_v1"));
    public static final int MAX_ENTRIES=200;
    public record Entry(String id,String label,long price){
        public Entry{
            if(!ServiceCatalogRules.itemId(id)||price<0)throw new IllegalArgumentException("Invalid catalogue row");
            label=ServiceCatalogRules.plainLabel(label,160);
            if(label.isEmpty())label=id;
        }
    }
    public ServiceCatalogFrame{
        entries=List.copyOf(entries);
        if(entries.size()>MAX_ENTRIES)throw new IllegalArgumentException("Too many catalogue entries");
    }
    ServiceCatalogFrame(RegistryFriendlyByteBuf b){this(decode(b));}
    private static List<Entry> decode(RegistryFriendlyByteBuf b){
        int count=b.readVarInt();
        if(count<0||count>MAX_ENTRIES)throw new IllegalArgumentException("Invalid catalogue size");
        var result=new ArrayList<Entry>(count);
        for(int i=0;i<count;i++)result.add(new Entry(b.readUtf(96),b.readUtf(160),b.readVarLong()));
        return result;
    }
    void write(RegistryFriendlyByteBuf b){
        b.writeVarInt(entries.size());
        for(var e:entries){b.writeUtf(e.id(),96);b.writeUtf(e.label(),160);b.writeVarLong(e.price());}
    }
    @Override public Type<ServiceCatalogFrame> type(){return ID;}
}
