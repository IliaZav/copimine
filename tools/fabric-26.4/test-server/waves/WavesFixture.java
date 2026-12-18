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
public final class WavesFixture implements DedicatedServerModInitializer {
    RiftService r=RiftService.get();
    ServerLevel level;
    ServerPlayer a,b;
    final List<EmbeddedChannel> channels=new ArrayList<>();
    final List<BlockPos> portalFields=new ArrayList<>();
    int stage,startTick,step,when,portalIndex;
    boolean sawDarkness,sawReflection,sawWither;
    double x,y,z;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.waves"))throw new IllegalStateException("test-only mod requires explicit opt-in");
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
    private void tick(MinecraftServer server){
        try {
            for(var c:channels){
                Object packet;while((packet=c.readOutbound())!=null)ReferenceCountUtil.release(packet);
            }
            int now=server.getTickCount();
            if(stage==0 && now>=20){
                level=server.overworld();
                var spawn=level.getRespawnData().pos();
                x=spawn.getX()+.5;z=spawn.getZ()+.5;
                y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,(int)Math.floor(x),(int)Math.floor(z));
                a=player(server,"WaveFixtureA",5,GameType.SURVIVAL);
                b=player(server,"WaveFixtureB",-5,GameType.SURVIVAL);
                require(r.setArenaAt(server,x,y,z,40)==1,"arena fixture setup");
                require(r.wave(a,1)==1,"preview W1");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 100");
                startTick=now;stage=1;return;
            }
            if(stage==0 || stage==6)return;
            require(now-startTick<5100,"timeout stage="+stage+" step="+step+" "+r.statusLine());
            require(!r.phase().name().equals("RECOVERY_REQUIRED"),"event entered recovery: "+r.statusLine());
            switch(stage){
                case 1->{
                    if(step==0){
                        var carriers=alive(RiftMobs.Carrier.class);if(carriers.isEmpty())return;
                        for(var carrier:carriers)hit(carrier,a,9000);
                        var drops=entities(ItemEntity.class).stream().filter(drop->drop.getItem().is(EventItems.CHARGE)).toList();
                        require(drops.size()==3,"expected three actual charge drops");
                        var drop=drops.getFirst();
                        move(a,drop.getX(),drop.getY(),drop.getZ());drop.playerTouch(a);
                        for(int i=0;i<36;i++)if(a.getInventory().getItem(i).is(EventItems.CHARGE)){
                            a.setItemSlot(EquipmentSlot.OFFHAND,a.getInventory().removeItem(i,1));break;
                        }
                        move(a,6,0);hold();when=now+50;step++;
                    }else if(step==1 && now>=when){
                        require(a.isUsingItem() && r.state().deliveries==0,"early W1 completion");
                        hit(a,b,1);when=now+1;step++;
                    }else if(step==2 && now>=when){
                        require(!a.isUsingItem() && r.state().deliveries==0,"real damage did not cancel channel");
                        hold();when=now+50;step++;
                    }else if(step==3 && now>=when){
                        move(a,20,0);when=now+2;step++;
                    }else if(step==4 && now>=when){
                        require(!a.isUsingItem() && r.state().deliveries==0,"leaving range did not cancel");
                        move(a,6,0);hold();when=now;step++;
                    }else if(step==5){
                        if(r.state().deliveries==0){
                            require(now-when<=302,"uninterrupted hold did not deliver "+now+" "+when+" use="+a.isUsingItem());
                            return;
                        }
                        require(now-when>=299 && a.getOffhandItem().isEmpty(),"early completion or charge was not consumed");
                        System.out.println("COPIMINE_WAVES_FIXTURE W1 deathDrop=true pickup=true damageCancel=true rangeCancel=true uninterruptedTicks="+(now-when)+" consumed=true progress=1");
                        require(r.wave(a,2)==1,"preview W2");stage=2;step=0;
                    }
                }
                case 2->{
                    if(!sawDarkness){
                        if(a.hasEffect(MobEffects.DARKNESS)==b.hasEffect(MobEffects.DARKNESS))return;
                        sawDarkness=true;
                    }
                    if(r.phase().name().equals("INTERMISSION_2")){
                        require(r.state().progress==3,"W2 groups did not finish");
                        System.out.println("COPIMINE_WAVES_FIXTURE W2 privateDarkness=true threeGroups=true");
                        require(r.wave(a,3)==1,"preview W3");stage=3;step=0;return;
                    }
                    for(var mob:alive(RiftMobs.Riftling.class))hit(mob,a,9000);
                }
                case 3->{
                    if(r.phase().name().equals("INTERMISSION_3")){
                        require(r.state().progress==3 && portalIndex==3,"W3 portals incoherent");
                        require(portalFields.stream().allMatch(pos->level.getBlockState(pos).isAir()),
                                "W3 left a closed portal field in the world");
                        System.out.println("COPIMINE_WAVES_FIXTURE W3 threePortalsOccupied=true threeFieldsRestored=true");
                        require(r.wave(a,4)==1,"preview W4");move(a,8,0);move(b,8,1);stage=4;step=0;return;
                    }
                    for(var mob:alive(RiftMobs.Riftling.class))hit(mob,a,9000);
                    var ports=entities(RiftMobs.Portal.class);
                    if(ports.isEmpty())return;
                    require(ports.size()==1,"concurrent W3 portals");
                    var portal=ports.getFirst();
                    if(portal.index==portalIndex){
                        var block=level.getBlockState(portal.blockPosition());
                        require(block.is(PlatformBlocks.RIFT_NS)||block.is(PlatformBlocks.RIFT_EW),"missing field at portal "+portalIndex);
                        portalFields.add(portal.blockPosition());
                        portalIndex++;
                    }
                    move(a,portal.getX(),portal.getY(),portal.getZ()+.8);
                }
                case 4->{
                    if(!sawReflection){
                        for(var fb:entities(RiftMobs.Fireball.class)){
                            double dx=fb.getX()-x,dz=fb.getZ()-z;
                            if(r.arena().distanceSqr(x+dx*.92,z+dz*.92)>35*35)continue;
                            move(a,x+dx*.92,fb.getY(),z+dz*.92);
                            if(fb.hurtServer(level,level.damageSources().playerAttack(a),4)){sawReflection=true;break;}
                        }
                    }
                    if(sawReflection && r.state().progress>0){
                        System.out.println("COPIMINE_WAVES_FIXTURE W4 acceptedReflection=true obeliskDestroyed=true progress="+r.state().progress);
                        require(r.wave(a,5)==1,"preview W5");move(a,16,0);move(b,0,0);stage=5;step=0;
                    }
                    // Hit subsequent projectiles naturally; the first accepted reply does not
                    // destroy an obelisk because it has three shield points.
                    if(sawReflection && r.state().progress==0)for(var fb:entities(RiftMobs.Fireball.class))if(!fb.reflected){
                        double dx=fb.getX()-x,dz=fb.getZ()-z;
                        if(r.arena().distanceSqr(x+dx*.92,z+dz*.92)>35*35)continue;
                        move(a,x+dx*.92,fb.getY(),z+dz*.92);
                        if(fb.hurtServer(level,level.damageSources().playerAttack(a),4))break;
                    }
                }
                case 5->{
                    for(var mob:alive(RiftMobs.Riftling.class))hit(mob,a,9000);
                    var marked=r.fogShelter();
                    if(marked!=null){
                        move(b,marked.x(),marked.y()+.08,marked.z());
                        require(marked.contains(b.getX(),b.getY(),b.getZ())
                                && !marked.contains(b.getX(),marked.y()+3,b.getZ()),
                                "safe floor and elevated outsider were not distinct");
                        require(!b.hasEffect(MobEffects.WITHER),"player on the marked walkable floor received Wither");
                    }
                    if(a.hasEffect(MobEffects.WITHER)){
                        require(a.getEffect(MobEffects.WITHER).getAmplifier()==1,"wrong Wither level for two players");
                        require(a.hasEffect(MobEffects.SLOWNESS),"exposed player missing Slowness");
                        sawWither=true;
                    }
                    if(r.state().progress==0)return;
                    require(sawWither,"completed cycle never exposed the outside player");
                    System.out.println("COPIMINE_WAVES_FIXTURE W5 exposedWitherII=true exposedSlow=true shelterProtected=true firstCycle=1");
                    require(r.stop(a)==1,"fixture stop failed");
                    System.out.println("COPIMINE_WAVES_FIXTURE PASS W1-W5 live dedicated-server transitions");
                    stage=6;server.halt(false);
                }
            }
        }catch(Throwable failure){
            System.err.println("COPIMINE_WAVES_FIXTURE FAILED stage="+stage+" step="+step+" "+r.statusLine());
            stage=6;failure.printStackTrace();server.halt(false);
        }
    }
}
