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
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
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

/** Native WARN/LIVE with a new wall outside the signed refuges. Uses real survival players and effects. */
public final class WaveFiveObstructedApproachFixture implements DedicatedServerModInitializer {
    private final RiftService r=RiftService.get();
    private ServerLevel level;
    private Peer anchor, subject;
    private int started=-1,liveSamples,blockedSamples,anchorHits;
    private boolean done,originalWarning,subjectWarning;
    private Vec3 trapped;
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
        if(!Boolean.getBoolean("copimine.test.waveFiveApproach"))throw new IllegalStateException("loopback fixture requires opt-in");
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
    private Vec3 sealApproach(){
        for(int i=0;i<32;i++){
            double angle=2*Math.PI*i/32;
            Vec3 scan=center.add(Math.cos(angle)*25,0,Math.sin(angle)*25);
            BlockPos foot=BlockPos.containing(scan);
            if(latest.refuges().stream().anyMatch(r->foot.getX()+4>=r.x()&&foot.getX()-4<r.x()+r.side()
                    &&foot.getZ()+4>=r.z()&&foot.getZ()-4<r.z()+r.side()))continue;
            for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)if(Math.max(Math.abs(x),Math.abs(z))==2)
                for(int y=0;y<3;y++)level.setBlockAndUpdate(foot.offset(x,y,z),Blocks.DEEPSLATE_TILES.defaultBlockState());
            System.out.println("WAVE5_FIXTURE_WALL: closed 5x5, three-high perimeter outside all refuges");
            return new Vec3(foot.getX()+.5,foot.getY(),foot.getZ()+.5);
        }
        throw new AssertionError("no test site away from refuges");
    }
    private boolean exposed(Peer p){return p.p.hasEffect(MobEffects.WITHER);}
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
            must(now-started<4000,"wave timeout: "+r.statusLine());
            must(!r.phase().name().equals("RECOVERY_REQUIRED"),"unrelated players entered recovery: "+r.statusLine());
            drain(anchor);drain(subject);
            if(trapped==null&&latest!=null&&latest.stage()==WaveFiveFogFrame.WARN&&latest.stageAge()>=32)trapped=sealApproach();
            place(anchor.p,safeOutside(15));
            place(subject.p,trapped==null?safeOutside(22):trapped);
            var bounds=new AABB(center.x-45,center.y-5,center.z-45,center.x+45,center.y+12,center.z+45);
            if(latest==null||latest.stage()==WaveFiveFogFrame.COMBAT)
                for(var mob:level.getEntitiesOfClass(RiftMobs.Riftling.class,bounds,m->m.isAlive()))
                    mob.hurtServer(level,level.damageSources().playerAttack(anchor.p),9000);
            for(var f:anchor.frames)if(f.stage()==WaveFiveFogFrame.WARN&&f.stageAge()<=25)originalWarning=true;
            for(var f:subject.frames)if(f.stage()==WaveFiveFogFrame.WARN&&f.stageAge()<=25)subjectWarning=true;
            if(latest==null||latest.stage()!=WaveFiveFogFrame.LIVE||trapped==null)return;
            boolean baseline=Boolean.getBoolean("copimine.test.waveFiveBaseline");
            for(var f:subject.frames)if(f.stage()==WaveFiveFogFrame.LIVE){
                blockedSamples++;
                if(!baseline)must((f.flags()&WaveFiveFogFrame.EXPOSED)==0,"blocked actor falsely notified of personal exposure");
            }
            for(var f:anchor.frames)if(f.stage()==WaveFiveFogFrame.LIVE)
                must((f.flags()&WaveFiveFogFrame.EXPOSED)!=0,"reachable control lost the personal exposure flag");
            liveSamples++;
            if(exposed(anchor))anchorHits++;
            if(exposed(subject)){
                must(baseline,"BLOCKED_WARNED_PLAYER_EXPOSED after refuge route closed");
                must(originalWarning&&subjectWarning,"fixture must genuinely see WARN for both players");
                System.out.println("WAVE5_BLOCKED_ROUTE_BASELINE_RED trappedWither=true genuineWarning=true");
                done=true;server.halt(false);return;
            }
            if(liveSamples>=25){
                must(!baseline,"baseline unexpectedly protected blocked actor");
                must(originalWarning&&subjectWarning&&blockedSamples>=1&&anchorHits>=1,
                        "fixture must show WARN and LIVE to both, and preserve pressure on the reachable path");
                System.out.println("WAVE5_BLOCKED_ROUTE_PASS fogVisible=true blockedExposure=0 reachableExposure="+anchorHits);
                done=true;server.halt(false);
            }
        }catch(Throwable failure){
            failure.printStackTrace();
            System.err.println("WAVE5_BLOCKED_ROUTE_FAIL "+failure+" status="+r.statusLine());
            done=true;
            server.halt(false);
        }
    }
}
