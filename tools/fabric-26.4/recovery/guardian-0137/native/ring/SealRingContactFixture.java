package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.LastSealController;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public final class SealRingContactFixture implements DedicatedServerModInitializer {
    final RiftService r=RiftService.get();
    final List<EmbeddedChannel> pipes=new ArrayList<>();
    ServerLevel level;
    ServerPlayer a,b;
    double x,y,z;
    int stage,start;
    float startHp,nearHp;
    long motionAt,missAt;
    Vec3 motionStart,prior,missDirection,missAway;
    boolean moved,ordinaryHit,nearCommitted,nearFinished,walkedAfterMiss,punished;
    LastSealController controller;
    LastSealController.Family middle,far;

    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.sealBattleTempo"))throw new IllegalStateException("fixture opt-in required");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    static void must(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static Field field(Object obj,String name)throws ReflectiveOperationException{
        var f=obj.getClass().getDeclaredField(name);f.setAccessible(true);return f;
    }
    ServerPlayer join(MinecraftServer server,String name,double dx){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var pipe=new EmbeddedChannel(connection);
        pipes.add(pipe);server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);p.setHealth(100);
        Object packet;ClientboundPlayerPositionPacket position=null;
        while((packet=pipe.readOutbound())!=null){
            if(packet instanceof ClientboundPlayerPositionPacket v)position=v;
            ReferenceCountUtil.release(packet);
        }
        if(position!=null){
            var v=position.change().position();
            p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(position.id(),v.x,v.y,v.z,p.getYRot(),p.getXRot()));
        }
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        place(p,new Vec3(x+dx,y,z));
        return p;
    }
    static void place(ServerPlayer p,Vec3 at){
        p.snapTo(at.x,at.y,at.z,0,0);
        p.setDeltaMovement(Vec3.ZERO);p.resetFallDistance();
    }
    Vec3 farSide(RiftMobs.Guardian boss,double distance){
        double dir=boss.getX()>=x?-1:1;
        return new Vec3(boss.getX()+dir*distance,boss.getY(),boss.getZ());
    }
    int acceptedHits, observedWave, secondStart;
    float lastHp;
    Object savedCast;
    private static java.lang.reflect.Method method(String name,Class<?>... arg) throws Exception{
        var access=LastSealController.class.getDeclaredMethod(name,arg);access.setAccessible(true);return access;
    }
    private void tick(MinecraftServer server){
        try{
            for(var pipe:pipes){Object packet;while((packet=pipe.readOutbound())!=null)ReferenceCountUtil.release(packet);}
            if(stage<0)return;
            int now=server.getTickCount();
            if(stage==0 && now>=20){
                level=server.overworld();var spawn=level.getRespawnData().pos();
                x=spawn.getX()+.5;z=spawn.getZ()+.5;level.getChunk(spawn);
                y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,(int)Math.floor(x),(int)Math.floor(z));
                a=join(server,"SealRingA",24);b=join(server,"SealRingB",-24);
                must(r.setArenaAt(server,x,y,z,42)==1,"arena setup");
                must(r.boss(a,4)==1,"enter Last Seal preview");
                controller=(LastSealController)field(r,"lastSeal").get(r);
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 75");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"difficulty normal");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"gamerule natural_regeneration false");
                start=now;stage=1;return;
            }
            if(stage==0)return;
            must(now-start<1650,"ring fixture timed out stage="+stage+" "+r.statusLine());
            var boss=r.bossMob();if(boss==null || !r.bossVulnerable(boss))return;
            if(stage==1){
                y=boss.getY();
                place(a,new Vec3(x,y,z+10));
                place(b,new Vec3(x+19,y,z));
                var begin=method("begin",ServerLevel.class,RiftMobs.Guardian.class,ServerPlayer.class,LastSealController.Family.class);
                must(!controller.active(), "normal heavy preempted explicit deterministic fixture");
                must((boolean)begin.invoke(controller,level,boss,b,LastSealController.Family.RING_WAVES),
                    "no real admissible RING cast on exposed flat fixture");
                savedCast=field(controller,"cast").get(controller);
                var axis=field(savedCast,"ringAxis").getDouble(savedCast);
                must(Math.abs(axis)<.05,"expected initially clear centered safe axis; got "+axis);
                lastHp=a.getHealth();startHp=b.getHealth();
                stage=2;return;
            }
            if(stage==2){
                place(a,new Vec3(x,y,z+10));
                place(b,new Vec3(x+19,y,z));
                if(a.getHealth()+.001<lastHp){
                    acceptedHits++;lastHp=a.getHealth();
                    System.out.println("COPIMINE_SEAL_RING actualContact="+acceptedHits+" hp="+lastHp+" wave="+field(savedCast,"wave").getInt(savedCast));
                }
                observedWave=Math.max(observedWave,field(savedCast,"wave").getInt(savedCast));
                must(b.getHealth()+.001>=startHp,"real player in safe lane took ring damage");
                if(controller.active())return;
                must(observedWave==3,"all three actual fronts not observed: "+observedWave);
                must(acceptedHits==1,"one-player-per-cast damage contract violated: "+acceptedHits);
                must(r.stop(a)==1,"test cleanup");
                System.out.println("COPIMINE_SEAL_RING_NATIVE_PASS castFronts="+observedWave+" oneAcceptedDirectHit="+acceptedHits+" safeLaneNoDamage=true");
                stage=-1;server.halt(false);
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_SEAL_RING_NATIVE_FAIL stage="+stage);
            failure.printStackTrace();stage=-1;server.halt(false);
        }
    }
}
