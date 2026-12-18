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
    final java.util.Set<Integer> sealCasts=new java.util.HashSet<>();
    final java.util.List<net.minecraft.core.BlockPos> beamWall=new java.util.ArrayList<>();
    boolean beamStarted,blockedBeam,beamDamage;
    net.minecraft.world.phys.Vec3 beamTarget;
    float beamHp;
    boolean sawGrip;
    long graceAt=-1;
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
                if(Boolean.getBoolean("copimine.test.runtime.heavyOnly")){
                    startTick=server.getTickCount();stage=20;return;
                }
                require(r.wave(a,7)==1,"preview wave entry");
                startTick=server.getTickCount();
                stage=1;
                return;
            }
            if(stage==0||stage==9)return;
            require(server.getTickCount()-startTick<(stage>=20?4000:1500),"fixture exceeded lifecycle timeout: stage="+stage+" phase="+r.phase()
                    +(stage==21?" casts="+sealCasts+" seal="+r.state().lastSealState+" arenaPlayers="+r.bossPlayers().size():""));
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
                System.out.println("COPIMINE_COMBAT_FIXTURE strike contact=true standHit=true rearDodge=true wallPrevents=true horizontalLock=true");
                startTick=server.getTickCount();stage=20;return;
            }else if(stage==20){
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 115");
                a.setGameMode(GameType.CREATIVE);b.setGameMode(GameType.CREATIVE);
                a.snapTo(x+19.5,y,z,0,0);b.snapTo(x-16,y,z,0,0);
                require(r.boss(a,4)==1,"heavy spells fixture entry");stage=21;
            }else if(stage==21){
                var boss=r.bossMob();if(boss==null || !r.bossVulnerable(boss))return;
                if(java.util.Set.of(5,6,13,14,15,1).contains(boss.cast()) && sealCasts.add(boss.cast()))
                    System.out.println("COPIMINE_COMBAT_FIXTURE observed Last Seal cast "+boss.cast()+" @"+r.bossTick());
                if(!beamStarted){
                    if(boss.cast()==5 && alive(RiftMobs.Tentacle.class).stream().anyMatch(t->t.role()==21&&t.gripStage()==1)){
                        sawGrip=true;
                        return;
                    }
                    if(boss.cast()!=1 || boss.castTicks()!=480){
                        // Hold real fixed points in the arena: dragging both bots nine
                        // blocks ahead of the pursuer walks all three outside its bounds.
                        a.snapTo(x+19.5,boss.getY(),z,0,0);
                        b.snapTo(x-16,boss.getY(),z,0,0);
                        return;
                    }
                    if(boss.castAge(0)<1)return;
                    beamStarted=true;
                    var direction=net.minecraft.world.phys.Vec3.directionFromRotation(0,boss.getYRot());
                    var at=boss.position();
                    double aimed=java.util.stream.Stream.of(a,b)
                            .map(p->p.position().subtract(at))
                            .filter(v->v.dot(direction)>0 && v.normalize().dot(direction)>.85)
                            .mapToDouble(net.minecraft.world.phys.Vec3::horizontalDistance)
                            .min().orElse(9.0);
                    double distance=Math.clamp(aimed,3.8,9.0);
                    beamTarget=at.add(direction.scale(distance));
                    var wallAt=at.add(direction.scale(distance-1.6));
                    var side=new net.minecraft.world.phys.Vec3(-direction.z,0,direction.x);
                    for(int lateral=-2;lateral<=2;lateral++)for(int h=0;h<3;h++){
                        var cell=net.minecraft.core.BlockPos.containing(wallAt.add(side.scale(lateral)).add(0,h,0));
                        if(!level.getBlockState(cell).isAir())continue;
                        beamWall.add(cell);
                        level.setBlockAndUpdate(cell,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    }
                    require(beamWall.size()>=6,"could not create fixture beam occluder");
                    b.setGameMode(GameType.SURVIVAL);
                    b.setHealth(b.getMaxHealth());beamHp=b.getHealth();
                }
                float age=boss.castAge(0);
                require(boss.cast()==1,"committed beam stopped before its final live frame");
                if(!beamDamage)b.snapTo(beamTarget.x,beamTarget.y,beamTarget.z,0,0);
                if(age<85){
                    require(b.getHealth()==beamHp,"beam damaged fixture beyond solid wall");
                    return;
                }
                if(!blockedBeam){
                    blockedBeam=true;
                    for(var block:beamWall)level.removeBlock(block,false);
                    beamWall.clear();
                }
                if(!beamDamage){
                    if(b.getHealth()<beamHp){
                        beamDamage=true;
                        b.setGameMode(GameType.CREATIVE);
                    }else{
                        require(age<155,"open line beam never actually damaged the fixture player");
                        return;
                    }
                }
                if(age<448)return;
                require(sealCasts.containsAll(java.util.Set.of(5,6,13,14,15,1)),
                        "native scheduler did not present every heavy family: "+sealCasts);
                require(sawGrip,"visible Kagune never committed a real hold");
                System.out.println("COPIMINE_COMBAT_FIXTURE lastSeal allSix="+sealCasts+" blocked="+blockedBeam+" openLane="+beamDamage+" activeAt="+age+" grip="+sawGrip);
                startTick=server.getTickCount();stage=22;return;
            }else if(stage==22){
                var boss=r.bossMob();require(boss!=null&&boss.phase()==3,"Last Seal actor missing");
                var roots=alive(RiftMobs.Tentacle.class).stream().filter(t->t.role()==24).toList();
                if(graceAt<0){
                    if(roots.isEmpty() || !r.bossShielded(boss))return;
                    for(var root:roots){
                        a.snapTo(root.getX()+2,root.getY(),root.getZ(),0,0);
                        require(hit(root,a,9000),"root did not take accepted player damage");
                    }
                    require(!r.bossShielded(boss) && r.state().cooldowns.getOrDefault("rootGrace",0L)>=290,
                            "last root did not remove the shield and persist earned opening");
                    graceAt=r.bossTick();return;
                }
                require(roots.isEmpty()&&!r.bossShielded(boss),"shield reappeared inside the opening");
                if(r.bossTick()-graceAt<280)return;
                a.snapTo(boss.getX()+3.25,boss.getY(),boss.getZ(),0,0);
                float hp=boss.getHealth();
                require(hit(boss,a,14) && boss.getHealth()<hp,"open window did not grant real damage");
                System.out.println("COPIMINE_COMBAT_FIXTURE rootGraceObserved="+(r.bossTick()-graceAt)+" acceptedHpDamage=true");
                startTick=server.getTickCount();stage=23;return;
            }else if(stage==23){
                var boss=r.bossMob();require(boss!=null&&boss.phase()==3,"Last Seal actor missing before recovery check");
                a.snapTo(x+19.5,boss.getY(),z,0,0);
                b.snapTo(x-16,boss.getY(),z,0,0);
                if(alive(RiftMobs.Tentacle.class).stream().noneMatch(t->t.role()>=20&&t.role()<=23))return;
                boss.setHealth(0);
                boss.die(level.damageSources().generic());
                require(r.phase().name().equals("RECOVERY_REQUIRED") && !r.state().defeated &&
                       alive(RiftMobs.Tentacle.class).isEmpty(),"out-of-band final death left live hazards or awarded victory");
                System.out.println("COPIMINE_COMBAT_FIXTURE recovery clearedActiveKagune=true noVictory=true");
                require(r.stop(a)==1,"stop failed after heavy casts");
                stage=9;
                if(Boolean.getBoolean("copimine.test.runtime.heavyOnly"))
                    System.out.println("COPIMINE_COMBAT_FIXTURE PASS heavyOnly=true realFamilies="+sealCasts+
                            " beamClipped=true gripCommit=true openingHp=true");
                else System.out.println("COPIMINE_COMBAT_FIXTURE PASS "+stages+" expectedKills=6 guardianForms="+forms+
                        " spectatorRejected=true attackerWindow=true staggeredWindow=true transitionInvulnerability=true rootShield=true temporaryCastCleanup=true"+
                        " realFamilies="+sealCasts+" beamClipped=true gripCommit=true openingHp=true");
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
