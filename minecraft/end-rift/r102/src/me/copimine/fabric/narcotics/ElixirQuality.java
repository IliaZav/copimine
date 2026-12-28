package me.copimine.fabric.narcotics;
import java.util.UUID;import net.minecraft.network.RegistryFriendlyByteBuf;import net.minecraft.network.codec.StreamCodec;import net.minecraft.network.protocol.common.custom.CustomPacketPayload;import net.minecraft.resources.Identifier;import net.minecraft.world.item.ItemStack;import net.minecraft.core.component.DataComponents;
/** Read the real server inventory once at successful completion. Legacy/no provenance is neutral grade. No C2S override. */
public final class ElixirQuality {
 public static int read(ItemStack stack,String product){var d=stack.get(DataComponents.CUSTOM_DATA);if(d==null)return 50;var tag=d.copyTag();return product.equals(tag.getStringOr("cm_brew_id",""))&&tag.getLongOr("cm_brew_timestamp",0)>0?Math.clamp(tag.getIntOr("cm_brew_quality",50),0,100):50;}
 public static float strength(int q){return .67f+.66f*Math.clamp(q,0,100)/100f;}
 public static float life(int q){return .77f+.46f*Math.clamp(q,0,100)/100f;}
 public record Frame(int entity,UUID who,String mode,int grade) implements CustomPacketPayload{
  public static final Type<Frame> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","batch_elixir_intensity"));
  public static final StreamCodec<RegistryFriendlyByteBuf,Frame> CODEC=StreamCodec.of((b,f)->{b.writeVarInt(f.entity);b.writeUUID(f.who);b.writeUtf(f.mode,24);b.writeByte(f.grade);},b->{int entity=b.readVarInt();UUID who=b.readUUID();String mode=b.readUtf(24);int q=b.readUnsignedByte();if(q>100)throw new IllegalArgumentException("quality");return new Frame(entity,who,mode,q);});
  public Type<? extends CustomPacketPayload> type(){return ID;}}
 private ElixirQuality(){}
}
