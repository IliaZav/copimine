package qa;
import java.nio.file.*;
import java.util.*;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.damagesource.DamageType;
import com.github.retrooper.packetevents.protocol.player.*;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.protocol.world.damagetype.*;
import com.github.retrooper.packetevents.protocol.nbt.NBT;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDamageEvent;
import com.github.retrooper.packetevents.wrapper.configuration.server.WrapperConfigServerRegistryData.RegistryElement;
import com.github.retrooper.packetevents.util.mappings.SynchronizedRegistriesHandler;
import static com.github.retrooper.packetevents.protocol.player.ClientVersion.V_26_4;

public final class DamageRegistryTrial implements DedicatedServerModInitializer {
 static final Set<String> CUSTOM=Set.of("copimine:scythe_drain","copimine:void_recoil");
 static final ResourceLocation KEY=new ResourceLocation("minecraft:damage_type");
 static void assertTrue(boolean yes,String detail){if(!yes)throw new AssertionError(detail);}
 int tick;
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{if(++tick!=20)return;
 try {
  assertTrue(Files.exists(Path.of("loopback-fixture.marker"))&&"127.0.0.1".equals(s.getLocalIp()),"test fixture guard");
  var reg=s.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE);
  for(boolean omitted:new boolean[]{false,true}){
   var elements=new ArrayList<RegistryElement>();
   for(int i=0;i<reg.size();i++){
    var holder=reg.get(i).orElseThrow();var val=holder.value();String name=reg.getKey(val).toString();
    NBT data=null;
    if(!omitted){
     var wire=Unpooled.buffer();
     try{FriendlyByteBuf.writeNbt(wire,DamageType.DIRECT_CODEC.encodeStart(NbtOps.INSTANCE,val).getOrThrow());var b=PacketWrapper.createDummyWrapper(V_26_4);b.setBuffer(wire);data=b.readNBTRaw();assertTrue(wire.readableBytes()==0,"native NBT residue");}finally{wire.release();}
    }
    elements.add(new RegistryElement(new ResourceLocation(name),data));
   }
   User user=new User(null,ConnectionState.CONFIGURATION,V_26_4,new UserProfile(UUID.randomUUID(),"DamageFixture"));
   var wrapper=PacketWrapper.createDummyWrapper(V_26_4);
   wrapper.setRegistryHolder(user);
   SynchronizedRegistriesHandler.handleRegistry(user,wrapper,KEY,elements,null);
   var mapped=user.getRegistry(KEY,V_26_4);
   assertTrue(mapped!=null,"missing synchronized user registry");
   int valid=0,missing=0;
   for(int i=0;i<reg.size();i++){
    var holder=reg.get(i).orElseThrow();var val=holder.value();String name=reg.getKey(val).toString();
    var found=(com.github.retrooper.packetevents.protocol.world.damagetype.DamageType)mapped.getById(V_26_4,i);
    if(found==null && CUSTOM.contains(name)){missing++;continue;}
    assertTrue(found!=null&&found.getName().toString().equals(name),"registry name/ordinal "+i+" "+name+" "+found);
    boolean same=found.getMessageId().equals(val.msgId())&&found.getScaling().getCodecName().equals(val.scaling().getSerializedName())&&found.getExhaustion()==val.exhaustion()&&found.getEffects().getCodecName().equals(val.effects().getSerializedName())&&found.getDeathMessageType().getCodecName().equals(val.deathMessageType().getSerializedName()); if(CUSTOM.contains(name))assertTrue(same,"damage definition mismatch "+name); else if(!same)System.out.println("R137_DAMAGE_VANILLA_PREEXISTING_DIFF "+name+" native="+val+" mapped="+found+" peMsg="+found.getMessageId()+" peScaling="+found.getScaling()+" peEx="+found.getExhaustion()+" peEffects="+found.getEffects()+" peDeath="+found.getDeathMessageType());
    var nativeBuf=new RegistryFriendlyByteBuf(Unpooled.buffer(),s.registryAccess());
    try{
     ClientboundDamageEventPacket.STREAM_CODEC.encode(nativeBuf,new ClientboundDamageEventPacket(42,holder,8,7,Optional.empty()));
     var pe=new WrapperPlayServerDamageEvent(42,DamageTypes.PLAYER_ATTACK,8,7,null);
     pe.setClientVersion(V_26_4);pe.setRegistryHolder(user);pe.setBuffer(nativeBuf);
     pe.read();
     assertTrue(nativeBuf.readableBytes()==0&&pe.getSourceType().getName().toString().equals(name)&&pe.getEntityId()==42&&pe.getSourceCauseId()==9&&pe.getSourceDirectId()==8,"PE native packet decode "+name);
    }finally{nativeBuf.release();}
    valid++;
   }
   assertTrue(elements.stream().allMatch(e->(e.getData()==null)==omitted),"outbound element list mutated");
   System.out.println("R137_DAMAGE_CASE omitted="+omitted+" checked="+valid+" missingCustom="+missing);
   if(missing!=0)throw new AssertionError("known-pack omitted custom damage unresolved="+missing);
  }
  System.out.println("R137_DAMAGE_PASS");
 }catch(Throwable failure){failure.printStackTrace();System.err.println("R137_DAMAGE_FAIL "+failure);}finally{s.halt(false);}
 });}
}
