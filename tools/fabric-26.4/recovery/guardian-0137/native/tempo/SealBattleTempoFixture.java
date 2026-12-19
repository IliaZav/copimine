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

public final class SealBattleTempoFixture implements DedicatedServerModInitializer {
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
    private Vec3 recoveryTarget;
    private long lowHealthRequestedAt;
    private double farSign;
    private void tick(MinecraftServer server){
        try{
            for(var pipe:pipes){Object packet;while((packet=pipe.readOutbound())!=null)ReferenceCountUtil.release(packet);}
            if(stage<0)return;
            int now=server.getTickCount();
            if(stage==0 && now>=20){
                level=server.overworld();var spawn=level.getRespawnData().pos();
                x=spawn.getX()+.5;z=spawn.getZ()+.5;level.getChunk(spawn);
                y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,(int)Math.floor(x),(int)Math.floor(z));
                a=join(server,"SealTempoA",30);b=join(server,"SealTempoB",-30);
                must(r.setArenaAt(server,x,y,z,42)==1,"arena setup");
                must(r.boss(a,4)==1,"enter Last Seal preview");
                controller=(LastSealController)field(r,"lastSeal").get(r);
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 98");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"difficulty normal");
                start=now;stage=1;return;
            }
            if(stage==0)return;
            must(now-start<3000,"tempo lifecycle timeout stage="+stage+" "+r.statusLine()+" family="+controller.activeFamily());
            var boss=r.bossMob();if(boss==null || !r.bossVulnerable(boss))return;
            y=boss.getY();
            long tick=r.bossTick();
            if(stage==1){
                if(motionStart==null){motionStart=prior=boss.position();motionAt=tick;}
                place(a,new Vec3(x+34,y,z));place(b,new Vec3(x-34,y,z+1));
                var delta=boss.position().subtract(prior).horizontalDistance();
                must(delta<1.6,"step was a teleport before distant stance");
                prior=boss.position();
                must(controller.activeFamily()==null,"far heavy replaced the chase before any footwork");
                if(boss.position().subtract(motionStart).horizontalDistance()>1.4){
                    moved=true;
                    System.out.println("COPIMINE_SEAL_BATTLE_TEMPO chaseBlocks="+boss.position().subtract(motionStart).horizontalDistance()
                        +" chaseTicks="+(tick-motionAt)+" heavy=false");
                    a.setHealth(100);nearHp=a.getHealth();stage=2;
                }
                return;
            }
            if(stage==2){
                place(b,new Vec3(x-31,y,z+8));
                if(!nearCommitted)place(a,farSide(boss,3.55));
                must(controller.activeFamily()==null,"heavy cast stole the close opening");
                if(boss.cast()>=8 && boss.cast()<=11)nearCommitted=true;
                if(a.getHealth()<nearHp)ordinaryHit=true;
                if(nearCommitted && boss.cast()==0){
                    must(ordinaryHit,"the ordinary strike never paid actual HP");
                    stage=3;
                }
                return;
            }
            if(stage==3){
                place(b,new Vec3(x-31,y,z+8));
                if(!controller.active()){
                    place(a,farSide(boss,11));nearFinished=true;
                    return;
                }
                must(nearFinished,"the middle never had a neutral planning window");
                middle=controller.activeFamily();
                must(middle==LastSealController.Family.ERUPTION,"mid-range did not answer with the first local pressure cast: "+middle);
                startHp=a.getHealth();
                // Dodge on the actual first warned frame. Hold a safe vector
                // for the whole caster lock; do not lower/assert HP artificially.
                missDirection=a.position().subtract(boss.position()).multiply(1,0,1).normalize();
                missAway=boss.position().subtract(missDirection.scale(7));
                place(a,missAway);
                stage=4;return;
            }
            if(stage==4){
                if(controller.active()){
                    place(a,missAway);
                    must(a.getHealth()==startHp,"dodged centre damaged the player during the major");
                    if(!punished && boss.castAge(0)>42){
                        place(a,farSide(boss,2.85));
                        float before=boss.getHealth();
                        punished=boss.hurtServer(level,level.damageSources().playerAttack(a),6f);
                        must(punished&&boss.getHealth()<before,"miss recovery played visuals but refused a real punish");
                        place(a,missAway);
                    }
                    return;
                }
                long retry=field(controller,"nextReady").getLong(controller);
                must(punished,"fixture never exercised real unshielded damage during the miss");
                must(retry-tick>=115 && retry-tick<=116,"a legal miss did not reserve the longer punish window "+(retry-tick));
                missAt=tick;prior=boss.position();
                // The old fixture flipped the target to the other side each time the boss crossed
                // centre. Check navigation against a real stationary destination instead.
                recoveryTarget=farSide(boss,21);
                System.out.println("COPIMINE_SEAL_BATTLE_TEMPO mid="+middle+" whiffQuiet="+(retry-tick)+" genuineNoDamage=true");
                boss.setHealth(boss.getMaxHealth()*.195f);
                r.state().bossHealth=boss.getHealth();
                stage=5;return;
            }
            if(stage==5){
                place(a,recoveryTarget);place(b,new Vec3(x-32,y,z+9));
                if(tick-missAt<100)must(!controller.active(),"fracture shortened previously owed miss recovery");
                if(boss.position().subtract(prior).horizontalDistance()>.7)walkedAfterMiss=true;
                if(tick-missAt>=64){
                    must(walkedAfterMiss,"boss never resumed navigation after missed cast");
                    must(field(controller,"tempo").get(controller).toString().equals("CRACKED"),"20% speed stage did not latch");
                    boss.setHealth(boss.getMaxHealth()*.095f);
                    r.state().bossHealth=boss.getHealth();
                    lowHealthRequestedAt=tick;
                    farSign=boss.getX()>=x?-1:1;
                    stage=6;
                }
                return;
            }
            if(stage==6){
                var farX=Math.clamp(boss.getX()+farSign*24,x-36,x+36);
                place(a,new Vec3(farX,y,z));place(b,new Vec3(farX,y,z+1));
                if(tick-missAt<116)must(!controller.active(),"10% shortened the pre-existing open window");
                if(!controller.active())return;
                // The host can still be resolving a committed ordinary action. Verify the tempo
                // of the first new major, not an arbitrary number of ticks inside that action.
                must(tick>lowHealthRequestedAt && field(controller,"tempo").get(controller).toString().equals("FRACTURED"),
                        "first new major did not use 10% tempo, HP="+boss.getHealth()+"/"+boss.getMaxHealth());
                far=controller.activeFamily();
                must(far==LastSealController.Family.BEAM || far==LastSealController.Family.SCATTER || far==LastSealController.Family.RING_WAVES,
                        "far posture chose a near lock: "+far);
                must(moved && ordinaryHit && walkedAfterMiss,"missing real walk and hit checks");
                must(r.stop(a)==1,"test cleanup");
                System.out.println("COPIMINE_SEAL_BATTLE_TEMPO PASS normalChase=true ordinaryHit=true mid="+middle+" far="+far
                    +" missedWindow=116 stage20=true stage10=true movementAfterMiss=true acceptedPunish="+punished);
                stage=-1;server.halt(false);
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_SEAL_BATTLE_TEMPO FAIL stage="+stage);
            failure.printStackTrace();stage=-1;server.halt(false);
        }
    }
}
