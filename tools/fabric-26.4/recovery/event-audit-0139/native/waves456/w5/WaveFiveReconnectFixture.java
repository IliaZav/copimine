package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.WaveFiveFogFrame;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Same-UUID, new PLAY connection during native LIVE. Neither a forced cast nor a mocked eligibility test. */
public final class WaveFiveReconnectFixture implements DedicatedServerModInitializer {
    private final RiftService r=RiftService.get();
    private ServerLevel level;
    private Peer anchor, subject;
    private int started=-1,rejoined=-1,originalLiveCycle=-1;
    private int newLivePackets,protectedTicks;
    private boolean done,normalExposure,originalWarning,followingWarning;
    private Vec3 center;
    private WaveFiveFogFrame latest;

    private static final class Peer {
        final ServerPlayer p;
        final EmbeddedChannel chan;
        final List<WaveFiveFogFrame> frames=new ArrayList<>();
        Peer(ServerPlayer p, EmbeddedChannel chan){this.p=p;this.chan=chan;}
    }
    private static void must(boolean condition,String failure){if(!condition)throw new AssertionError(failure);}
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.waveFiveReconnect"))throw new IllegalStateException("loopback fixture requires opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private Peer join(MinecraftServer server,UUID uuid,String name,Vec3 at){
        var profile=new GameProfile(uuid,name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(160);
        p.setHealth(160);
        ClientboundPlayerPositionPacket position=null;
        Object packet;
        while((packet=channel.readOutbound())!=null){
            if(packet instanceof ClientboundPlayerPositionPacket v) position=v;
            ReferenceCountUtil.release(packet);
        }
        if(position!=null){
            var v=position.change().position();
            p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(position.id(),v.x,v.y,v.z,p.getYRot(),p.getXRot()));
        }
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        must(p.connection.hasClientLoaded(),"real play loading acknowledgment not accepted");
        p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER,List.of(WaveFiveFogFrame.ID.id()))));
        must(ServerPlayNetworking.canSend(p,WaveFiveFogFrame.ID),"real Fabric fog registration not accepted");
        place(p,at);
        return new Peer(p,channel);
    }
    private static void place(ServerPlayer p,Vec3 at){
        p.snapTo(at.x,at.y,at.z,0,0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }
    private void packet(Peer peer,Object packet){
        if(packet instanceof ClientboundKeepAlivePacket keepalive)
            peer.p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(keepalive.getId()));
        else if(packet instanceof BundlePacket<?> bundle)
            for(var sub:bundle.subPackets())packet(peer,sub);
        else if(packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof WaveFiveFogFrame fog){
            peer.frames.add(fog);
            if(peer==anchor && fog.stage()>=WaveFiveFogFrame.COMBAT)latest=fog;
        }
    }
    private void drain(Peer peer){
        peer.frames.clear();
        Object packet;
        while((packet=peer.chan.readOutbound())!=null){packet(peer,packet);ReferenceCountUtil.release(packet);}
    }
    private Vec3 safeOutside(double offset){
        for(int i=0;i<32;i++){
            double angle=2*Math.PI*i/32;
            var at=center.add(Math.cos(angle)*offset,0,Math.sin(angle)*offset);
            if(latest==null || latest.refuges().stream().noneMatch(f->at.x>=f.x() && at.x<f.x()+f.side() && at.z>=f.z() && at.z<f.z()+f.side()))return at;
        }
        throw new AssertionError("all flat probe sites unexpectedly occupied by refuges");
    }
    private boolean exposed(Peer p){return p.p.hasEffect(MobEffects.WITHER) || p.p.hasEffect(MobEffects.SLOWNESS);}
    private void tick(MinecraftServer server){
        try{
            if(done)return;
            int now=server.getTickCount();
            if(started<0){
                if(now<20)return;
                level=server.overworld();
                var spawn=level.getRespawnData().pos();
                for(int cx=-3;cx<=3;cx++)for(int cz=-3;cz<=3;cz++)level.getChunk((spawn.getX()>>4)+cx,(spawn.getZ()>>4)+cz);
                center=new Vec3(spawn.getX()+.5,level.getHeight(Heightmap.Types.MOTION_BLOCKING,spawn.getX(),spawn.getZ()),spawn.getZ()+.5);
                anchor=join(server,UUID.randomUUID(),"FogAnchor",center.add(14,0,0));
                subject=join(server,UUID.randomUUID(),"FogReturn",center.add(-14,0,0));
                must(r.setArenaAt(server,center.x,center.y,center.z,40)==1,"arena setup failed");
                must(r.wave(anchor.p,5)==1,"could not start Wave V practice");
                must(!r.state().official,"fixture must not start official event");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 100");
                started=now;
                return;
            }
            must(now-started<4000,"wave timeout: "+r.statusLine()+" live=" + originalLiveCycle+" new="+newLivePackets+" grace="+protectedTicks);
            must(!r.phase().name().equals("RECOVERY_REQUIRED"),"event incorrectly entered recovery: "+r.statusLine());
            drain(anchor);
            drain(subject);
            place(anchor.p,safeOutside(19));
            place(subject.p,safeOutside(22));
            var bounds=new AABB(center.x-45,center.y-5,center.z-45,center.x+45,center.y+12,center.z+45);
            if(latest==null || latest.stage()==WaveFiveFogFrame.COMBAT || latest.stage()==WaveFiveFogFrame.RECOVER)
                for(var mob:level.getEntitiesOfClass(RiftMobs.Riftling.class,bounds,m->m.isAlive()))
                    mob.hurtServer(level,level.damageSources().playerAttack(anchor.p),9000);
            for(var f:anchor.frames)if(f.stage()==WaveFiveFogFrame.WARN && f.cycle()==0)originalWarning=true;
            if(rejoined<0 && latest!=null && latest.stage()==WaveFiveFogFrame.LIVE && latest.cycle()==0 && exposed(anchor)){
                must(originalWarning,"anchor got exposed without original WARN in test fixture");
                normalExposure=true;
                originalLiveCycle=latest.cycle();
                var gone=subject;
                var uuid=gone.p.getUUID();
                server.getPlayerList().remove(gone.p);
                must(server.getPlayerList().getPlayer(uuid)==null,"native removal failed");
                gone.chan.finishAndReleaseAll();
                subject=join(server,uuid,"FogReturn",safeOutside(22));
                must(subject.p!=gone.p && subject.p.connection!=gone.p.connection,"not a new connection");
                rejoined=now;
                return;
            }
            if(rejoined<0)return;
            for(var f:subject.frames){
                if(f.cycle()==originalLiveCycle && f.stage()==WaveFiveFogFrame.LIVE)newLivePackets++;
                if(f.cycle()>originalLiveCycle && f.stage()==WaveFiveFogFrame.WARN)followingWarning=true;
            }
            if(latest!=null && latest.cycle()==originalLiveCycle && latest.stage()==WaveFiveFogFrame.LIVE){
                must(!exposed(subject),"UNWARNED_REJOIN_EXPOSED actual fog effect before its own warning, livePackets="+newLivePackets);
                protectedTicks++;
            }
            if(followingWarning && latest!=null && latest.cycle()>originalLiveCycle && latest.stage()==WaveFiveFogFrame.LIVE && exposed(subject)){
                must(normalExposure && protectedTicks>=25 && newLivePackets>=1,"returning player must see live mesh but stay protected until next warn");
                System.out.println("WAVE_FIVE_RECONNECT_PASS sameUUID=true separatedConnection=true liveVisible="+newLivePackets
                    +" protectedTicks="+protectedTicks+" nextWarningNormalExposure=true");
                done=true;
                server.halt(false);
            }
        }catch(Throwable failure){
            failure.printStackTrace();
            System.err.println("WAVE_FIVE_RECONNECT_FAIL "+failure+" status="+r.statusLine());
            done=true;
            server.halt(false);
        }
    }
}
