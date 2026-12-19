package me.copimine.fabric;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;

public final class CatalogWireTest {
    private static void reject(Runnable op){
        try{op.run();}catch(IllegalArgumentException expected){return;}
        throw new AssertionError("Invalid catalogue envelope accepted");
    }
    public static void main(String[] args){
        var items=new ArrayList<ServiceCatalogFrame.Entry>();
        for(int i=0;i<200;i++)items.add(new ServiceCatalogFrame.Entry("qa_"+i,i==7?"Жилорез 🪓":"Кирка "+i,17L+i));
        var payload=new ServiceCatalogFrame(items);
        var b=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try{
            payload.write(b);
            if(!new ServiceCatalogFrame(b).equals(payload)||b.isReadable())throw new AssertionError("Binary roundtrip changed data");
            b.clear().writeVarInt(201);
            reject(()->new ServiceCatalogFrame(b));
            b.clear().writeVarInt(-1);
            reject(()->new ServiceCatalogFrame(b));
        }finally{b.release();}
        items.add(new ServiceCatalogFrame.Entry("another","Другой",1));
        reject(()->new ServiceCatalogFrame(items));
        reject(()->new ServiceCatalogFrame.Entry("bad/slug","Предмет",1));
        reject(()->new ServiceCatalogFrame.Entry("valid_slug","Предмет",-1));
        if(!new ServiceCatalogFrame(List.of()).entries().isEmpty())throw new AssertionError("Empty catalog snapshot");
        System.out.println("SERVICE_CATALOG_WIRE_PASS rows=200 bounds=checked roundtrip=exact");
    }
}
