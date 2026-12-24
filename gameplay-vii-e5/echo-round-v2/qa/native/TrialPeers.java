package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.util.ReferenceCountUtil;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.copimine.fabric.WaveSevenCastFrame;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class TrialPeers {
    private TrialPeers(){}
    record NativeShot(Vec3 pos,Vec3 velocity,int caster,boolean owned){}
    record Peer(ServerPlayer player,Connection connection,EmbeddedChannel channel,List<WaveSevenCastFrame> frames,
                Map<Integer,UUID> tracked,Map<WaveSevenCastFrame,Map<Integer,NativeShot>> atAppend) {
        UUID id(){return player.getUUID();}
        WaveSevenCastFrame last(){return frames.isEmpty()?null:frames.getLast();}
    }

    static Peer join(MinecraftServer server,ServerLevel world,String name,Vec3 at) {
        var profile=new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,world,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var peer=new Peer(player,connection,new EmbeddedChannel(connection),new ArrayList<>(),new LinkedHashMap<>(),new IdentityHashMap<>());
        peer.channel().pipeline().addFirst("wave_seven_actual_shot_append",new ChannelOutboundHandlerAdapter(){
            @Override public void write(ChannelHandlerContext context,Object message,ChannelPromise promise){
                if(message instanceof ClientboundCustomPayloadPacket custom
                        &&custom.payload() instanceof WaveSevenCastFrame f&&!f.shots().isEmpty()){
                    var samples=new LinkedHashMap<Integer,NativeShot>();
                    for(var s:f.shots()){
                        var e=world.getEntity(s.entityId());
                        if(e==null||!e.isAlive())continue;
                        samples.put(s.entityId(),nativeShot(e,f.generation()));
                    }
                    peer.atAppend().put(f,samples);
                }
                context.write(message,promise);
            }
        });
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
                new RegistrationPayload(RegistrationPayload.REGISTER,List.of(WaveSevenCastFrame.ID.id()))));
        player.setGameMode(GameType.SURVIVAL);
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(160);
        player.setHealth(160);
        player.getFoodData().setFoodLevel(10);
        player.connection.teleport(at.x,at.y,at.z,0,0);
        drain(peer);
        check(AuthModule.isAuthenticated(player)&&ServerPlayNetworking.canSend(player,WaveSevenCastFrame.ID),
                "embedded authenticated peer lacks registered trial channel: "+name);
        return peer;
    }

    static NativeShot nativeShot(Entity e,long generation){
        int actor=-1;
        if(e instanceof Arrow arrow&&arrow.getOwner()!=null)actor=arrow.getOwner().getId();
        if(e instanceof RiftMobs.Fireball ball)actor=ball.owner();
        return new NativeShot(e.position(),e.getDeltaMovement(),actor,e.entityTags().contains("copimine.gen."+generation));
    }

    static void turn(Peer p) {
        if(p!=null&&p.connection().isConnected())p.player().connection.tick();
    }

    static void drain(Peer peer) {
        if(peer==null)return;
        ClientboundPlayerPositionPacket teleport=null;
        Object packet;
        while((packet=peer.channel().readOutbound())!=null)try {
            if(packet instanceof ClientboundCustomPayloadPacket custom&&custom.payload() instanceof WaveSevenCastFrame trial)
                peer.frames().add(trial);
            else if(packet instanceof ClientboundKeepAlivePacket keepalive)
                peer.player().connection.handleKeepAlive(new ServerboundKeepAlivePacket(keepalive.getId()));
            else if(packet instanceof ClientboundPlayerPositionPacket pos)teleport=pos;
            else if(packet instanceof ClientboundAddEntityPacket spawn)peer.tracked().put(spawn.getId(),spawn.getUUID());
            else check(!(packet instanceof ClientboundSetCameraPacket),"trial assigned a vanilla camera");
        }finally{ReferenceCountUtil.release(packet);}
        if(teleport!=null&&teleport.relatives().isEmpty()){
            var to=teleport.change();var pos=to.position();
            peer.player().connection.resetPosition();
            peer.player().connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(
                    teleport.id(),pos.x,pos.y,pos.z,to.yRot(),to.xRot()));
        }
    }

    static void place(Peer p,Vec3 at) { FogFixtureTerrain.park(p.player(),at); }
    static void leave(Peer p) {
        p.connection().disconnect(Component.literal("isolated W7 trial reconnect witness"));
        p.connection().handleDisconnection();
    }

    static void playerAttack(Peer source,LivingEntity target) {
        new ServerboundAttackPacket(target.getId()).handle(source.player().connection);
        ServerboundClientTickEndPacket.INSTANCE.handle(source.player().connection);
    }

    // Manage real fixture blocks only; never use a fictitious collision or fail
    // because a wall the tester guessed missed the committed lane.
    static final class Wall {
        final ServerLevel level;
        final Map<BlockPos,BlockState> saved=new LinkedHashMap<>();
        Wall(ServerLevel level){this.level=level;}
        Vec3 install(Vec3 from,Vec3 end,double fraction) {
            clear();
            var point=from.lerp(end,fraction);
            int y=(int)Math.floor(point.y);
            var mid=BlockPos.containing(point);
            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)for(int k=-1;k<=2;k++){
                var pos=new BlockPos(mid.getX()+x,y+k,mid.getZ()+z);
                check(level.hasChunkAt(pos),"cover is in an unloaded chunk: "+pos);
                saved.put(pos,level.getBlockState(pos));
                level.setBlockAndUpdate(pos,Blocks.OBSIDIAN.defaultBlockState());
            }
            var trace=level.clip(new ClipContext(from,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,net.minecraft.world.phys.shapes.CollisionContext.empty()));
            check(trace.getType()==HitResult.Type.BLOCK&&saved.containsKey(trace.getBlockPos()),
                    "fixture cover does not physically cut committed lane "+from+"→"+end);
            return trace.getLocation();
        }
        void clear() {
            for(var entry:saved.entrySet())level.setBlockAndUpdate(entry.getKey(),entry.getValue());
            saved.clear();
        }
    }
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
