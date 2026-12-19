package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Test-only clients exercise ordinary mob, hurt and projectile ticks. No combat command is injected. */
public final class GuardianOpeningAcceptedReplay implements DedicatedServerModInitializer {
    private final RiftService r=RiftService.get();
    private final List<EmbeddedChannel> channels=new ArrayList<>();
    private final List<BlockPos> blocks=new ArrayList<>();
    private ServerLevel world;
    private ServerPlayer bait,observer;
    private Vec3 anchor,frame,ledge,aim;
    private long started;
    private int stage,round;
    private float hp;
    private boolean armed,fanObserved;

    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.guardianOpening"))throw new IllegalStateException("test only");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private static void require(boolean value,String what){
        if(!value)throw new AssertionError(what);
    }

    private ServerPlayer connect(MinecraftServer server,String name,Vec3 at,GameType type){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var user=new ServerPlayer(server,world,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection,user,cookie);
        user.setGameMode(type);place(user,at);
        return user;
    }

    private static void place(ServerPlayer user,Vec3 p){
        user.snapTo(p.x,p.y,p.z,0,0);
        user.setDeltaMovement(Vec3.ZERO);
        user.fallDistance=0;
    }

    private void solid(BlockPos block){
        if(!world.getBlockState(block).isAir())return;
        require(world.setBlockAndUpdate(block,Blocks.STONE.defaultBlockState()),"failed to place synthetic course block");
        blocks.add(block);
    }

    private void resetTerrain(){
        for(var block:blocks)world.removeBlock(block,false);
        blocks.clear();
    }

    private void start(MinecraftServer server,int form){
        bait.setGameMode(GameType.SURVIVAL);
        bait.setHealth(bait.getMaxHealth());
        place(bait,anchor.add(3.2,0,0));
        require(r.boss(bait,form)==1,"boss preview could not be started");
        started=server.getTickCount();stage=form==1?1:3;
        armed=fanObserved=false;frame=ledge=aim=null;
    }

    private void finishRound(MinecraftServer server,int form){
        resetTerrain();require(r.stop(bait)==1,"could not clean up opening preview");
        if(form==1){
            if(++round<2){start(server,1);return;}
            round=0;start(server,2);
        }else if(++round<2)start(server,2);
        else{
            stage=9;System.out.println("COPIMINE_GUARDIAN_OPENING PASS I=floorHit/jumpCounter II=shove/raisedSevenRayFan/acceptedHit/wallProtection nonHoming=true");
            server.halt(false);
        }
    }

    private void tick(MinecraftServer server){
        try{
            for(var c:channels){Object packet;while((packet=c.readOutbound())!=null)ReferenceCountUtil.release(packet);}
            if(stage==9)return;
            if(stage==0){
                if(server.getTickCount()<25)return;
                world=server.overworld();var pos=world.getRespawnData().pos();
                anchor=new Vec3(pos.getX()+.5,world.getHeight(Heightmap.Types.MOTION_BLOCKING,pos.getX(),pos.getZ()),pos.getZ()+.5);
                bait=connect(server,"OpeningBait",anchor.add(3.2,0,0),GameType.SURVIVAL);
                observer=connect(server,"OpeningObserver",anchor.add(-15,0,0),GameType.SPECTATOR);
                require(r.setArenaAt(server,anchor.x,anchor.y,anchor.z,40)==1,"could not create fixture arena");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 85");
                start(server,1);return;
            }
            var boss=r.bossMob();
            require(server.getTickCount()-started<1200,"preview watchdog stage="+stage+" round="+round+
                    " status="+r.statusLine()+" cast="+(boss==null?"none":boss.cast()+"/"+boss.castAge(0)));
            if(boss==null || !r.bossVulnerable(boss))return;
            require(!r.bossPlayers().contains(observer),"observer counted as a target");
            if(stage==1){
                if(boss.cast()!=8){place(bait,boss.position().add(3.2,0,0));return;}
                frame=boss.position();hp=bait.getHealth();stage=2;
            }
            if(stage==2){
                float age=boss.castAge(0);
                if(age<16)place(bait,frame.add(3.2,round==1?1.18:0,0));
                if(age<12){require(bait.getHealth()==hp,"opening swipe struck before warning");return;}
                if(age<17)return;
                require((bait.getHealth()<hp)==(round==0),"opening low sweep outcome mismatch on "+(round==0?"ground":"jump"));
                System.out.println("COPIMINE_GUARDIAN_OPENING form=I counter="+(round==1?"jump":"none")+" health="+hp+"->"+bait.getHealth());
                finishRound(server,1);return;
            }
            if(stage==3){
                if (boss.cast()!=11) { bait.setHealth(bait.getMaxHealth()); hp=bait.getHealth(); }
                require(boss.phase()==1,"wrong phase in Rift preview");
                require(boss.cast()!=4,"Overload fissure still replaces Rift close-pressure response");
                if(boss.cast()==11 && boss.castAge(0)>=17 && bait.getHealth()<hp){
                    frame=boss.position();
                    var lower=BlockPos.containing(frame.add(7,2,0));
                    solid(lower);ledge=new Vec3(lower.getX()+.5,lower.getY()+1,lower.getZ()+.5);
                    place(bait,ledge);stage=4;return;
                }
                place(bait,boss.position().add(3.2,0,0));return;
            }
            if(stage==4){
                place(bait,ledge);
                require(boss.cast()!=4,"Rift used a fissure while re-entering ranged pressure");
                if(boss.cast()!=3)return;
                aim=bait.position().add(0,1,0);
                bait.setHealth(bait.getMaxHealth());
                stage=5;hp=bait.getHealth();bait.setGameMode(GameType.SURVIVAL);
            }
            if(stage==5){
                place(bait,ledge);
                float age=boss.castAge(0);
                if(boss.cast()==3 && age>=5 && round==1 && !armed){
                    var wallAt=boss.position().lerp(ledge,.52);
                    for(int i=-2;i<=2;i++)for(int h=0;h<5;h++)
                        solid(BlockPos.containing(wallAt.x,boss.getY()+h,wallAt.z+i));
                    armed=true;
                }
                var shots=world.getEntitiesOfClass(RiftMobs.Fireball.class,
                        new AABB(anchor,anchor).inflate(44),f->f.owner()==boss.getId());
                if(!fanObserved && !shots.isEmpty()){
                    fanObserved=true;
                    require(shots.size()==7,"fan count was not seven: "+shots.size());
                    require(shots.stream().allMatch(s->s.straight && s.target()==-1 && s.getDeltaMovement().y>.02),
                            "raised Rift volley tracked a player or travelled below its target");
                    require(shots.stream().anyMatch(s->aim.subtract(s.position()).normalize().dot(s.getDeltaMovement().normalize())>.999),
                            "no fixed center lane reaches the elevated warned point");
                }
                if(boss.cast()==3 && age<22){require(bait.getHealth()==hp,"volley struck before release");return;}
                if(boss.cast()==3 && age<47)return;
                require(fanObserved,"Rift cast had no live projectile body");
                require((bait.getHealth()<hp)==(round==0),"elevated volley outcome did not match cover="+(round==1)+" "+hp+"->"+bait.getHealth());
                System.out.println("COPIMINE_GUARDIAN_OPENING form=II raised=true covered="+(round==1)+" health="+hp+"->"+bait.getHealth());
                finishRound(server,2);
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_GUARDIAN_OPENING FAILED stage="+stage+" round="+round);
            failure.printStackTrace();stage=9;server.halt(false);
        }
    }
}
