package me.copimine.fabric;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.event.ArenaConfig;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Dedicated-server contact and packet receipt with authorized disposable embedded players. */
public final class SiegeAudienceFixture implements DedicatedServerModInitializer {
    private static final Vec3 ORIGIN=new Vec3(8.5,72,8.5), LAND=new Vec3(22.5,72,8.5);
    private record Avatar(ServerPlayer player,EmbeddedChannel wire){}
    private final List<Avatar> actors=new ArrayList<>(5);
    private final List<Protocol.Fx> events=new ArrayList<>();
    private final int[][] deliveries=new int[5][2];
    private SiegeBattery battery;
    private RiftMobs.Tower tower;
    private int age,arm=-1,stage=0,waiting=0;
    private boolean running,finished;

    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.siegeAudience"))throw new IllegalStateException("test-only module");
        ServerLifecycleEvents.SERVER_STARTED.register(server->{
            try {
                var level=server.overworld();
                // Local recipe: just a dry interception surface, no other saved map state.
                for(int cx=0;cx<2;cx++)for(int cz=0;cz<2;cz++)level.getChunk(cx,cz);
                for(int x=0;x<=31;x++)for(int z=0;z<=29;z++)level.setBlock(new BlockPos(x,71,z),Blocks.DEEPSLATE.defaultBlockState(),2);
                for(int i=0;i<5;i++)actors.add(join(server,level,i,i!=4));
                start(level,false);running=true;
            }catch(Throwable failure){fail(server,failure);}
        });
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(!running||finished)return;
            try { advance(server); } catch(Throwable failure){ fail(server,failure); }
        });
    }

    private static Avatar join(MinecraftServer server,ServerLevel level,int n,boolean negotiated){
        var profile=new GameProfile(UUID.nameUUIDFromBytes(("wave6-fixture-"+n).getBytes(java.nio.charset.StandardCharsets.UTF_8)),"SiegeDummy"+n);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,level,profile,cookie.clientInformation());var c=new Connection(PacketFlow.SERVERBOUND);
        var wire=new EmbeddedChannel(c);server.getPlayerList().placeNewPlayer(c,player,cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        if(negotiated)player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(
                RegistrationPayload.REGISTER,List.of(Protocol.Fx.ID.id(),Protocol.Shock.ID.id()))));
        return new Avatar(player,wire);
    }

    private void start(ServerLevel level,boolean cannon){
        tower=RiftMobs.TOWER.create(level,EntitySpawnReason.EVENT);
        need(tower!=null,"tower not registered");
        tower.snapTo(ORIGIN.x,ORIGIN.y,ORIGIN.z,0,0);
        tower.setup(417,cannon?5:4);tower.animate(false);
        need(level.addFreshEntity(tower) && tower.form()==(cannon?4:3),"artillery station");
        battery=new SiegeBattery(level,new ArenaConfig(level.dimension().identifier().toString(),ORIGIN.x,ORIGIN.y,ORIGIN.z,32,
                ORIGIN.x+8,ORIGIN.y,ORIGIN.z),events::add);
        age=0;arm=-1;waiting=0;
        for(int[] row:deliveries)java.util.Arrays.fill(row,0);
        for(var avatar:actors){avatar.player.setHealth(20);avatar.player.setDeltaMovement(Vec3.ZERO);}
    }

    private void advance(MinecraftServer server){
        if(waiting>0){
            if(--waiting==0)start(server.overworld(),true);
            return;
        }
        age++;
        for(var a:actors){a.player.snapTo(LAND.x,LAND.y,LAND.z,0,0);a.player.setDeltaMovement(Vec3.ZERO);}
        var party=new ArrayList<ServerPlayer>();
        party.add(actors.get(0).player); // already present when armed
        int since=arm<0?0:age-arm;
        if(arm>=0 && since>=24)party.add(actors.get(1).player); // sees a fresh warning at release
        if(arm>=0 && since>24)party.add(actors.get(2).player); // joined after release
        if(arm<0 || since<=24 || since>=28)party.add(actors.get(3).player); // leaves briefly, then same session re-enters
        party.add(actors.get(4).player); // legacy: did not advertise Fx
        events.clear();
        battery.tick(tower,party,true);
        if(arm<0&&battery.busy())arm=age;
        for(int i=0;i<actors.size();i++)capture(actors.get(i),deliveries[i]);
        if(arm>=0 && !battery.busy()){
            float[] hp=new float[5];
            for(int i=0;i<hp.length;i++)hp[i]=actors.get(i).player.getHealth();
            need(hp[0]<20 && hp[1]<20,"players who received both valid tells must take real contact damage: "+java.util.Arrays.toString(hp));
            need(deliveries[0][0]>=2&&deliveries[1][0]>0&&deliveries[2][0]==0&&deliveries[4][0]==0,
                    "expected directed packet history: "+java.util.Arrays.deepToString(deliveries));
            boolean baseline=Boolean.getBoolean("copimine.test.siegeAudience.baseline");
            if(baseline)need(hp[2]<20&&hp[3]<20&&hp[4]<20,"expected stock invisible/re-entry hits: "+java.util.Arrays.toString(hp));
            else need(hp[2]==20&&hp[3]==20&&hp[4]==20,"damage escaped a visible warning lease: "+java.util.Arrays.toString(hp));
            System.out.printf("SIEGE_W6_AUDIENCE_%s form=%s armedWitness=%.1f launchWitness=%.1f lateArrival=%.1f reentry=%.1f noChannel=%.1f%n",
                    baseline?"BASELINE_RED":"PASS",stage==0?"mortar":"cannon",hp[0],hp[1],hp[2],hp[3],hp[4]);
            tower.discard();
            if(stage==0){stage++;waiting=24;}else{finished=true;server.halt(false);}
        }
        need(age<420,"volley watchdog");
    }
    private static void capture(Avatar avatar,int[] receipts){
        Object packet;
        while((packet=avatar.wire.readOutbound())!=null){
            if(packet instanceof ClientboundKeepAlivePacket keep)avatar.player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(keep.getId()));
            if(packet instanceof ClientboundCustomPayloadPacket generic&&generic.payload() instanceof Protocol.Fx fx){
                if(fx.label().startsWith("siege_warning:"))receipts[0]++;
                if(fx.label().startsWith("cannon:")||fx.label().startsWith("stone:"))receipts[1]++;
            }
            ReferenceCountUtil.release(packet);
        }
    }
    private static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
    private void fail(MinecraftServer server,Throwable error){
        running=false;finished=true;System.err.println("SIEGE_W6_AUDIENCE_FAILED "+error.getMessage());error.printStackTrace();server.halt(false);
    }
}
