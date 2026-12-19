package me.copimine.defense.fixture;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.Map;
import java.util.UUID;
import me.copimine.defense.MovementAuditModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public final class ObserveWorld implements DedicatedServerModInitializer{
    ServerPlayer player; EmbeddedChannel ch;
    double x,y,z;
    int tick; boolean over;
    public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.defenseWorld"))throw new IllegalStateException("loopback fixture only");
        ServerTickEvents.END_SERVER_TICK.register(this::run);
    }
    void require(boolean value,String what){if(!value)throw new AssertionError(what);}
    private Object liveTrack() throws Exception{
        var field=MovementAuditModule.class.getDeclaredField("TRACK");field.setAccessible(true);
        var map=(Map<?,?>)field.get(null);
        return map.get(player.getUUID());
    }
    void move(double at){
        player.snapTo(at,y,z,0,0);
        player.setOnGround(true);
        player.setDeltaMovement(Vec3.ZERO);
    }
    void run(MinecraftServer s){
        if(over)return;
        try{
            if(s.getTickCount()<25)return;
            if(player==null){
                var w=s.overworld();
                x=.5;y=80;z=.5;
                for(int at=-1;at<=24;at++){
                    var floor=new BlockPos(at,79,0);
                    w.getChunk(floor);
                    w.setBlockAndUpdate(floor,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    require(w.getBlockState(floor).isSolidRender()&&w.getBlockState(floor.above()).isAir()
                        &&w.getBlockState(floor.above(2)).isAir(),"fixture supported lane");
                }
                var gp=new GameProfile(UUID.fromString("de0fece0-0015-4000-8000-0123456789ab"),"DefenseFixture");
                var cookie=CommonListenerCookie.createInitial(gp,false);
                var c=new Connection(PacketFlow.SERVERBOUND);
                ch=new EmbeddedChannel(c);
                player=new ServerPlayer(s,w,gp,cookie.clientInformation());
                s.getPlayerList().placeNewPlayer(c,player,cookie);
                player.setGameMode(GameType.SURVIVAL);
                player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
                move(x);
                return;
            }
            Object p;
            while((p=ch.readOutbound())!=null)try{
                if(p instanceof ClientboundKeepAlivePacket keep)player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(keep.getId()));
            }finally{ReferenceCountUtil.release(p);}
            tick++;
            if(tick==1)require(liveTrack()!=null,"observe entrypoint should enroll an ordinary synthetic session");
            if(tick<=120)move(x+tick*.13);
            if(tick==121){
                var old=liveTrack();
                require(old!=null,"tracked player must exist before normal server teleport");
                player.connection.teleport(x+2,y,z,0,0);
                require(liveTrack()!=old&&liveTrack()!=null,"native teleport refreshes observation grace");
            }
            if(tick>=122&&tick<=245){
                if(tick==145)player.addEffect(new MobEffectInstance(MobEffects.SPEED,40,0));
                move(x+2+(tick-122)*.10);
            }
            if(tick==250){
                require(player.isAlive()&&!player.hasDisconnected()&&!s.getPlayerList().isOp(player.nameAndId()),"ordinary account stays attached");
                require(liveTrack()!=null,"observer remained live");
                System.out.println("COPIMINE_DEFENSE_BENIGN_WORLD_PASS observe=true branch=accepted_positions nativeTeleportGrace=true ordinaryPotion=true noSanctions=true");
                over=true;s.halt(false);
            }
        }catch(Throwable failure){failure.printStackTrace();System.err.println("COPIMINE_DEFENSE_BENIGN_WORLD_FAIL");over=true;s.halt(false);}
    }
}
