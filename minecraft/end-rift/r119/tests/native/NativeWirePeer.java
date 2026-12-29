package qa;
import java.io.*;
import java.net.*;
import java.util.*;
import java.nio.file.*;
import io.netty.buffer.Unpooled;
import io.netty.buffer.ByteBuf;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.handshake.*;
import net.minecraft.network.protocol.login.*;
import net.minecraft.network.protocol.configuration.*;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.cookie.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.common.custom.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.multiplayer.RegistryDataCollector;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.*;
import net.fabricmc.fabric.impl.networking.*;
import net.fabricmc.fabric.impl.registry.sync.packet.RegistrySyncPayload;
import net.fabricmc.fabric.impl.registry.sync.SyncCompletePayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.anticheat.AntiCheatWire;

/** Real loopback TCP and Minecraft's native packet codecs, no renderer or game GUI. */
public final class NativeWirePeer implements PreLaunchEntrypoint {
 Socket socket; InputStream in; OutputStream out; ProtocolInfo<?> clientbound,serverbound;
 RegistryDataCollector registries=new RegistryDataCollector(); UUID playerId; int got=0;Set<String> serviceItems=new HashSet<>();Set<String> placedBlocks=new HashSet<>();int phase=0,placeIndex=0,breakIndex=0,sequence=0;boolean ready=false,complete=false,breaking=false,rejoin=false;long nextAction,breakAt,lastTick;Vec3 playerPos;float yaw=180,pitch=28;static final String[] IDS={"bank_terminal","election_tribune","artifact_shop_counter"};boolean game=false,attested=false,authenticated=false,teleported=false;int count=0;
 @SuppressWarnings({"rawtypes","unchecked"}) void send(Packet<?> p)throws Exception{ByteBuf b=Unpooled.buffer();try{((ProtocolInfo)serverbound).codec().encode(b,p);writeVar(out,b.readableBytes());byte[] bytes=new byte[b.readableBytes()];b.readBytes(bytes);out.write(bytes);out.flush();System.out.println("NATIVE_WIRE_SENT "+p.getClass().getSimpleName()+" len="+bytes.length);}finally{b.release();}}
 static void writeVar(OutputStream o,int v)throws Exception{while((v&~0x7f)!=0){o.write((v&0x7f)|128);v>>>=7;}o.write(v);}
 static int readVar(InputStream i)throws Exception{int v=0;for(int s=0;s<35;s+=7){int b=i.read();if(b==-1)throw new EOFException();v|=(b&127)<<s;if((b&128)==0)return v;}throw new IOException("invalid frame");}
 @SuppressWarnings({"rawtypes","unchecked"}) Packet<?> receive()throws Exception{int len=readVar(in);if(len<1||len>16_777_216)throw new IOException("frame length "+len);byte[] bytes=in.readNBytes(len);if(bytes.length!=len)throw new EOFException();var b=Unpooled.wrappedBuffer(bytes);try{var p=(Packet<?>)((ProtocolInfo)clientbound).codec().decode(b);if(b.readableBytes()!=0)throw new IOException("packet residue "+p.getClass().getSimpleName());return p;}finally{b.release();}}
 void custom(CustomPacketPayload payload)throws Exception{send(new ServerboundCustomPayloadPacket(payload));}
 public void onPreLaunch(){
  try {SharedConstants.tryDetectVersion();Bootstrap.bootStrap();for(var ep:net.fabricmc.loader.api.FabricLoader.getInstance().getEntrypointContainers("main",net.fabricmc.api.ModInitializer.class)){if(ep.getProvider().getMetadata().getId().startsWith("copimine_"))ep.getEntrypoint().onInitialize();}AntiCheatWire.register();
   // Common protocol codecs normally registered by Fabric's client initialization. Use its own codecs.
   net.fabricmc.fabric.impl.networking.CommonPacketsImpl.init();net.fabricmc.fabric.impl.networking.NetworkingImpl.init();
   PayloadTypeRegistry.clientboundConfiguration().register(RegistrySyncPayload.ID,RegistrySyncPayload.CODEC);
   PayloadTypeRegistry.serverboundConfiguration().register(SyncCompletePayload.ID,SyncCompletePayload.CODEC);
   int port=Integer.parseInt(System.getenv("CM_TEST_PORT"));if(port<1024)throw new AssertionError(port);
   socket=new Socket(InetAddress.getLoopbackAddress(),port);socket.setSoTimeout(35000);socket.setTcpNoDelay(true);in=socket.getInputStream();out=socket.getOutputStream();
   clientbound=LoginProtocols.CLIENTBOUND;serverbound=HandshakeProtocols.SERVERBOUND;
   send(new ClientIntentionPacket(SharedConstants.getCurrentVersion().protocolVersion(),"127.0.0.1",port,ClientIntent.LOGIN));serverbound=LoginProtocols.SERVERBOUND;Thread.sleep(150);
   playerId=UUID.nameUUIDFromBytes("OfflinePlayer:LabPlayer".getBytes(java.nio.charset.StandardCharsets.UTF_8));send(new ServerboundHelloPacket("LabPlayer",playerId));
   rejoin=System.getenv("CM_TEST_REJOIN")!=null;long until=System.currentTimeMillis()+140000;while(System.currentTimeMillis()<until){if(game&&ready&&in.available()==0){drive();Thread.sleep(8);continue;}var packet=receive();System.out.println("NATIVE_WIRE_RECV "+packet.getClass().getSimpleName());handle(packet);drive();if(complete&&serviceItems.size()==3&&game&&attested&&authenticated&&(rejoin||placedBlocks.size()==3)){System.out.println("NATIVE_WIRE_PASS serviceBlocks=3 rejoin="+rejoin+" packets="+count);socket.close();System.exit(0);}count++;}
   throw new IOException("deadline");
  }catch(Throwable e){System.err.println("NATIVE_WIRE_FAIL "+e);e.printStackTrace();System.exit(17);}
 }
 void handle(Packet<?> p)throws Exception {
  if(p instanceof ClientboundLoginFinishedPacket login){playerId=login.gameProfile().id();send(ServerboundLoginAcknowledgedPacket.INSTANCE);clientbound=ConfigurationProtocols.CLIENTBOUND;serverbound=ConfigurationProtocols.SERVERBOUND;send(new ServerboundClientInformationPacket(ClientInformation.createDefault()));
   var ids=new ArrayList<net.minecraft.resources.Identifier>();ids.add(RegistrySyncPayload.ID.id());ids.add(CommonVersionPayload.TYPE.id());ids.add(CommonRegisterPayload.TYPE.id());custom(new RegistrationPayload(RegistrationPayload.REGISTER,ids));System.out.println("NATIVE_WIRE_CONFIG");}
  else if(p instanceof ClientboundApplyOptionsPacket opt){System.out.println("NATIVE_WIRE_OPTIONS "+opt.options());if(opt.options()!=0)throw new IOException("unexpected encryption/compression");send(ServerboundOptionsAppliedPacket.INSTANCE);}
  else if(p instanceof ClientboundSetupCompressionPacket)throw new IOException("fixture compression not disabled");
  else if(p instanceof ClientboundSelectKnownPacks){send(new ServerboundSelectKnownPacks(List.of()));}
  else if(p instanceof ClientboundRegistryDataPacket reg){registries.appendContents(reg.registry(),reg.entries());}
  else if(p instanceof ClientboundUpdateTagsPacket tags&&!game){registries.appendTags(tags.tags());}
  else if(p instanceof ClientboundFinishConfigurationPacket){var base=RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);var access=registries.collectGameRegistries(ResourceProvider.EMPTY,base,false);send(ServerboundFinishConfigurationPacket.INSTANCE);clientbound=GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(access));serverbound=GameProtocols.SERVERBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(access),new GameProtocols.Context(){public boolean hasInfiniteMaterials(){return false;}public boolean canUseCommandBlocks(){return false;}});game=true;System.out.println("NATIVE_WIRE_GAME");}
  else if(p instanceof ClientboundCustomPayloadPacket packet){var pl=packet.payload();
   if(pl instanceof CommonVersionPayload version){custom(new CommonVersionPayload(version.versions()));}
   else if(pl instanceof CommonRegisterPayload register){var ids=new HashSet<net.minecraft.resources.Identifier>();ids.add(AntiCheatWire.Challenge.ID.id());ids.add(RegistrySyncPayload.ID.id());ids.add(CommonVersionPayload.TYPE.id());ids.add(CommonRegisterPayload.TYPE.id());custom(new CommonRegisterPayload(register.version(),register.protocol(),ids));}
   else if(pl instanceof RegistrySyncPayload sync){int n=0;for(var entry:sync.registryMap().entrySet()){
    var r=BuiltInRegistries.REGISTRY.getValue(entry.getKey());if(r==null)throw new AssertionError(entry.getKey());if(r instanceof net.fabricmc.fabric.impl.registry.sync.RemappableRegistry remap)remap.remap(entry.getValue(),net.fabricmc.fabric.impl.registry.sync.RemappableRegistry.RemapMode.REMOTE);for(var row:entry.getValue().object2IntEntrySet()){
     @SuppressWarnings("unchecked") Registry<Object> typed=(Registry<Object>)r;Object item=typed.getValue(row.getKey());if(item==null||typed.getId(item)!=row.getIntValue())throw new AssertionError("native Fabric registry mismatch "+entry.getKey()+" "+row.getKey());n++;
    }}System.out.println("NATIVE_WIRE_FABRIC_SYNC "+n);custom(SyncCompletePayload.INSTANCE);}
   else if(pl instanceof AntiCheatWire.Challenge challenge){String ticket=System.getenv("COPIMINE_PLAY");String version=System.getenv("COPIMINE_LAUNCHER_VERSION");String prefix=System.getenv("CM_TEST_CORE_PREFIX");int flags=AntiCheatWire.FLAG_FROM_LAUNCHER;var mods=List.of("copimine_rift@0.15.2");var key=java.util.HexFormat.of().parseHex(ticket.substring(44));String signature=AntiCheatWire.sign(key,challenge.nonce(),playerId,flags,version,prefix,List.of(),mods);custom(new AntiCheatWire.Attest(challenge.nonce(),flags,version,prefix,ticket.substring(0,44)+signature,List.of(),mods));attested=true;System.out.println("NATIVE_WIRE_ATTEST");maybeAuth();}
   else if(!(pl instanceof RegistrationPayload))System.out.println("NATIVE_WIRE_CUSTOM "+pl.type().id());
  }
  else if(p instanceof ClientboundKeepAlivePacket k){send(new ServerboundKeepAlivePacket(k.getId()));}
  else if(p instanceof ClientboundPingPacket k){send(new ServerboundPongPacket(k.getId()));}
  else if(p instanceof ClientboundLoginPacket){custom(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(AntiCheatWire.Challenge.ID.id())));send(new ServerboundPlayerLoadedPacket());System.out.println("NATIVE_WIRE_JOIN");}
  else if(p instanceof ClientboundPlayerPositionPacket pos){playerPos=pos.change().position();yaw=pos.change().yRot();pitch=pos.change().xRot();send(new ServerboundAcceptTeleportationPacket(pos.id(),pos.change().position().x(),pos.change().position().y(),pos.change().position().z(),pos.change().yRot(),pos.change().xRot()));teleported=true;maybeAuth();}
  else if(p instanceof ClientboundSystemChatPacket msg){
   String line=msg.content().getString();
   if(line.equals("QA_NATIVE_AUTHENTICATED")){authenticated=true;System.out.println("NATIVE_WIRE_AUTHENTICATED");}
   else if(line.equals("QA_BLOCK_ITEMS_READY")){ready=true;nextAction=System.nanoTime()+300_000_000L;}
   else if(line.equals("QA_BLOCK_PLACED")){phase=1;nextAction=System.nanoTime()+500_000_000L;}
   else if(line.equals("QA_BLOCK_DONE")&&!rejoin){complete=true;}
   else if(line.equals("QA_BLOCK_REJOIN_DONE")&&rejoin){complete=true;}
  }
  else if(p instanceof ClientboundChunkBatchFinishedPacket)send(new ServerboundChunkBatchReceivedPacket(16f));
  else if(p instanceof ClientboundBlockUpdatePacket update){
   var id=BuiltInRegistries.BLOCK.getKey(update.getBlockState().getBlock()).toString();
   if(Arrays.stream(IDS).anyMatch(k->id.equals("copimine:"+k))){placedBlocks.add(id);System.out.println("NATIVE_WIRE_BLOCK_UPDATE "+id+" real="+update.getPos());}
  }
  else if(p instanceof ClientboundSetPlayerInventoryPacket item){check(item.contents());}
  else if(p instanceof ClientboundContainerSetSlotPacket item){check(item.getItem());}
  else if(p instanceof ClientboundContainerSetContentPacket content){for(var item:content.items())check(item);}
  else if(p instanceof ClientboundDisconnectPacket dis)throw new IOException("server disconnect "+dis.reason().getString());
  else if(p instanceof ClientboundLoginDisconnectPacket dis)throw new IOException("login disconnect "+dis.reason().getString());
 }
 boolean authSent=false;
 void maybeAuth()throws Exception{if(!authSent&&attested&&teleported){authSent=true;String pw=System.getenv("CM_TEST_PASSWORD");send(new ServerboundChatCommandPacket(System.getenv("CM_TEST_REJOIN")==null?"register "+pw+" "+pw:"login "+pw));}}
 void check(ItemStack item){if(item.isEmpty())return;String name=BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
   if(Arrays.stream(IDS).anyMatch(k->name.equals("copimine:"+k))&&serviceItems.add(name))System.out.println("NATIVE_WIRE_RECEIVED "+name+" count="+item.getCount());
 }
 void aim(Vec3 target)throws Exception{
    if(playerPos==null)throw new AssertionError("no position");
    Vec3 d=target.subtract(playerPos.add(0,1.62,0));yaw=(float)Math.toDegrees(Math.atan2(-d.x,d.z));pitch=(float)Math.toDegrees(Math.atan2(-d.y,Math.sqrt(d.x*d.x+d.z*d.z)));
    send(new ServerboundMovePlayerPacket.Rot(yaw,pitch,true,false));
 }
 void drive()throws Exception{
    if(!game||!attested||!authenticated||!ready||rejoin||playerPos==null)return;
    long now=System.nanoTime();
    if(now-lastTick>=50_000_000L){send(ServerboundClientTickEndPacket.INSTANCE);lastTick=now;}
    if(serviceItems.size()<3||now<nextAction)return;
    if(phase==0&&placeIndex<3){
      int x=144+placeIndex;BlockPos floor=new BlockPos(x,84,145);Vec3 hit=new Vec3(x+.5,85,145.5);
      send(new ServerboundSetCarriedItemPacket(placeIndex));aim(hit);
      send(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,new BlockHitResult(hit,Direction.UP,floor,false),++sequence));
      placeIndex++;nextAction=now+650_000_000L;
    }else if(phase==1&&breakIndex<3){
      var pos=new BlockPos(144+breakIndex,85,145);
      if(!breaking){
       send(new ServerboundSetCarriedItemPacket(8));aim(new Vec3(pos.getX()+.5,85.5,146));
       send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,pos,Direction.SOUTH,++sequence));
       breaking=true;breakAt=now;nextAction=now+18_500_000_000L;
      }else{
       send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,pos,Direction.SOUTH,++sequence));
       breaking=false;breakIndex++;nextAction=now+600_000_000L;
      }
    }
 }

}
