package me.copimine.fabric.event;
import java.nio.file.*;
import java.util.*;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.anticheat.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.phys.Vec3;
import io.netty.buffer.Unpooled;
import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.checks.impl.combat.Reach;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.nmsutil.GetBoundingBox;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.server.*;
public final class CarrierTrial implements DedicatedServerModInitializer{
 int tick; boolean done;
 static final double EPS=1e-5;
 public void onInitializeServer(){req(Files.exists(Path.of("loopback-fixture.marker"))&&Boolean.getBoolean("copimine.ac.testMode"),"test only");ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 static void req(boolean b,String why){if(!b)throw new AssertionError(why);}
 void tick(MinecraftServer s){
  if(done||++tick<25)return;
  done=true;
  try{
   req(s.getLocalIp().equals("127.0.0.1"),"loopback");
   var f=new PersonalWaveReviewServer();f.w=s.overworld();var w=f.w;
   for(int x=100;x<115;x++)for(int z=100;z<115;z++)w.setBlockAndUpdate(new BlockPos(x,62,z),Blocks.STONE.defaultBlockState());
   var q=f.connect(s,"CarrierLab",new Vec3(102.5,63,102.5));var p=q.p;
   req(p.gameMode()==GameType.SURVIVAL&&ServerAntiCheat.admitted(true,p)&&!s.getPlayerList().isOp(new net.minecraft.server.players.NameAndId(p.getGameProfile())),"signed survival fixture");
   var user=new User(q.c,ConnectionState.PLAY,ClientVersion.V_26_4,new UserProfile(p.getUUID(),p.getGameProfile().name()));user.setEntityId(p.getId());var mgr=com.github.retrooper.packetevents.PacketEvents.getAPI().getProtocolManager();mgr.setChannel(p.getUUID(),q.c);mgr.setUser(q.c,user);var g=new GrimPlayer(user);g.platformPlayer=GrimAPI.INSTANCE.getPlatformPlayerFactory().getFromNativePlayerType(p);g.gamemode=com.github.retrooper.packetevents.protocol.player.GameMode.SURVIVAL;
   g.x=102.5;g.y=63;g.z=102.5;g.yaw=0;g.pitch=0;g.packetStateData.didLastMovementIncludePosition=true;
   int count=0; for(var type:BuiltInRegistries.ENTITY_TYPE){var id=BuiltInRegistries.ENTITY_TYPE.getKey(type);if(!id.getNamespace().equals("minecraft"))continue;var mapped=EntityTypes.getById(ClientVersion.V_26_4,BuiltInRegistries.ENTITY_TYPE.getId(type));req(mapped!=null&&mapped.getName().toString().equals(id.toString()),"vanilla mapping "+id);count++;}
   System.out.println("R137_CARRIER_VANILLA_REGISTRY_PASS "+count);
   var reach=g.checkManager.get(Reach.class);var invalid=Reach.class.getDeclaredMethod("isKnownInvalid",PacketEntity.class,boolean.class,float.class,float.class);invalid.setAccessible(true);
   var nearZombie=spawn(s,g,net.minecraft.world.entity.EntityTypes.ZOMBIE,10001,new Vector3d(102.5,63,104));var farZombie=spawn(s,g,net.minecraft.world.entity.EntityTypes.ZOMBIE,10002,new Vector3d(102.5,63,111));
   boolean nearZombieBad=(boolean)invalid.invoke(reach,nearZombie,true,3f,0f),farZombieBad=(boolean)invalid.invoke(reach,farZombie,true,3f,0f);
   req(nearZombie.isLivingEntity&&nearZombie.isPushable()&&!nearZombieBad&&farZombieBad,"vanilla Reach control near="+nearZombieBad+" far="+farZombieBad);
   System.out.println("R137_CARRIER_VANILLA_REACH_PASS nearRejected="+nearZombieBad+" farRejected="+farZombieBad);
   var near=spawn(s,g,RiftMobs.CARRIER,10003,new Vector3d(102.5,63,104));var far=spawn(s,g,RiftMobs.CARRIER,10004,new Vector3d(102.5,63,111));
   boolean nearBad=(boolean)invalid.invoke(reach,near,true,3f,0f),farBad=(boolean)invalid.invoke(reach,far,true,3f,0f);
   System.out.println("R137_CARRIER_IDENTITY type="+near.getType()+" living="+near.isLivingEntity+" pushable="+near.isPushable()+" nearRejected="+nearBad+" farRejected="+farBad);
   var n=RiftMobs.CARRIER.create(w,EntitySpawnReason.EVENT);req(n!=null,"native carrier create");n.setPos(102.5,63,104);
   var attr=n.getAttribute(Attributes.SCALE);req(attr!=null,"carrier scale");
   boolean geometry=true;
   for(double scale:new double[]{.65,1,1.5}){
    attr.setBaseValue(scale);n.refreshDimensions();
    var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),s.registryAccess());
    try{
     ClientboundUpdateAttributesPacket.STREAM_CODEC.encode(buf,new ClientboundUpdateAttributesPacket(10003,List.of(attr)));
     var pe=new WrapperPlayServerUpdateAttributes(10003,List.of());pe.setClientVersion(ClientVersion.V_26_4);pe.setRegistryHolder(user);pe.setBuffer(buf);pe.read();
     req(buf.readableBytes()==0&&pe.getEntityId()==10003,"native scale packet");
     double prior=near.getAttributeValue(com.github.retrooper.packetevents.protocol.attribute.Attributes.SCALE); int transaction=g.lastTransactionReceived.get()+1; g.latencyUtils.addRealTimeTask(transaction,()->g.compensatedEntities.updateAttributes(10003,pe.getProperties())); req(near.getAttributeValue(com.github.retrooper.packetevents.protocol.attribute.Attributes.SCALE)==prior,"scale applied before transaction"); g.lastTransactionReceived.set(transaction); g.latencyUtils.handleNettySyncTransaction(transaction); req(Math.abs(near.getAttributeValue(com.github.retrooper.packetevents.protocol.attribute.Attributes.SCALE)-scale)<EPS,"scale not applied at transaction");
     var dims=GetBoundingBox.getEntityDimensions(g,near);var nativeBox=n.getBoundingBox();
     boolean match=Math.abs(dims[0]-nativeBox.getXsize())<EPS&&Math.abs(dims[1]-nativeBox.getYsize())<EPS;
     geometry&=match;
     System.out.println("R137_CARRIER_GEOMETRY scale="+scale+" match="+match+" native="+nativeBox.getXsize()+"x"+nativeBox.getYsize()+" grim="+dims[0]+"x"+dims[1]);
    }finally{buf.release();}
   }
   req(near.getType()!=null&&near.getType().getName().toString().equals("copimine:rift_carrier")&&near.getType().getId(ClientVersion.V_26_4)==BuiltInRegistries.ENTITY_TYPE.getId(RiftMobs.CARRIER)&&near.getType().getId(ClientVersion.V_1_21)==-1&&near.isLivingEntity&&near.isPushable()&&geometry&&!nearBad&&farBad,"carrier identity/geometry/reach must agree");
   req(verifyInterval(s,g,nearZombie,10001,net.minecraft.world.entity.EntityTypes.ZOMBIE),"vanilla interval");
   req(verifyInterval(s,g,near,10003,RiftMobs.CARRIER),"carrier native interval mismatch");
   System.out.println("R137_CARRIER_PASS");
  }catch(Throwable failure){failure.printStackTrace();System.err.println("R137_CARRIER_FAIL "+failure);}finally{s.halt(false);}
 }

 static int readInt(Object target,String name)throws Exception{
  var f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.getInt(target);
 }
 static boolean verifyInterval(MinecraftServer s,GrimPlayer g,PacketEntity entity,int id,net.minecraft.world.entity.EntityType<?> type)throws Exception{
  var f=PacketEntity.class.getDeclaredField("interpolation");f.setAccessible(true);var actual=f.get(entity);
  req(actual.getClass().getSimpleName().equals("SteppedEntityInterpolationV26_4"),"native 26.4 stepped interpolation");
  int interval=readInt(actual,"updateInterval"),steps=readInt(actual,"interpolationTicks"),nativeInterval=type.updateInterval();
  var prior=entity.trackedServerPosition.getPos();var endpoint=new Vec3(prior.x+.75,prior.y,prior.z);
  var nativePath=net.minecraft.world.entity.PositionPath.stepped(List.of(new net.minecraft.world.entity.PositionStep(endpoint,0)),true);
  var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),s.registryAccess());
  try{
   ClientboundEntityPositionSyncPacket.STREAM_CODEC.encode(buf,new ClientboundEntityPositionSyncPacket(id,nativePath,0,0,0,true));
   var wrapper=new WrapperPlayServerEntityPositionSync(id,new com.github.retrooper.packetevents.protocol.vector.positionpath.LinearPositionPath(prior),0,0,0,true);
   wrapper.setClientVersion(ClientVersion.V_26_4);wrapper.setRegistryHolder(g.user);wrapper.setBuffer(buf);wrapper.read();
   req(buf.readableBytes()==0&&wrapper.getId()==id&&Math.abs(wrapper.getPosition().getEndPosition().x-endpoint.x)<EPS,"native position path payload");
   int first=g.lastTransactionReceived.get()+1,second=first+1;
   g.latencyUtils.addRealTimeTask(first,()->entity.onFirstTransaction(false,true,0,0,0,0f,0f,g,wrapper.getPosition(),true,second));
   g.latencyUtils.addRealTimeTask(second,()->entity.onSecondTransaction(second));
   req(entity.trackedServerPosition.getPos().equals(prior)&&readInt(actual,"pendingCount")==0,"path before first transaction");
   g.lastTransactionReceived.set(first);g.latencyUtils.handleNettySyncTransaction(first);
   req(Math.abs(entity.trackedServerPosition.getPos().x-endpoint.x)<EPS&&readInt(actual,"pendingCount")==1,"path first transaction");
   g.lastTransactionReceived.set(second);g.latencyUtils.handleNettySyncTransaction(second);
   req(readInt(actual,"pendingCount")==0,"path second transaction");
   for(int i=0;i<8;i++)entity.onMovement(true);
   var location=entity.getPossibleLocationBoxes();
   req(Math.abs(location.getCenter().x-endpoint.x)<EPS,"settled path endpoint "+location);
   System.out.println("R137_CARRIER_INTERVAL type="+type+" native="+nativeInterval+" grimInterval="+interval+" grimSteps="+steps+" transactionPath=PASS");
   return interval==nativeInterval&&steps==nativeInterval;
  }finally{buf.release();}
 }
 static PacketEntity spawn(MinecraftServer s,GrimPlayer g,net.minecraft.world.entity.EntityType<?> type,int entityId,Vector3d pos){
  var uid=UUID.randomUUID();var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),s.registryAccess());
  try{
   ClientboundAddEntityPacket.STREAM_CODEC.encode(buf,new ClientboundAddEntityPacket(entityId,uid,pos.x,pos.y,pos.z,0,0,type,0,Vec3.ZERO,0));
   var wrapper=new WrapperPlayServerSpawnEntity(entityId,Optional.of(uid),EntityTypes.ZOMBIE,pos,0,0,0,0,Optional.of(Vector3d.zero()));
   wrapper.setClientVersion(ClientVersion.V_26_4);wrapper.setRegistryHolder(g.user);wrapper.setBuffer(buf);wrapper.read();req(buf.readableBytes()==0,"native spawn packet residue");
   var pe=g.compensatedEntities.addEntity(entityId,uid,wrapper.getEntityType(),pos,0,0);
   req(pe!=null,"missing tracked entity");return pe;
  }finally{buf.release();}
 }
}
