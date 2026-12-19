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

public final class SealBeamDepartingBaitFixture implements DedicatedServerModInitializer {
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
    long castOpened;
    boolean brokeCover,nearHit,baitRemoved;
    long removalRequested=-1;
    Vec3 lockedDirection;
    Object beam;
    final java.util.List<net.minecraft.core.BlockPos> added=new java.util.ArrayList<>();
    void wall(boolean add){
        var at=net.minecraft.core.BlockPos.containing(x+17,y,z);
        if(add){
            for(int dz=-4;dz<=4;dz++)for(int dy=0;dy<6;dy++){
                var cell=at.offset(0,dy,dz);
                must(level.getBlockState(cell).isAir(),"beam test wall would edit existing terrain");
                added.add(cell);
                must(level.setBlockAndUpdate(cell,net.minecraft.world.level.block.Blocks.POLISHED_DEEPSLATE.defaultBlockState()),"test wall placement");
            }
        }else for(var cell:added)
            must(level.setBlockAndUpdate(cell,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()),"test wall removal");
    }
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
                a=join(server,"SealBeamA",25);b=join(server,"SealBeamB",-24);
                must(r.setArenaAt(server,x,y,z,42)==1,"arena setup");
                must(r.boss(a,4)==1,"enter Last Seal preview");
                controller=(LastSealController)field(r,"lastSeal").get(r);
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 78");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"difficulty normal");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"gamerule natural_health_regeneration false");
                start=now;stage=1;return;
            }
            if(stage==0)return;
            must(now-start<1650,"beam fixture timed out stage="+stage+" "+r.statusLine());
            var boss=r.bossMob();if(boss==null || !r.bossVulnerable(boss))return;
            long time=r.bossTick();
            if(stage==1){
                y=boss.getY();
                place(a,new Vec3(x+31,y,z));
                place(b,new Vec3(x+23,y,z));
                startHp=a.getHealth();nearHp=b.getHealth();
                wall(true);
                var begin=method("begin",ServerLevel.class,RiftMobs.Guardian.class,ServerPlayer.class,LastSealController.Family.class);
                must(!controller.active(), "another heavy preempted explicit deterministic fixture");
                var aim=a.position().add(0,1,0);
                var facing=aim.subtract(boss.position());
                var origin=me.copimine.client.GuardianChestSocket.beam(boss.position(),Math.atan2(-facing.x,facing.z),50,boss.tickCount+50);
                var dir=aim.subtract(origin).normalize();
                var nominal=origin.add(dir.scale(42));
                var raw=level.clip(new net.minecraft.world.level.ClipContext(origin,nominal,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,boss)).getLocation();
                var clipped=(Vec3)method("beamEnd",ServerLevel.class,RiftMobs.Guardian.class,Vec3.class,Vec3.class,double.class)
                    .invoke(controller,level,boss,origin,dir,64d);
                System.out.println("COPIMINE_SEAL_BEAM_DIAG boss="+boss.position()+" aim="+aim+" origin="+origin+" dir="+dir
                    +" arena="+r.bossArena().radius()+" wallX="+Math.floor(x+17)+" raw="+raw+" clipped="+clipped);
                must((boolean)begin.invoke(controller,level,boss,a,LastSealController.Family.BEAM),
                    "no real admissible BEAM cast toward the test wall");
                beam=field(controller,"cast").get(controller);
                lockedDirection=(Vec3)field(beam,"direction").get(beam);
                var warning=(Vec3)field(beam,"warningEnd").get(beam);
                must(warning!=null && warning.x <= Math.floor(x+17)+.02,"warning escaped original wall: "+warning);
                castOpened=time;stage=2;return;
            }
            if(stage==2){
                must(b.getHealth()+.001>=nearHp,"removing cover expanded real beam into unmarked space");
                long age=time-castOpened;
                if(!brokeCover && age>=42){
                    wall(false);brokeCover=true;
                    System.out.println("COPIMINE_SEAL_BEAM coverRemovedAt="+age);
                }
                if(age<54)must(a.getHealth()+.001>=startHp,"target behind old wall took damage");
                if(a.getHealth()+.001<startHp && !nearHit){
                    nearHit=true;
                    System.out.println("COPIMINE_SEAL_BEAM closePlayerDamagedAt="+age+" actualHp="+a.getHealth());
                    removalRequested=age;
                    server.getPlayerList().remove(a);
                }
                if(removalRequested>=0 && server.getPlayerList().getPlayer(a.getUUID())==null && !baitRemoved){
                    baitRemoved=true;
                    System.out.println("COPIMINE_SEAL_BEAM originalBaitRemovedAt="+age);
                }
                if(removalRequested>=0&&age-removalRequested>6)must(baitRemoved,"original bait did not actually leave the server");
                place(b,new Vec3(x+23,y,z+(baitRemoved?6:0)));
                if(age>=54 && !nearHit)place(a,new Vec3(x+15,y,z));
                if(controller.active()){
                    must(lockedDirection.equals(field(beam,"direction").get(beam))
                        && a.getUUID().equals(field(beam,"target").get(beam)), "the active ray retargeted after its bait left");
                    return;
                }
                must(nearHit,"beam did not damage visible player within the warned area");
                must(baitRemoved,"original bait was not removed");
                must(server.getPlayerList().getPlayer(b.getUUID())==b && b.isAlive(),"the second participant did not remain");

                must(age==480,"beam changed accepted 50/400/30 cycle: "+age);
                @SuppressWarnings("unchecked") var ready=(java.util.Map<LastSealController.Family,Long>)field(controller,"ready").get(controller);
                long cd=ready.getOrDefault(LastSealController.Family.BEAM,0L)-time;
                must(cd==2400,"cooldown not 2400 ticks after terminal: "+cd);
                must(r.stop(b)==1,"test cleanup");
                System.out.println("COPIMINE_SEAL_BEAM_BAIT_NATIVE_PASS closeHit=true formerCoverProtected=true originalBaitLeft=true noRetarget=true fullCycle="+age+" active=400 cooldown="+cd);
                stage=-1;server.halt(false);
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_SEAL_BEAM_BAIT_NATIVE_FAIL stage="+stage);
            failure.printStackTrace();stage=-1;server.halt(false);
        }
    }
}
