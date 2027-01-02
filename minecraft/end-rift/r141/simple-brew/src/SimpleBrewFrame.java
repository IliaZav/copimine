package me.copimine.fabric.brew;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.attachment.v1.*;
import com.mojang.serialization.Codec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

public record SimpleBrewFrame(UUID id,String dimension,List<BlockPos> cells,int color,float water,float progress,int phase,int stir,boolean warm,boolean remove,List<ItemStack> ingredients) implements CustomPacketPayload {
    public static final Type<SimpleBrewFrame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","simple_brew"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SimpleBrewFrame> CODEC=StreamCodec.of(SimpleBrewFrame::encode,SimpleBrewFrame::decode);
    public static final int MAX_VISUAL_INGREDIENTS=8;
    public SimpleBrewFrame(UUID id,String dimension,List<BlockPos> cells,int color,float water,float progress,int phase,int stir,boolean warm,boolean remove){
        this(id,dimension,cells,color,water,progress,phase,stir,warm,remove,List.of());
    }
    public SimpleBrewFrame{
        cells=List.copyOf(cells);
        if(dimension.length()>128||cells.size()>25||(!remove&&cells.isEmpty())||!Float.isFinite(water)||!Float.isFinite(progress)||water<0||water>1||progress<0||progress>1||phase<0||phase>2||stir<0||color<0||color>0xffffff)throw new IllegalArgumentException("Invalid brew frame");
        if(!remove&&!SimpleBrewShape.valid(cells))throw new IllegalArgumentException("Invalid merged vat");
        if(ingredients.size()>MAX_VISUAL_INGREDIENTS)throw new IllegalArgumentException("Too many visual ingredients");
        var samples=new ArrayList<ItemStack>();
        if(!remove&&phase!=2&&water>0)for(var item:ingredients){
            if(item==null||item.isEmpty())throw new IllegalArgumentException("Empty visual ingredient");
            var sample=item.copyWithCount(1);
            if(samples.stream().noneMatch(a->ItemStack.isSameItemSameComponents(a,sample)))samples.add(sample);
        }
        ingredients=List.copyOf(samples);
    }
    private static void encode(RegistryFriendlyByteBuf b,SimpleBrewFrame v){
        b.writeUUID(v.id);b.writeUtf(v.dimension,128);b.writeVarInt(v.cells.size());for(var p:v.cells)b.writeBlockPos(p);
        b.writeInt(v.color);b.writeFloat(v.water);b.writeFloat(v.progress);b.writeByte(v.phase);b.writeVarInt(v.stir);b.writeBoolean(v.warm);b.writeBoolean(v.remove);
        b.writeVarInt(v.ingredients.size());for(var item:v.ingredients)ItemStack.STREAM_CODEC.encode(b,item);
    }
    private static SimpleBrewFrame decode(RegistryFriendlyByteBuf b){
        var id=b.readUUID();var dim=b.readUtf(128);int n=b.readVarInt();if(n<0||n>25)throw new IllegalArgumentException("Too many vats");
        var cells=new ArrayList<BlockPos>();for(int i=0;i<n;i++)cells.add(b.readBlockPos());
        int color=b.readInt();float water=b.readFloat(),progress=b.readFloat();int phase=b.readUnsignedByte(),stir=b.readVarInt();boolean warm=b.readBoolean(),remove=b.readBoolean();
        var ingredients=new ArrayList<ItemStack>();
        int count=b.isReadable()?b.readVarInt():0; // Older empty presentation frame.
        if(count<0||count>MAX_VISUAL_INGREDIENTS)throw new IllegalArgumentException("Too many visual ingredients");
        for(int i=0;i<count;i++){var item=ItemStack.STREAM_CODEC.decode(b);if(item.isEmpty()||item.getCount()!=1)throw new IllegalArgumentException("Invalid visual ingredient");ingredients.add(item);}
        return new SimpleBrewFrame(id,dim,cells,color,water,progress,phase,stir,warm,remove,ingredients);
    }
    public Type<SimpleBrewFrame> type(){return ID;}
    public static final String RECEIPT_ID="copimine:simple_brew_receipt";
    public static final AttachmentType<String> RECEIPT=AttachmentRegistry.create(Identifier.parse(RECEIPT_ID),b->b.persistent(Codec.STRING).copyOnDeath());
    public static final class Init implements ModInitializer {
        public void onInitialize(){PayloadTypeRegistry.clientboundPlay().register(ID,CODEC);if(RECEIPT==null)throw new IllegalStateException("receipt registry");}
    }
}
