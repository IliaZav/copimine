package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegeVisualFrame;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import me.copimine.fabric.ArtilleryProbe;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Separate local test mod. Placement, AI, movement and the collision path are the real ones. */
public final class SiegeTerrainFixture implements DedicatedServerModInitializer {
    final RiftService r=RiftService.get();
    final List<Integer> cleared=new ArrayList<>();
    final boolean visuals=Boolean.getBoolean("copimine.test.siege.visuals");
    final List<Protocol.Fx> cues=new ArrayList<>();
    int fronts,exposedAt;
    final int stages=Math.clamp(Integer.getInteger("copimine.test.siege.stages",2),1,7);
    boolean defeated;
    final boolean stairs=Boolean.getBoolean("copimine.test.siege.stairs");
    boolean forcedFault;
    ArtilleryProbe artillery;
    Vec3 previousRam;
    ServerPlayer bait;
    ServerLevel level;
    EmbeddedChannel channel;
    int x,y,z,started,lastRamMode;
    boolean done;
    UUID arranged;
    double maxTravel;
    Vec3 ramOrigin;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.siege"))throw new IllegalStateException("test-only mod requires explicit opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    static void require(boolean passed,String detail){if(!passed)throw new AssertionError(detail);}
    private <T extends Entity> List<T> alive(Class<T> type){
        return level.getEntitiesOfClass(type,new AABB(x-46,y-10,z-46,x+46,y+30,z+46),Entity::isAlive);
    }
    private void terrain(){
        // Five-block raised plateau, lower edges, a trench and a two-block
        // obstacle rejecting the natural first tower footprint at +22/+0.
        for(int dx=-38;dx<=38;dx++)for(int dz=-38;dz<=38;dz++){
            double radius=Math.hypot(dx,dz);
            if(radius>38)continue;
            int rise=(dx<=-26&&dz>=5&&dz<=15)?0:radius>35?2:5;
            for(int dy=0;dy<rise;dy++)
                level.setBlock(new BlockPos(x+dx,y+dy,z+dz),Blocks.STONE.defaultBlockState(),2);
        }
        level.setBlock(new BlockPos(x+22,y+5,z),Blocks.OBSIDIAN.defaultBlockState(),2);
        level.setBlock(new BlockPos(x+22,y+6,z),Blocks.OBSIDIAN.defaultBlockState(),2);
    }
    private ServerPlayer spawnBait(MinecraftServer server){
        var profile=new GameProfile(UUID.randomUUID(),"SiegeFixtureBait");
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        channel=new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        if(visuals){
            p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
            p.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(
                    new net.fabricmc.fabric.impl.networking.RegistrationPayload(
                            net.fabricmc.fabric.impl.networking.RegistrationPayload.REGISTER,
                            List.of(Protocol.Fx.ID.id(),Protocol.Shock.ID.id()))));
        }
        p.snapTo(x+.5,y+5,z+.5,0,0);
        // The fixture only drives aim. The ram, tower and enemy rules are unchanged.
        p.setGameMode(GameType.CREATIVE);
        return p;
    }
    private Vec3 offset(RiftMobs.Tower t,double dx,double dz,double distance){
        return new Vec3(t.getX()+dx*distance,t.getY(),t.getZ()+dz*distance);
    }
    private boolean legal(Vec3 p,AABB relative,Entity entity){
        var b=relative.move(p);
        return Math.hypot(p.x-x-.5,p.z-z-.5)<36 && level.noCollision(entity,b)
                && !level.containsAnyLiquid(b)
                && level.getBlockState(BlockPos.containing(p.x,p.y-.1,p.z))
                .isFaceSturdy(level,BlockPos.containing(p.x,p.y-.1,p.z),Direction.UP);
    }
    private void arrange(RiftMobs.Ram ram,RiftMobs.Tower tower){
        var ramBox=ram.getBoundingBox().move(ram.position().scale(-1));
        var playerBox=bait.getBoundingBox().move(bait.position().scale(-1));
        for(int direction=0;direction<8;direction++){
            double angle=direction*Math.PI/4;
            double dx=Math.cos(angle),dz=Math.sin(angle);
            var from=offset(tower,dx,dz,10.5);
            var beyond=offset(tower,dx,dz,-5.5);
            if(!legal(from,ramBox,ram)||!legal(beyond,playerBox,bait))continue;
            boolean usable=true;
            for(double d=10;d>=4.5;d-=.4)
                if(!legal(offset(tower,dx,dz,d),ramBox,ram)){usable=false;break;}
            if(!usable)continue;
            float yaw=(float)Math.toDegrees(Math.atan2(dx,-dz));
            ram.snapTo(from.x,from.y,from.z,yaw,0);
            ram.setDeltaMovement(Vec3.ZERO);
            bait.snapTo(beyond.x,beyond.y,beyond.z,yaw,0);
            bait.setDeltaMovement(Vec3.ZERO);
            ramOrigin=from;
            arranged=tower.getUUID();
            return;
        }
        throw new AssertionError("test terrain has no collision-free bait lane for tower "+tower.form());
    }
    private void drain(){
        if(channel==null)return;
        Object message;
        while((message=channel.readOutbound())!=null){
            if(visuals && message instanceof ClientboundCustomPayloadPacket payload){
                if(payload.payload() instanceof Protocol.Fx cue && cue.label().startsWith("siege_"))cues.add(cue);
                if(payload.payload() instanceof Protocol.Shock f && f.tick()>=0)fronts++;
            }
            if(visuals && message instanceof net.minecraft.network.protocol.common.ClientboundKeepAlivePacket ka)
                bait.connection.handleKeepAlive(new net.minecraft.network.protocol.common.ServerboundKeepAlivePacket(ka.getId()));
            ReferenceCountUtil.release(message);
        }
    }
    private long observed(String label){return cues.stream().filter(p->p.label().equals(label)).count();}
    private void complete(MinecraftServer server){
        require(r.stop(bait)==1,"wave cleanup failed");
        if(visuals){
            drain();
            require(observed(SiegeVisualFrame.CHARGE)>=7 && observed(SiegeVisualFrame.PLATE)==7,"volley/plate packets drifted from all seven contacts");
            require(observed(SiegeVisualFrame.HORN_PREP)>=1 && observed(SiegeVisualFrame.HORN_HIT)>=1,"exposed Ram missed its native horn phases");
            require(fronts>0 && observed(SiegeVisualFrame.HOOF)==fronts,"missing actual shock or its matching hoof fracture");
            require(observed(SiegeVisualFrame.CLEAR_ALL)>0,"leaving the encounter did not cancel its visuals");
            require(cues.stream().filter(c->c.label().equals(SiegeVisualFrame.CHARGE)).allMatch(c->c.y()==c.b() && c.ticks()==16),"charge tell changed the committed corridor/length");
            System.out.println("COPIMINE_SIEGE_VISUAL_PACKETS PASS charges="+observed(SiegeVisualFrame.CHARGE)+" plates="+observed(SiegeVisualFrame.PLATE)
                    +" hoofFronts="+fronts+" exposedHorn=true cleanup=true");
        }
        require(alive(RiftMobs.Ram.class).isEmpty()&&alive(RiftMobs.Tower.class).isEmpty(),"ram or tower leaked");
        require(level.getBlockState(new BlockPos(x+22,y+5,z)).is(Blocks.OBSIDIAN),"tower changed terrain");
        done=true;
        System.out.println("COPIMINE_SIEGE_TERRAIN PASS realCharges="+cleared.size()+
                " terrainIntact=true stages="+cleared+" defeated="+defeated);
        server.halt(false);
    }
    void tick(MinecraftServer server){
        if(done || server.getTickCount()<25)return;
        try{
            if(visuals && bait!=null)bait.doTick();
            drain();
            if(artillery!=null){
                if(artillery.advance()){done=true;server.halt(false);}
                return;
            }
            if(level==null){
                level=server.overworld();
                var spawn=level.getRespawnData().pos();
                level.getChunk(spawn);
                x=spawn.getX();z=spawn.getZ();
                y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
                terrain();
                if(stairs){
                    for(int dx=-5;dx<=5;dx++)for(int dz=8;dz<=19;dz++)
                        level.setBlock(new BlockPos(x+dx,y+5,z+dz),Blocks.STONE.defaultBlockState(),2);
                }
                require(r.setArenaAt(server,x+.5,y,z+.5,40)==1,"arena setup");
                bait=spawnBait(server);
                if(Boolean.getBoolean("copimine.test.siege.artillery")){
                    bait.setGameMode(GameType.SURVIVAL);
                    artillery=new ArtilleryProbe(level,bait,x+.5,y+5,z+.5,Boolean.getBoolean("copimine.test.siege.cannon"));
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 100");
                    return;
                }
                if(stairs)bait.snapTo(x+.5,y+6,z+9.5,0,0);
                require(r.wave(bait,6)==1,"wave entry");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 100");
                started=server.getTickCount();
                return;
            }
            require(server.getTickCount()-started<(visuals?3400:stages>2?2700:1800),"timeout; forms="+cleared+" max ram travel="+maxTravel+" status="+r.statusLine());
            if(forcedFault){
                require(r.phase().name().equals("RECOVERY_REQUIRED"),"lost live tower not recognized");
                require(alive(RiftMobs.Ram.class).isEmpty()&&alive(RiftMobs.Tower.class).isEmpty()
                    &&alive(RiftMobs.Harbinger.class).isEmpty(),"owned native siege actors leaked in recovery");
                require(level.getBlockState(new BlockPos(x,y+5,z+19)).is(Blocks.STONE),"step damaged");
                require(r.stop(bait)==1,"formal cleanup after failure");
                done=true;
                System.out.println("COPIMINE_SIEGE_STAIRS PASS climbWithoutTeleport=true forwardClimb=true immediateRecoveryCleanup=true");
                server.halt(false);return;
            }
            require(!r.phase().name().equals("RECOVERY_REQUIRED"),"event recovery "+r.statusLine());
            if(defeated){
                if(!r.phase().name().equals("INTERMISSION_6"))return;
                complete(server);
                return;
            }
            var ram=alive(RiftMobs.Ram.class).stream().findFirst().orElse(null);
            if(ram==null)return;
            var tower=alive(RiftMobs.Tower.class).stream().filter(t->t.form()<7&&!t.collapsing())
                    .max(Comparator.comparingInt(RiftMobs.Tower::form)).orElse(null);
            if(stairs){
                require(server.getTickCount()-started<560,"natural stair approach did not climb; ram="+ram.position());
                if(ram.getY()>y+5.88 && previousRam!=null){
                    var step=ram.position().subtract(previousRam).multiply(1,0,1);
                    double yaw=Math.toRadians(ram.getYRot());
                    require(step.length()<.23 && step.dot(new Vec3(-Math.sin(yaw),0,Math.cos(yaw)))>.145,
                        "stair transition was not a real forward walk: "+step);
                    require(tower!=null&&ram.armour()==7,"stairs altered the tower progression");
                    tower.discard();forcedFault=true;
                }
                previousRam=ram.position();
                return;
            }
            if(ramOrigin!=null)maxTravel=Math.max(maxTravel,ram.position().distanceTo(ramOrigin));
            int broken=7-ram.armour();
            if(broken>cleared.size()){
                require(broken==cleared.size()+1,"skipped armour stage");
                require(alive(RiftMobs.Tower.class).stream().anyMatch(t->t.form()==broken-1&&t.collapsing()),
                        "armour removed without actual corresponding tower collapse");
                require(maxTravel>=4,"not a real ram run-up");
                cleared.add(broken);
                System.out.println("COPIMINE_SIEGE_TERRAIN COLLISION stage="+broken+" travel="+maxTravel);
                maxTravel=0;ramOrigin=null;
            }
            if(cleared.size()>=stages){
                if(stages<7)complete(server);
                else {
                    require(ram.armour()==0,"ram remains armoured");
                    if(visuals && observed(SiegeVisualFrame.HORN_HIT)==0){
                        if(exposedAt==0)exposedAt=server.getTickCount();
                        require(server.getTickCount()-exposedAt<440,"no real horn attack while the Ram is exposed");
                        var eye=new Vec3(0,0,2.82).yRot((float)Math.toRadians(-ram.getYRot()));
                        bait.snapTo(ram.getX()+eye.x,ram.getY(),ram.getZ()+eye.z,0,0);
                        bait.setDeltaMovement(Vec3.ZERO);return;
                    }
                    require(ram.hurtServer(level,level.damageSources().playerAttack(bait),9000)&&!ram.isAlive(),
                            "exposed ram cannot be defeated by an encounter participant");
                    defeated=true;
                }
                return;
            }
            if(tower!=null&&!tower.getUUID().equals(arranged)){
                require(tower.getY()==y+5,"tower not on the raised terrace");
                require(!tower.getBoundingBox().contains(x+22.5,y+5.5,z+.5),"tower accepted blocked first position");
                System.out.println("COPIMINE_SIEGE_TERRAIN SPAWN stage="+tower.form()+" at="+tower.position()+" terraceRise=5");
                arrange(ram,tower);
            }
            if(stages>2 && tower!=null && ram.mode()==1 && lastRamMode!=1 && ramOrigin!=null
                    && ram.position().distanceToSqr(ramOrigin)>1){
                // During the long cooldown the ram can walk to the wall. The
                // extended fixture reconstructs a full run-up at the beginning
                // of a new aim, before the actual heading/charge is committed.
                arrange(ram,tower);
                maxTravel=0;
                System.out.println("COPIMINE_SIEGE_TERRAIN RESET_LANE stage="+tower.form());
            }
            lastRamMode=ram.mode();

        }catch(Throwable failure){
            done=true;
            System.err.println("COPIMINE_SIEGE_TERRAIN FAILED forms="+cleared);
            failure.printStackTrace();
            server.halt(false);
        }
    }
}
