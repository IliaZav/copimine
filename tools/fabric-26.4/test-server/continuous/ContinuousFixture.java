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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import me.copimine.fabric.items.EventItems;
import me.copimine.fabric.platform.PlatformBlocks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import io.netty.util.ReferenceCountUtil;

/** Dedicated fixture; never included in the live mod JAR. Uses vanilla in-memory mock clients. */
public final class ContinuousFixture implements DedicatedServerModInitializer {
    RiftService r=RiftService.get();
    ServerLevel level;
    ServerPlayer a,b;
    final List<EmbeddedChannel> channels=new ArrayList<>();
    final List<BlockPos> portalFields=new ArrayList<>();
    int stage,startTick,step,when,portalIndex,nextHit,trial;
    java.util.UUID arranged;
    Vec3 ramOrigin;
    int lastRamMode;
    int observedForm;
    final boolean[] overkillProof=new boolean[3];
    boolean shieldProof,cinematicProof;
    boolean sawDarkness,sawReflection,sawWither;
    double x,y,z;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.continuous"))throw new IllegalStateException("test-only mod requires explicit opt-in");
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

    private <T extends Entity> List<T> entities(Class<T> type){
        return level.getEntitiesOfClass(type,new AABB(x-50,y-10,z-50,x+50,y+30,z+50),Entity::isAlive);
    }
    private void hit(LivingEntity victim,ServerPlayer attacker,float amount){
        require(victim.hurtServer(level,level.damageSources().playerAttack(attacker),amount),
                "damage rejected for "+victim.getType());
    }
    private void move(ServerPlayer p,double xx,double yy,double zz){p.snapTo(xx,yy,zz,0,0);}
    private void move(ServerPlayer p,double dx,double dz){move(p,x+dx,y,z+dz);}
    private void hold(){
        require(a.getOffhandItem().is(EventItems.CHARGE),"charge absent from off hand");
        EventItems.CHARGE.use(level,a,InteractionHand.OFF_HAND);
        require(a.isUsingItem(),"native charge use did not start");
    }

    private boolean hasSeal(ServerPlayer p){
        for(int i=0;i<p.getInventory().getContainerSize();i++)if(p.getInventory().getItem(i).is(EventItems.SEAL))return true;
        return false;
    }
    private void selectCharge(){
        for(int i=0;i<36;i++)if(a.getInventory().getItem(i).is(EventItems.CHARGE)){
            a.setItemSlot(EquipmentSlot.OFFHAND,a.getInventory().removeItem(i,1));return;
        }
        throw new AssertionError("obtained charge missing");
    }
    private void removeAdds(){
        for(var mob:alive(RiftMobs.Riftling.class))
            mob.hurtServer(level,level.damageSources().playerAttack(a),9000);
    }
    private void runes(){
        var seal=entities(RiftMobs.Seal.class).stream().findFirst().orElse(null);
        if(seal==null)return;
        move(a,seal.getX()+.5,seal.getY(),seal.getZ());
        move(b,seal.getX()-.5,seal.getY(),seal.getZ());
    }
    private Vec3 offset(RiftMobs.Tower t,double dx,double dz,double distance){
        return new Vec3(t.getX()+dx*distance,t.getY(),t.getZ()+dz*distance);
    }
    private boolean legal(Vec3 p,AABB relative,Entity entity){
        var box=relative.move(p);var floor=BlockPos.containing(p.x,p.y-.1,p.z);
        return Math.hypot(p.x-x,p.z-z)<36 && level.noCollision(entity,box)
            && !level.containsAnyLiquid(box) && level.getBlockState(floor).isFaceSturdy(level,floor,Direction.UP);
    }
    private void arrange(RiftMobs.Ram ram,RiftMobs.Tower tower){
        var ramBox=ram.getBoundingBox().move(ram.position().scale(-1));
        var playerBox=a.getBoundingBox().move(a.position().scale(-1));
        for(int direction=0;direction<8;direction++){
            double angle=direction*Math.PI/4,dx=Math.cos(angle),dz=Math.sin(angle);
            var from=offset(tower,dx,dz,10.5);var beyond=offset(tower,dx,dz,-5.5);
            if(!legal(from,ramBox,ram)||!legal(beyond,playerBox,a))continue;
            boolean usable=true;
            for(double d=10;d>=4.5;d-=.4)
                if(!legal(offset(tower,dx,dz,d),ramBox,ram)){usable=false;break;}
            if(!usable)continue;
            float yaw=(float)Math.toDegrees(Math.atan2(dx,-dz));
            ram.snapTo(from.x,from.y,from.z,yaw,0);ram.setDeltaMovement(Vec3.ZERO);
            a.snapTo(beyond.x,beyond.y,beyond.z,yaw,0);a.setDeltaMovement(Vec3.ZERO);
            ramOrigin=from;arranged=tower.getUUID();return;
        }
        throw new AssertionError("no legal test lane for tower "+tower.form());
    }
    private void reflect(){
        var active=entities(RiftMobs.Obelisk.class);
        if(active.isEmpty())return;
        // Put both participants near the same preferred missile source so all three hits can be reflected.
        var focus=active.stream().min(java.util.Comparator.comparingInt((RiftMobs.Obelisk o)->o.index)).orElseThrow();
        move(b,focus.getX()*.8+x*.2,y,focus.getZ()*.8+z*.2);
        for(var fb:entities(RiftMobs.Fireball.class)){
            if(fb.reflected || fb.owner()!=focus.getId())continue;
            double dx=fb.getX()-x,dz=fb.getZ()-z;
            if(r.arena().distanceSqr(x+dx*.92,z+dz*.92)>35*35)continue;
            move(a,x+dx*.92,fb.getY(),z+dz*.92);
            if(fb.hurtServer(level,level.damageSources().playerAttack(a),4)){sawReflection=true;break;}
        }
    }
    private long graceObservedAt=-1;
    private void tick(MinecraftServer server){
        try {
            for(int index=0;index<channels.size();index++){
                var c=channels.get(index);
                var player=index==0?a:b;
                Object packet;
                while((packet=c.readOutbound())!=null){
                    if(packet instanceof net.minecraft.network.protocol.common.ClientboundKeepAlivePacket keepalive)
                        player.connection.handleKeepAlive(new net.minecraft.network.protocol.common.ServerboundKeepAlivePacket(keepalive.getId()));
                    ReferenceCountUtil.release(packet);
                }
            }
            int now=server.getTickCount();
            if(stage==0 && now>=20){
                level=server.overworld();var spawn=level.getRespawnData().pos();
                x=spawn.getX()+.5;z=spawn.getZ()+.5;
                y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,(int)Math.floor(x),(int)Math.floor(z));
                a=player(server,"WaveFixtureA",5,GameType.SURVIVAL);
                b=player(server,"WaveFixtureB",-5,GameType.SURVIVAL);
                require(r.setArenaAt(server,x,y,z,40)==1,"arena fixture setup");
                require(r.boss(a,1)==1,"external death probe preview entry");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 150");
                startTick=now;stage=-1;return;
            }
            if(stage==-1){
                require(now-startTick<1200,"external death probe timeout");
                var boss=r.bossMob();if(boss==null || !r.bossVulnerable(boss))return;
                require(boss.phase()==0,"external death probe did not start in form 1");
                boss.setHealth(0);
                boss.die(level.damageSources().generic());
                require(r.phase().name().equals("RECOVERY_REQUIRED") && !r.state().defeated &&
                        java.nio.file.Files.notExists(r.dir().resolve("rewards.log")),
                        "external early death granted or marked victory");
                require(java.nio.file.Files.readString(r.dir().resolve("worlds.properties")).contains("end=false"),
                        "external early death opened End");
                System.out.println("COPIMINE_CONTINUOUS external early death recovery=true noVictory=true noRewards=true EndClosed=true");
                require(r.stop(a)==1,"could not clear external death probe");
                require(r.boss(a,4)==1,"external final death probe preview entry");
                startTick=now;stage=-2;return;
            }
            if(stage==-2){
                require(now-startTick<1200,"external final death probe timeout");
                var boss=r.bossMob();if(boss==null || !r.bossVulnerable(boss))return;
                require(boss.phase()==3,"external final death probe not in Last Seal");
                boss.setHealth(0);
                boss.die(level.damageSources().generic());
                require(r.phase().name().equals("RECOVERY_REQUIRED") && !r.state().defeated &&
                        java.nio.file.Files.notExists(r.dir().resolve("rewards.log")),
                        "external final death granted or marked victory");
                require(java.nio.file.Files.readString(r.dir().resolve("worlds.properties")).contains("end=false"),
                        "external final death opened End");
                System.out.println("COPIMINE_CONTINUOUS external final death recovery=true noVictory=true noRewards=true EndClosed=true");
                require(r.stop(a)==1,"could not clear external final death probe");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"execute as WaveFixtureA run cmrift start");
                require(r.state()!=null && r.state().official,"official command entry failed");
                startTick=now;stage=1;return;
            }
            if(stage==0||stage==99)return;
            require(now-startTick<22500,"continuous timeout stage="+stage+" "+r.statusLine()+" armour="+step);
            require(!r.phase().name().equals("RECOVERY_REQUIRED"),"event entered recovery: "+r.statusLine());
            var phase=r.phase().name();
            if(phase.startsWith("INTERMISSION")){
                if(stage==r.wave()){
                    System.out.println("COPIMINE_CONTINUOUS completed wave="+stage+" progress="+r.state().progress);
                    stage++;
                    if(phase.equals("INTERMISSION_5")){
                        a.setGameMode(GameType.CREATIVE);
                        b.setGameMode(GameType.CREATIVE);
                    }
                }
                runes();return;
            }
            require(r.state().official,"attempt unexpectedly switched to training");
            switch(phase){
                case "WAVE_1"->{
                    if(step==0){
                        var carriers=alive(RiftMobs.Carrier.class);if(carriers.isEmpty())return;
                        for(var carrier:carriers)hit(carrier,a,9000);
                        var drops=entities(ItemEntity.class).stream().filter(drop->drop.getItem().is(EventItems.CHARGE)).toList();
                        require(drops.size()==3,"expected three actual charge drops");
                        for(var drop:drops){
                            move(a,drop.getX(),drop.getY(),drop.getZ());drop.playerTouch(a);
                        }
                        move(a,6,0);selectCharge();hold();step++;
                    }else if(!a.isUsingItem() && a.getOffhandItem().isEmpty() && r.state().deliveries<3){
                        move(a,6,0);selectCharge();hold();
                    }
                }
                case "WAVE_2"->{
                    if(!sawDarkness){
                        if(a.hasEffect(MobEffects.DARKNESS)==b.hasEffect(MobEffects.DARKNESS))return;
                        sawDarkness=true;
                    }
                    removeAdds();
                }
                case "WAVE_3"->{
                    removeAdds();
                    var ports=entities(RiftMobs.Portal.class);if(ports.isEmpty())return;
                    require(ports.size()==1,"concurrent W3 portals");
                    var portal=ports.getFirst();
                    if(portal.index==portalIndex){portalFields.add(portal.blockPosition());portalIndex++;}
                    move(a,portal.getX(),portal.getY(),portal.getZ()+.8);
                }
                case "WAVE_4"->{
                    if(a.getHealth()<8)a.setGameMode(GameType.CREATIVE);
                    if(b.getHealth()<8)b.setGameMode(GameType.CREATIVE);
                    reflect();
                    if(r.state().progress>0)require(sawReflection,"W4 progressed without a reflection");
                }
                case "WAVE_5"->{
                    removeAdds();
                    int cycle=r.state().progress;
                    int side=me.copimine.endevent.domain.BlackFogSafeZonePolicy.sideForCycleAndPlayers(cycle,2);
                    double safeHalf=Math.max(Math.sqrt(2)*.65,side/2.0);
                    double radius=cycle==0?0:Math.max(0,Math.min(10,40-safeHalf*1.42-2));
                    move(b,radius*Math.cos(cycle*2.4),radius*Math.sin(cycle*2.4));
                    move(a,16,0);
                    if(a.hasEffect(MobEffects.WITHER))sawWither=true;
                }
                case "WAVE_6"->{
                    var ram=alive(RiftMobs.Ram.class).stream().findFirst().orElse(null);
                    if(ram==null)return;
                    if(ram.armour()==0){
                        hit(ram,a,9000);require(!ram.isAlive(),"exposed ram survived");return;
                    }
                    move(b,46,0);
                    var tower=entities(RiftMobs.Tower.class).stream().filter(t->t.form()<7&&!t.collapsing())
                        .max(java.util.Comparator.comparingInt(RiftMobs.Tower::form)).orElse(null);
                    if(tower!=null&&!tower.getUUID().equals(arranged))arrange(ram,tower);
                    if(tower!=null && ram.mode()==1 && lastRamMode!=1 && ramOrigin!=null
                        && ram.position().distanceToSqr(ramOrigin)>1)arrange(ram,tower);
                    lastRamMode=ram.mode();
                }
                case "WAVE_7"->{
                    // Both owner-scoped Echo entities are required; restore the second player as a participant.
                    if(!r.participant(b))move(b,-5,0);
                    for(var e:alive(RiftMobs.Warden.class))hit(e,a,9000);
                    for(var e:alive(RiftMobs.Echo.class)){
                        var owner=e.duel.owner().equals(a.getUUID())?a:b;
                        hit(e,owner,9000);
                    }
                    for(var e:alive(RiftMobs.Marksman.class))hit(e,a,9000);
                    for(var e:alive(RiftMobs.Archmage.class))hit(e,a,9000);
                }
                case "PRE_BOSS_COOLDOWN"->{
                    if(stage==7){
                        require(r.state().progress==4,"not all four Wave 7 trials completed");
                        System.out.println("COPIMINE_CONTINUOUS completed wave=7 progress=4");
                        stage=8;
                    }
                }
                case "BOSS_ACTIVE"->{
                    var boss=r.bossMob();if(boss==null)return;
                    if(boss.phase()>observedForm){
                        require(boss.phase()==observedForm+1,"skipped Guardian form");
                        observedForm=boss.phase();
                        System.out.println("COPIMINE_CONTINUOUS guardian form="+(observedForm+1));
                    }
                    if(now<nextHit || !r.bossVulnerable(boss))return;
                    int form=boss.phase();
                    move(a,boss.getX()+3.25,boss.getY(),boss.getZ());
                    move(b,boss.getX()-3.25,boss.getY(),boss.getZ());
                    float overpower=(float)(10000*boss.healthScale);
                    if(form<3){
                        require(!overkillProof[form],"repeated attack in exhausted phase became vulnerable");
                        require(boss.hurtServer(level,level.damageSources().playerAttack(a),overpower),
                                "no accepted overkill attack for live form "+(form+1));
                        require(boss.isAlive() && boss.phase()==form && boss.getHealth()>0 &&
                            me.copimine.endevent.domain.BossPhase.forHealth(boss.getHealth(),boss.getMaxHealth()).rank()==form+1,
                            "phase overkill killed or skipped live form "+(form+1));
                        float remaining=boss.getHealth();
                        require(!boss.hurtServer(level,level.damageSources().playerAttack(b),overpower) &&
                                boss.getHealth()==remaining,
                                "another attacker stripped the next phase in the same tick");
                        overkillProof[form]=true;
                        nextHit=now+21;
                        System.out.println("COPIMINE_CONTINUOUS overkill protected form="+(form+1)+" remaining="+remaining+" sameTickSecondRejected=true");
                        return;
                    }
                    if(!shieldProof){
                        if(!r.bossShielded(boss))return;
                        float health=boss.getHealth();
                        require(!boss.hurtServer(level,level.damageSources().playerAttack(a),overpower)
                                && boss.getHealth()==health,"Last Seal shield leaked under overkill");
                        shieldProof=true;
                    }
                    var root=alive(RiftMobs.Tentacle.class).stream().filter(t->t.role()==24).findFirst().orElse(null);
                    if(graceObservedAt>=0)require(root==null && !r.bossShielded(boss),"root grew inside earned vulnerability window");
                    if(root!=null){
                        move(a,root.getX()+2,root.getY(),root.getZ());
                        hit(root,a,9000);nextHit=now+4;return;
                    }
                    if(graceObservedAt<0){
                        require(r.state().cooldowns.getOrDefault("rootGrace",0L)>=290,
                                "final root death did not persist at least 15s unshielded grace");
                        graceObservedAt=r.bossTick();
                        return;
                    }
                    if(r.bossTick()-graceObservedAt<280)return;
                    System.out.println("COPIMINE_CONTINUOUS rootGraceObserved="+(r.bossTick()-graceObservedAt)+" noShields=true");
                    require(boss.hurtServer(level,level.damageSources().playerAttack(a),overpower),
                            "final lethal hit rejected after protection was removed");
                    require(r.phase().name().equals("BOSS_FINISH") && r.state().bossHealth==0 && boss.isAlive()
                            && boss.cast()==me.copimine.fabric.Protocol.DEATH_CAST,"final lethal hit skipped retained death animation");
                    cinematicProof=true;
                    System.out.println("COPIMINE_CONTINUOUS final lethal hit=true shield=true retainedDeathScene=true");
                }
                case "UNLOCKED"->{
                    require(observedForm==3 && r.state().defeated && sawWither && shieldProof && cinematicProof && overkillProof[0] && overkillProof[1] && overkillProof[2],"missing real battle checkpoints");
                    require(hasSeal(a) && hasSeal(b),"two winner seals not in inventories");
                    System.out.println("COPIMINE_CONTINUOUS PASS official=true winnerSeals=2 unlocked=true");
                    stage=99;server.halt(false);
                }
                default->{ }
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_CONTINUOUS FAILED stage="+stage+" step="+step+" "+r.statusLine());
            stage=99;failure.printStackTrace();server.halt(false);
        }
    }
}
