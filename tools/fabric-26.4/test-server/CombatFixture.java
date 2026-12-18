package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import io.netty.util.ReferenceCountUtil;

/** Dedicated fixture; never included in the live mod JAR. Uses vanilla in-memory mock clients. */
public final class CombatFixture implements DedicatedServerModInitializer {
    RiftService r=RiftService.get();
    ServerLevel level;
    ServerPlayer a,b,spectator;
    final List<EmbeddedChannel> channels=new ArrayList<>();
    final List<String> stages=new ArrayList<>();
    int stage,startTick,nextBossHit,staggerStep;
    int form, frameRound;
    boolean frameLocked;
    float frameHp;
    net.minecraft.core.BlockPos frameWall;
    double frameBossX,frameBossZ;
    final List<Integer> forms=new ArrayList<>();
    double x,y,z;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.runtime"))throw new IllegalStateException("test-only mod requires explicit opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    private static void require(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
    private ServerPlayer player(MinecraftServer server,String name,double dx,GameType mode){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(connection);
        channels.add(channel);
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        player.snapTo(x+dx,y,z,0,0);
        player.setGameMode(mode);
        return player;
    }
    private <T extends LivingEntity> List<T> alive(Class<T> type){
        return level.getEntitiesOfClass(type,new AABB(x-50,y-10,z-50,x+50,y+30,z+50),LivingEntity::isAlive);
    }
    private <T extends LivingEntity> boolean defeat(Class<T> type,int count,String label){
        var mobs=alive(type);
        if(mobs.isEmpty())return false;
        require(mobs.size()==count,label+" spawn count "+mobs.size()+" != "+count);
        for(var mob:mobs){
            if(mob instanceof RiftMobs.Echo echo){
                var owner=echo.duel.owner().equals(a.getUUID())?a:b;
                var other=owner==a?b:a;
                float hp=mob.getHealth();
                require(!hit(mob,other,9000) && mob.getHealth()==hp,"non-owner hit personal echo");
                require(hit(mob,owner,9000),"owner could not hit their echo");
            }else require(hit(mob,a,9000),"room member could not damage "+label);
            require(!mob.isAlive(),label+" defeat was not acknowledged");
        }
        stages.add(label+":"+mobs.size());
        return true;
    }
    private boolean hit(LivingEntity mob,ServerPlayer attacker,float amount){
        return mob.hurtServer(level,level.damageSources().playerAttack(attacker),amount);
    }
    private void tick(MinecraftServer server){
        try{
            if(!channels.isEmpty())for(var c:channels){
                Object packet;
                while((packet=c.readOutbound())!=null)ReferenceCountUtil.release(packet);
            }
            if(stage==0 && server.getTickCount()>=20){
                level=server.overworld();
                var spawn=level.getRespawnData().pos();
                x=spawn.getX()+.5;z=spawn.getZ()+.5;
                y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,(int)Math.floor(x),(int)Math.floor(z));
                a=player(server,"RiftFixtureA",5,GameType.SURVIVAL);
                b=player(server,"RiftFixtureB",-5,GameType.SURVIVAL);
                spectator=player(server,"RiftObserver",2,GameType.SPECTATOR);
                require(r.setArenaAt(server,x,y,z,40)==1,"arena fixture setup");
                require(r.wave(a,7)==1,"preview wave entry");
                startTick=server.getTickCount();
                stage=1;
                return;
            }
            if(stage==0||stage==9)return;
            require(server.getTickCount()-startTick<1600,"fixture exceeded lifecycle timeout: stage="+stage+" phase="+r.phase());
            require(!r.phase().name().equals("RECOVERY_REQUIRED"),"event entered recovery: "+r.statusLine());
            if(stage==1 && defeat(RiftMobs.Warden.class,1,"Warden"))stage++;
            else if(stage==2 && defeat(RiftMobs.Echo.class,2,"Echo"))stage++;
            else if(stage==3 && defeat(RiftMobs.Marksman.class,2,"Marksman"))stage++;
            else if(stage==4 && defeat(RiftMobs.Archmage.class,1,"Archmage"))stage++;
            else if(stage==5 && r.phase().name().equals("PRE_BOSS_COOLDOWN")){
                require(r.boss(a,1)==1,"guardian preview entry");stage++;
            }else if(stage==6 && r.phase().name().equals("BOSS_ACTIVE")){
                var boss=r.bossMob();
                if(boss==null || !r.bossVulnerable(boss))return;
                a.snapTo(boss.getX()+3.25,boss.getY(),boss.getZ(),0,0);
                b.snapTo(boss.getX()-3.25,boss.getY(),boss.getZ(),0,0);
                require(r.bossPlayers().containsAll(List.of(a,b)) && !r.bossPlayers().contains(spectator),
                        "guardian target roster includes an observer or omits participants");
                float hp=boss.getHealth();
                require(!hit(boss,spectator,30) && boss.getHealth()==hp,"spectator changed Guardian HP");
                boolean hitA=hit(boss,a,14);
                require(hitA && boss.getHealth()<hp,
                        "first participant hit did not lower Guardian HP [accepted="+hitA+" HP="+hp+"->"+
                        boss.getHealth()+" scale="+boss.healthScale+" participant="+r.participant(a)+
                        " aAlive="+a.isAlive()+" aSpectator="+a.isSpectator()+" bossAlive="+boss.isAlive()+
                        " sight="+boss.hasLineOfSight(a)+" bossAt="+boss.position()+" aAt="+a.position()+"]");
                float afterA=boss.getHealth();
                require(!hit(boss,a,14)&&boss.getHealth()==afterA,"same attacker damaged twice in one window");
                require(hit(boss,b,14)&&boss.getHealth()<afterA,"second attacker swallowed by global immunity");
                System.out.println("COPIMINE_COMBAT_FIXTURE HP "+hp+" -> "+afterA+" -> "+boss.getHealth());
                require(Math.abs(r.state().bossHealth-boss.getHealth())<.0001,"second accepted hit missing in authoritative HP");
                forms.add(boss.phase()+1);
                nextBossHit=server.getTickCount()+25;
                stage=7;
            }else if(stage==7){
                var boss=r.bossMob();
                require(boss!=null,"guardian lost during phase transition");
                if(staggerStep<3){
                    if(server.getTickCount()<nextBossHit)return;
                    a.snapTo(boss.getX()+3.25,boss.getY(),boss.getZ(),0,0);
                    b.snapTo(boss.getX()-3.25,boss.getY(),boss.getZ(),0,0);
                    float hp=boss.getHealth();
                    if(staggerStep==0){
                        require(hit(boss,a,14)&&boss.getHealth()<hp,"stagger control A had no damage");
                        nextBossHit=server.getTickCount()+7;
                    }else if(staggerStep==1){
                        require(hit(boss,b,14)&&boss.getHealth()<hp,"stagger control B was swallowed");
                        nextBossHit=server.getTickCount()+6;
                    }else{
                        require(!hit(boss,b,14)&&boss.getHealth()==hp,"B lost its own cooldown when A's window elapsed");
                        nextBossHit=server.getTickCount()+25;
                    }
                    staggerStep++;
                    return;
                }
                if(boss.phase()>form){
                    require(boss.phase()==form+1,"skipped Guardian form");
                    require(!r.bossVulnerable(boss),"Guardian vulnerable during form transition");
                    require(!hit(boss,a,14),"damage accepted during form transition");
                    form=boss.phase();
                    forms.add(form+1);
                }
                if(form==3){
                    stage=8;
                    return;
                }
                if(server.getTickCount()<nextBossHit || !r.bossVulnerable(boss))return;
                a.snapTo(boss.getX()+3.25,boss.getY(),boss.getZ(),0,0);
                float desired=boss.getMaxHealth()*(.65f-form*.2f);
                if(boss.getHealth()<=desired)return;
                require(hit(boss,a,(float)((boss.getHealth()-desired)*boss.healthScale)),
                        "could not advance health threshold for form "+(form+1));
                nextBossHit=server.getTickCount()+25;
            }else if(stage==8){
                var boss=r.bossMob();
                require(boss!=null,"Last Seal Guardian lost");
                if(!r.bossShielded(boss))return;
                float hp=boss.getHealth();
                a.snapTo(boss.getX()+3.25,boss.getY(),boss.getZ(),0,0);
                require(!hit(boss,a,30)&&boss.getHealth()==hp,"shielded Guardian lost HP");
                // Wait for a real scheduled temporary cast, then stop while
                // its carriers are still present alongside the permanent root.
                if(alive(RiftMobs.Tentacle.class).stream().noneMatch(t->t.role()>=20&&t.role()<=23))return;
                require(r.stop(a)==1,"event cleanup failed");
                require(alive(RiftMobs.Guardian.class).isEmpty(),"guardian leaked after stop");
                require(alive(RiftMobs.Tentacle.class).isEmpty(),"root leaked after stop");
                startTick=server.getTickCount();stage=10;return;
            }else if(stage==10){
                a.snapTo(x+3.3,y,z,0,0);b.snapTo(x-15,y,z,0,0);
                a.setHealth(a.getMaxHealth());b.setHealth(b.getMaxHealth());
                require(r.boss(a,1)==1,"strike-frame preview entry");
                frameLocked=false;stage=11;
            }else if(stage==11){
                var boss=r.bossMob();if(boss==null || !r.bossVulnerable(boss))return;
                if(!frameLocked){
                    if(boss.cast()!=8){
                        a.snapTo(boss.getX()+3.25,boss.getY(),boss.getZ(),0,0);
                        b.snapTo(boss.getX()-15,boss.getY(),boss.getZ(),0,0);
                        return;
                    }
                    frameHp=a.getHealth();frameLocked=true;frameBossX=boss.getX();frameBossZ=boss.getZ();
                    if(frameRound==1)a.snapTo(frameBossX-3.25,boss.getY(),frameBossZ,0,0);
                    if(frameRound==2){
                        frameWall=net.minecraft.core.BlockPos.containing(frameBossX+2,boss.getY(),frameBossZ);
                        for(int i=0;i<3;i++)level.setBlockAndUpdate(frameWall.above(i),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    }
                    return;
                }
                float age=boss.castAge(0);
                require(Math.hypot(boss.getX()-frameBossX,boss.getZ()-frameBossZ)<.16,"boss drifted from commitment");
                if(age<12){require(a.getHealth()==frameHp,"physical damage before warning ends");return;}
                if(age<17)return;
                require((a.getHealth()<frameHp)==(frameRound==0),"physical result mismatch round="+frameRound+" hp "+frameHp+" -> "+a.getHealth());
                if(frameWall!=null){
                    for(int i=0;i<3;i++)level.removeBlock(frameWall.above(i),false);
                    frameWall=null;
                }
                require(r.stop(a)==1,"strike frame test cleanup");
                if(++frameRound<3){stage=10;return;}
                stage=9;
                System.out.println("COPIMINE_COMBAT_FIXTURE strike contact=true standHit=true rearDodge=true wallPrevents=true horizontalLock=true");
                System.out.println("COPIMINE_COMBAT_FIXTURE PASS "+stages+" expectedKills=6 guardianForms="+forms+
                        " spectatorRejected=true attackerWindow=true staggeredWindow=true transitionInvulnerability=true rootShield=true temporaryCastCleanup=true");
                server.halt(false);
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_COMBAT_FIXTURE FAILED stage="+stage);
            stage=9;
            failure.printStackTrace();
            server.halt(false);
        }
    }
}
