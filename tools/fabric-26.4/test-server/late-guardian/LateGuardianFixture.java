package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Two real dedicated server processes with ordinary synthetic client actors. */
public final class LateGuardianFixture implements DedicatedServerModInitializer {
    static final Path CHECKPOINT=Path.of("late-guardian-fixture.txt");
    final RiftService r=RiftService.get();
    final List<EmbeddedChannel> pipes=new ArrayList<>();
    final List<BlockPos> wall=new ArrayList<>();
    ServerLevel level;
    ServerPlayer a,b,c;
    double x,y,z;
    float ah,bh,ch;
    int stage,start;
    long opening;
    Vec3 savedRoot;
    float savedRootHp;
    long generation;

    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.lateGuardian"))throw new IllegalStateException("fixture opt-in required");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    static void must(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    ServerPlayer join(MinecraftServer server,String name,double dx){
        var profile=new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var pipe=new EmbeddedChannel(connection);
        pipes.add(pipe);
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        Object packet;
        ClientboundPlayerPositionPacket position=null;
        while((packet=pipe.readOutbound())!=null){
            if(packet instanceof ClientboundPlayerPositionPacket value)position=value;
            ReferenceCountUtil.release(packet);
        }
        if(position!=null){
            var v=position.change().position();
            p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(position.id(),v.x,v.y,v.z,p.getYRot(),p.getXRot()));
        }
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        spot(p,dx,0);
        return p;
    }
    void spot(ServerPlayer p,double dx,double dz){
        p.snapTo(x+dx,y,z+dz,0,0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }
    List<RiftMobs.Tentacle> roots(){
        return level.getEntitiesOfClass(RiftMobs.Tentacle.class,new AABB(x-40,y-8,z-40,x+40,y+28,z+40),
                t->t.role()==24&&t.isAlive());
    }
    boolean hit(net.minecraft.world.entity.LivingEntity mob,ServerPlayer p,float amount){
        return mob.hurtServer(level,level.damageSources().playerAttack(p),amount);
    }
    void tick(MinecraftServer s){
        try{
            for(var pipe:pipes){Object packet;while((packet=pipe.readOutbound())!=null)ReferenceCountUtil.release(packet);}
            if(stage<0)return;
            int now=s.getTickCount();
            if(stage==0 && now>=20){
                level=s.overworld();
                var spawn=level.getRespawnData().pos();
                x=spawn.getX()+.5;z=spawn.getZ()+.5;
                level.getChunk(spawn);
                y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,(int)Math.floor(x),(int)Math.floor(z));
                a=join(s,"LateRiftA",17);b=join(s,"LateRiftB",-18);c=join(s,"LateRiftC",-21);
                s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 98");
                start=now;
                if(Files.exists(CHECKPOINT)){
                    var state=Files.readString(CHECKPOINT).trim().split(",");
                    generation=Long.parseLong(state[0]);
                    savedRoot=new Vec3(Double.parseDouble(state[1]),Double.parseDouble(state[2]),Double.parseDouble(state[3]));
                    savedRootHp=Float.parseFloat(state[4]);
                    must(r.phase()==EventPhase.RECOVERY_REQUIRED && r.state().generation==generation,"cold boot lost attempt");
                    must(r.resume(a)==1,"resume was rejected");
                    stage=4;return;
                }
                must(r.setArenaAt(s,x,y,z,30)==1,"configured circular arena");
                must(r.boss(a,3)==1,"start Overload preview");
                stage=1;return;
            }
            if(stage==0)return;
            must(now-start<2500,"late Guardian timeout stage="+stage+" "+r.statusLine()+" roots="+roots().size());
            var boss=r.bossMob();
            if(stage==1){
                if(boss==null || boss.cast()!=4 || boss.phase()!=2){
                    if(boss!=null){y=boss.getY();a.setHealth(a.getMaxHealth());}
                    spot(a,17,0);spot(b,-18,0);spot(c,-21,0);return;
                }
                must(boss.castAge(0)<10,"missed fissure commitment");
                ah=a.getHealth();bh=b.getHealth();ch=c.getHealth();stage=2;
            }
            if(stage==2){
                int age=(int)boss.castAge(0);
                if(age<32){
                    spot(a,17,0);spot(b,23,0);
                    if(age>=24 && wall.isEmpty()){
                        for(int h=0;h<3;h++){
                            var cell=BlockPos.containing(x+18.0,y+h,z);
                            must(level.getBlockState(cell).isAir(),"fixture wall is not disposable air");
                            level.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());wall.add(cell);
                        }
                    }
                    if(age>=24)spot(c,18.75,0);
                    must(a.getHealth()==ah && b.getHealth()==bh && c.getHealth()==ch,"warning did damage age="+age);
                    return;
                }
                if(age<36){
                    spot(a,17,0);spot(b,23,0);spot(c,18.75,0);
                    must(a.getHealth()==ah && b.getHealth()==bh && c.getHealth()==ch,"early fissure contact");
                    return;
                }
                if(age<=54){
                    must(a.getHealth()<ah,"locked center did not damage at first eruption");
                    must(b.getHealth()==bh && c.getHealth()==ch,"escape/solid wall failed age="+age);
                    if(age<54)return;
                }
                for(var block:wall)level.removeBlock(block,false);
                a.setHealth(a.getMaxHealth());b.setHealth(b.getMaxHealth());c.setHealth(c.getMaxHealth());
                spot(a,8,0);spot(b,-15,0);spot(c,-19,0);
                must(r.boss(a,4)==1,"start Last Seal preview");
                System.out.println("COPIMINE_LATE_GUARDIAN formIII contact=true warningHarmless=true aisleDodge=true realWall=true");
                stage=3;return;
            }
            if(stage==3 && boss!=null && r.bossShielded(boss)){
                var roots=roots();if(roots.isEmpty())return;
                var root=roots.getFirst();
                var bounds=root.getBoundingBox();
                must(bounds.getYsize()>3 && bounds.getYsize()<3.2f,"root actionable hit region "+bounds);
                must(bounds.clip(root.position().add(-3,6,0),root.position().add(3,6,0)).isEmpty(),
                        "upper empty air still intercepts swings");
                a.snapTo(root.getX()+2,root.getY(),root.getZ(),0,0);
                must(hit(root,a,22) && root.isAlive() && root.getHealth()<root.getMaxHealth(),"root did not accept legal partial hit");
                var v=root.position();
                String checkpoint=r.state().generation+","+v.x+","+v.y+","+v.z+","+root.getHealth();
                Files.writeString(CHECKPOINT,checkpoint);
                System.out.println("COPIMINE_LATE_GUARDIAN RESTART firstBoot=true woundedRoot="+root.getHealth()+" position="+v);
                stage=-1;s.halt(false);return;
            }
            if(stage==4 && boss!=null && r.phase()==EventPhase.BOSS_ACTIVE){
                var roots=roots();
                must(r.bossShielded(boss) && !roots.isEmpty(),"restart silently discarded genuine active shield");
                var saved=roots.stream().filter(t->t.position().distanceToSqr(savedRoot)<.001).findFirst().orElseThrow();
                must(saved.getHealth()==savedRootHp,"restart healed root "+saved.getHealth()+" instead of "+savedRootHp);
                must(r.state().generation==generation && !r.state().defeated,"restart changed run identity or completion");
                for(var root:roots){
                    a.snapTo(root.getX()+2,root.getY(),root.getZ(),0,0);
                    // Use a separate attacker from the previous process; receipt
                    // affects entity HP and is not a diagnostic discard.
                    must(hit(root,a,9000),"root did not take accepted lethal hit after restart");
                }
                must(!r.bossShielded(boss) && r.state().cooldowns.getOrDefault("rootGrace",0L)>=290,"kill did not commit real opening");
                opening=r.bossTick();stage=5;return;
            }
            if(stage==5){
                long elapsed=r.bossTick()-opening;
                must(roots().isEmpty() && !r.bossShielded(boss),"replacement root infringed on earned vulnerability");
                if(elapsed==5){
                    must(boss.cast()==18,"shield break never synced readable stagger");
                    a.snapTo(boss.getX()+2.8,boss.getY(),boss.getZ(),0,0);
                    float hp=boss.getHealth();
                    must(hit(boss,a,14) && boss.getHealth()<hp,"stagger not actually damageable");
                }
                if(elapsed<298)return;
                must(r.stop(a)==1 && roots().isEmpty() && r.bossMob()==null,"retired arena leaked combat actors");
                must(Files.readString(r.dir().resolve("worlds.properties")).contains("end=false"),"unofficial test allowed End");
                System.out.println("COPIMINE_LATE_GUARDIAN PASS formIII=true fixedWarning=true rootBounds=true woundPreserved=true "
                        +"shieldRestored=true staggerDamage=true graceTicks="+elapsed+" cleanup=true endClosed=true");
                stage=-1;s.halt(false);
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_LATE_GUARDIAN FAIL stage="+stage);
            failure.printStackTrace();stage=-1;s.halt(false);
        }
    }
}
