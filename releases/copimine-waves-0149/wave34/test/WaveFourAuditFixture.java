package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.WaveFourFrame;
import me.copimine.fabric.event.WaveFourFlight;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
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

/** Actual swept block and player contacts in a disposable arena plus native obelisk reflection. */
public final class WaveFourAuditFixture implements DedicatedServerModInitializer {
    private final RiftService r=RiftService.get();
    private ServerLevel level;
    private Peer first,second;
    private Vec3 center;
    private int started=-1,accepted,firstChargedSlot=-1;
    private boolean retainedTarget;
    private boolean done,showFormation,showWarning,showRelease,showClear;
    private static final class Peer {
        final ServerPlayer p;
        final EmbeddedChannel chan;
        final List<WaveFourFrame> frames=new ArrayList<>();
        Peer(ServerPlayer p, EmbeddedChannel chan){this.p=p;this.chan=chan;}
    }
    private static void must(boolean condition,String failure){if(!condition)throw new AssertionError(failure);}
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
            new RegistrationPayload(RegistrationPayload.REGISTER,List.of(WaveFourFrame.ID.id()))));
        must(ServerPlayNetworking.canSend(p,WaveFourFrame.ID),"real Fabric fog registration not accepted");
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
        else if(packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof WaveFourFrame fog){
            peer.frames.add(fog);
        }
    }
    private void drain(Peer peer){
        peer.frames.clear();
        Object packet;
        while((packet=peer.chan.readOutbound())!=null){packet(peer,packet);ReferenceCountUtil.release(packet);}
    }
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.waveFourAudit"))throw new IllegalStateException("loopback fixture requires opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private void touchGeometry(){
        var x=center.x; var y=center.y; var z=center.z+10;
        var a=new Vec3(x-4,y+1.24,z); var b=new Vec3(x+4,y+1.24,z);
        place(second.p,new Vec3(x+3,y,z));
        var noWall=WaveFourFlight.first(level,r.arena(),a,b,List.of(second.p),null);
        must(noWall.kind()==WaveFourFlight.Kind.PLAYER && noWall.player()==second.p,
            "clear swept segment should contact actual player");
        var block=BlockPos.containing(x,y+1.24,z);
        var original=level.getBlockState(block);
        try{
            level.setBlock(block,Blocks.OBSIDIAN.defaultBlockState(),2);
            var wall=WaveFourFlight.first(level,r.arena(),a,b,List.of(second.p),null);
            must(wall.kind()==WaveFourFlight.Kind.BLOCK && wall.at().x()<noWall.at().x(),
                "new terrain must stop projectile before protected player");
        }finally{level.setBlock(block,original,2);}
        place(second.p,new Vec3(x+3,y+3,z));
        must(WaveFourFlight.first(level,r.arena(),a,b,List.of(second.p),null).kind()==WaveFourFlight.Kind.NONE,
            "horizontal swept segment should miss other floor");
        place(second.p,center.add(-7,0,9));
    }

    private void tick(MinecraftServer server){
        try{
            if(done)return;
            int now=server.getTickCount();
            if(started<0){
                if(now<20)return;
                level=server.overworld();var spawn=level.getRespawnData().pos();
                for(int cx=-3;cx<=3;cx++)for(int cz=-3;cz<=3;cz++)level.getChunk((spawn.getX()>>4)+cx,(spawn.getZ()>>4)+cz);
                center=new Vec3(spawn.getX()+.5,level.getHeight(Heightmap.Types.MOTION_BLOCKING,spawn.getX(),spawn.getZ()),spawn.getZ()+.5);
                first=join(server,UUID.randomUUID(),"ObeliskTestA",center.add(11,0,2));
                second=join(server,UUID.randomUUID(),"ObeliskTestB",center.add(-7,0,9));
                must(r.setArenaAt(server,center.x,center.y,center.z,40)==1,"arena setup failed");
                touchGeometry();
                second.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(
                        RegistrationPayload.UNREGISTER,List.of(WaveFourFrame.ID.id()))));
                must(!ServerPlayNetworking.canSend(second.p,WaveFourFrame.ID),"second channel unexpectedly active");
                place(first.p,center);
                place(second.p,center.add(-31,0,0));
                must(r.wave(first.p,4)==1 && !r.state().official,"practice launch failed");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 100");
                started=now;
                return;
            }
            must(now-started<2300,"wave timeout, accepted="+accepted+", "+r.statusLine());
            must(!r.phase().name().equals("RECOVERY_REQUIRED"),"event incorrectly entered recovery: "+r.statusLine());
            drain(first);
            drain(second);
            for(var f:first.frames){
                if(f.mode()==WaveFourFrame.CLEAR)showClear=true;
                if(f.mode()==WaveFourFrame.ACTIVE){
                    showFormation|=f.towers().size()==3;
                    showWarning|=f.towers().stream().anyMatch(t->t.mode()==WaveFourFrame.TOWER_CHARGE);
                    showRelease|=!f.orbs().isEmpty();
                }
            }
            if(!retainedTarget){
                var bounds=new AABB(center.x-45,center.y-5,center.z-45,center.x+45,center.y+30,center.z+45);
                if(firstChargedSlot<0){
                    for(var f:first.frames){
                        var t=f.towers().stream().filter(v->v.mode()==WaveFourFrame.TOWER_CHARGE).findFirst().orElse(null);
                        if(t==null)continue;
                        firstChargedSlot=t.slot();
                        var mouth=new Vec3(t.x(),t.y()+2.22,t.z());
                        var towards=center.subtract(mouth).multiply(1,0,1).normalize();
                        place(first.p,mouth.add(towards.scale(10)).multiply(1,0,1).add(0,center.y,0));
                        place(second.p,mouth.add(towards.scale(3.1)).multiply(1,0,1).add(0,center.y,0));
                        second.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(
                                RegistrationPayload.REGISTER,List.of(WaveFourFrame.ID.id()))));
                        must(ServerPlayNetworking.canSend(second.p,WaveFourFrame.ID),"fixture did not restore second receive channel");
                        break;
                    }
                }else{
                    var tower=level.getEntitiesOfClass(RiftMobs.Obelisk.class,bounds,v->v.index==firstChargedSlot)
                            .stream().findFirst().orElse(null);
                    if(tower!=null)for(var orb:level.getEntitiesOfClass(RiftMobs.Fireball.class,bounds,v->v.owner()==tower.getId())){
                        if(Boolean.getBoolean("copimine.test.wave34.baseline")&&orb.target()==second.p.getId()){
                            System.out.println("WAVE4_BASELINE_RED retargetedCloser=true");
                            done=true;server.halt(false);return;
                        }
                        must(orb.target()==first.p.getId(),"released orb picked the new closer player during warning");
                        var expected=first.p.getEyePosition().add(0,-.52,0).subtract(orb.position()).normalize();
                        must(expected.dot(orb.getDeltaMovement().normalize())>.99,"shot did not snapshot target's current position at release");
                        retainedTarget=true;
                        System.out.println("WAVE4_COMMITTED_TARGET_PASS livePosition=true newCloserIgnored=true");
                        break;
                    }
                }
                if(!retainedTarget)return;
            }
            if(r.state().progress>=3){
                must(accepted>=9 && showFormation && showWarning && showRelease,"destruction ignored authentic warning and three reflections");
                must(r.stop(first.p)==1,"could not stop W4 practice");
                drain(first);
                showClear|=first.frames.stream().anyMatch(f->f.mode()==WaveFourFrame.CLEAR);
                var bounds=new AABB(center.x-45,center.y-5,center.z-45,center.x+45,center.y+30,center.z+45);
                must(level.getEntitiesOfClass(RiftMobs.Fireball.class,bounds,f->f.isAlive()).isEmpty(),"orb leaked after stop");
                must(showClear,"no typed clear on stop");
                System.out.println("WAVE_FOUR_AUDIT_PASS wallBeforePlayer=true otherFloorSafe=true warns=true orbShown=true reflected="+accepted+" allThreeDestroyed=true typedClear=true");
                done=true;server.halt(false);
                return;
            }
            var bounds=new AABB(center.x-45,center.y-5,center.z-45,center.x+45,center.y+30,center.z+45);
            boolean approached=false;
            for(var f:level.getEntitiesOfClass(RiftMobs.Fireball.class,bounds,f->f.isAlive()&&!f.reflected)){
                var at=f.position(); var d=f.getDeltaMovement().normalize();
                var near=at.subtract(d.scale(.98)).add(0,-1.62,0);
                if(r.arena().distanceSqr(near.x,near.z)>35*35)continue;
                place(first.p,near);
                approached=true;
                if(f.hurtServer(level,level.damageSources().playerAttack(first.p),4)){
                    accepted++;
                    break;
                }
            }
            if(!approached)place(first.p,center.add(11,0,2));
        }catch(Throwable failure){
            failure.printStackTrace();
            System.err.println("WAVE_FOUR_AUDIT_FAIL "+failure+" status="+r.statusLine());
            done=true;server.halt(false);
        }
    }
}
