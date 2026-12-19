package me.copimine.fabric.test;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.items.EventItems;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class WaveOneLiveRegression implements DedicatedServerModInitializer {
    final RiftService r=RiftService.get();
    ServerLevel level; ServerPlayer player; EmbeddedChannel ch; Vec3 center; RiftMobs.Core core;
    int tick,step,wallAt,start; boolean done,killed;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.waveOneSight"))throw new IllegalStateException("loopback only");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    static void must(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    void drain(){
        Object o;
        while((o=ch.readOutbound())!=null){
            if(o instanceof ClientboundPlayerPositionPacket q){
                var pos=q.change().position();
                player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(q.id(),pos.x,pos.y,pos.z,player.getYRot(),player.getXRot()));
            }else if(o instanceof ClientboundKeepAlivePacket q)player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(q.getId()));
            io.netty.util.ReferenceCountUtil.release(o);
        }
    }
    void place(Vec3 p){player.snapTo(p.x,p.y,p.z,0,0);player.setDeltaMovement(Vec3.ZERO);player.resetFallDistance();}
    void setup(MinecraftServer server){
        level=server.overworld();var spawn=level.getRespawnData().pos();level.getChunk(spawn);
        center=new Vec3(spawn.getX()+.5,level.getHeight(Heightmap.Types.MOTION_BLOCKING,spawn.getX(),spawn.getZ()),spawn.getZ()+.5);
        var profile=new GameProfile(UUID.randomUUID(),"WaveOneFixture");
        var cookie=CommonListenerCookie.createInitial(profile,false);
        player=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var conn=new Connection(PacketFlow.SERVERBOUND);ch=new EmbeddedChannel(conn);
        server.getPlayerList().placeNewPlayer(conn,player,cookie);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        drain();player.setGameMode(GameType.SURVIVAL);
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(160);player.setHealth(160);
        place(center.add(6,0,0));
        must(r.setArenaAt(server,center.x,center.y,center.z,42)==1,"arena setup failed");
        must(r.start(player)==1,"official Wave I start failed on disposable world");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 100");
    }
    void wall(boolean close){
        BlockPos between=BlockPos.containing(core.position().add(1.3,0,0));
        for(int dy=0;dy<3;dy++)for(int dz=-1;dz<=1;dz++)
            level.setBlock(between.offset(0,dy,dz),close?Blocks.OBSIDIAN.defaultBlockState():Blocks.AIR.defaultBlockState(),3);
    }
    void use(){ EventItems.CHARGE.use(level,player,InteractionHand.MAIN_HAND); }
    void tick(MinecraftServer server){
        if(done || ++tick<5)return;
        try{
            if(level==null){setup(server);return;}
            drain();
            must(tick<1200,"timeout "+step+" core="+(core!=null)+" killed="+killed+" "+r.statusLine());
            player.setHealth(160);
            var bb=new AABB(center.add(-43,-14,-43),center.add(43,27,43));
            if(core==null)core=level.getEntitiesOfClass(RiftMobs.Core.class,bb).stream().findFirst().orElse(null);
            if(step==0){
                if(!killed){
                    var target=level.getEntitiesOfClass(RiftMobs.Carrier.class,bb).stream().filter(e->e.isAlive()).findFirst().orElse(null);
                    if(target!=null){
                        place(target.position().add(1.0,0,0));
                        must(target.hurtServer(level,level.damageSources().playerAttack(player),300),"legitimate participant kill refused");
                        killed=true;
                    }
                }
                var item=level.getEntitiesOfClass(ItemEntity.class,bb).stream().filter(e->e.getItem().is(EventItems.CHARGE)).findFirst().orElse(null);
                if(item==null||core==null)return;
                // The exact item minted by the normal carrier kill. Move it to the fixture's hand,
                // without recreating its token or mutating the encounter's receipt/charge table.
                player.setItemInHand(InteractionHand.MAIN_HAND,item.getItem().copy());item.discard();
                place(core.position().add(2.6,.01,0));use();
                must(player.isUsingItem(),"unblocked legitimate charge failed to start");
                wallAt=tick+24;step=1;return;
            }
            place(core.position().add(2.6,.01,0));
            if(step==1&&tick==wallAt){must(player.isUsingItem(),"charge canceled before the wall");wall(true);step=2;}
            if(step==2&&tick==wallAt+3){
                must(!player.isUsingItem(),"new wall failed to cancel active real charge");
                must(r.state().deliveries==0 && player.getMainHandItem().is(EventItems.CHARGE),"wall consumed a charge or granted wave progress");
                use();must(!player.isUsingItem(),"existing solid wall allowed channel to start");
                wall(false);use();must(player.isUsingItem(),"same item could not restart after removing wall");
                start=tick;step=3;
            }
            if(step==3&&tick==start+147){use();must(player.isUsingItem(),"duplicate same-item START interrupted native hold");}
            if(step==3&&tick>=start+304){
                must(r.state().deliveries>0,"duplicate native START discarded accepted centering time");
                must(r.state().deliveries==1 && player.getMainHandItem().isEmpty() && !player.isUsingItem(),"unblocked hold did not consume exactly once");
                done=true;
                System.out.println("WAVE12_LIVE_W1_PASS actualCarrierReceipt=true midHoldWallCanceled=true initialWallDenied=true duplicateNativeStartPreserved=true open300ConsumedExactlyOnce=true");
                server.halt(false);
            }
        }catch(Throwable failure){done=true;System.out.println("WAVE_ONE_CHARGE_SIGHT_FAIL");failure.printStackTrace();server.halt(false);}
    }
}
