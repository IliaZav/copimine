package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.*;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.event.TrialTelegraph;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.*;

public final class TrialFixture implements DedicatedServerModInitializer {
    final RiftService r=RiftService.get();
    final Set<TrialTelegraph.Move> warden=EnumSet.noneOf(TrialTelegraph.Move.class);
    final Set<TrialTelegraph.Move> mage=EnumSet.noneOf(TrialTelegraph.Move.class);
    final Set<TrialTelegraph.Move> bow=EnumSet.noneOf(TrialTelegraph.Move.class);
    final List<EmbeddedChannel> channels=new ArrayList<>();
    final Map<BlockPos,BlockState> cover=new LinkedHashMap<>();
    final List<ServerPlayer> players=new ArrayList<>();
    ServerPlayer a,b,guest;
    ServerLevel level;
    Vec3 center;
    int start,wardenKilled,handoff;
    boolean done,dodged,hit,echoArrow,fangsHit,beamDodged,guestDenied,solidCover;
    TrialTelegraph wStrike,mStrike;
    float before,mBefore;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.trials"))throw new IllegalStateException("local-only opt in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    void move(ServerPlayer p,Vec3 at){
        p.snapTo(at.x,at.y,at.z,0,0);p.setDeltaMovement(Vec3.ZERO);
    }
    ServerPlayer create(MinecraftServer server,String name,Vec3 pos){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(connection));
        players.add(p);
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        move(p,pos);
        return p;
    }
    <T extends Entity> List<T> alive(Class<T> type){
        return level.getEntitiesOfClass(type,new AABB(center,center).inflate(43),Entity::isAlive);
    }
    void kill(LivingEntity victim,ServerPlayer owner){
        require(victim.hurtServer(level,level.damageSources().playerAttack(owner),9000),"could not finish "+victim.getType());
    }
    void tick(MinecraftServer server){
        if(done || server.getTickCount()<25)return;
        try{
            for(int i=0;i<channels.size();i++){
                Object packet;
                while((packet=channels.get(i).readOutbound())!=null){
                    if(packet instanceof ClientboundKeepAlivePacket ka)
                        players.get(i).connection.handleKeepAlive(new ServerboundKeepAlivePacket(ka.getId()));
                    ReferenceCountUtil.release(packet);
                }
            }
            if(level==null){
                level=server.overworld();BlockPos pos=level.getRespawnData().pos();
                center=new Vec3(pos.getX()+.5,level.getHeight(Heightmap.Types.MOTION_BLOCKING,pos.getX(),pos.getZ()),pos.getZ()+.5);
                a=create(server,"TrialsFixtureA",center.add(0,0,6));
                b=create(server,"TrialsFixtureB",center.add(-10,0,-12));
                a.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));
                require(r.setArenaAt(server,center.x,center.y,center.z,38)==1,"arena");
                require(r.wave(a,7)==1,"wave launch");
                guest=create(server,"TrialsFixtureGuest",center.add(31,0,9));
                start=server.getTickCount();
                return;
            }
            require(r.phase()!=me.copimine.endevent.domain.EventPhase.RECOVERY_REQUIRED,r.statusLine());
            require(server.getTickCount()-start<1800,"timeout "+r.statusLine()+" "+warden+" "+mage+" "+bow+" echo="+echoArrow);
            if(r.phase()==me.copimine.endevent.domain.EventPhase.PRE_BOSS_COOLDOWN){
                if(handoff==0){
                    handoff=server.getTickCount();
                    var saved=me.copimine.fabric.event.RunState.load(
                        net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("copimine/event.properties"));
                    require(saved.handoffAtMillis>0&&saved.handoffTicks(saved.handoffAtMillis-20_000)==400
                            && saved.handoffTicks(saved.handoffAtMillis+1)==1,"durable handoff resume clock");
                }
                return;
            }
            if(r.phase()==me.copimine.endevent.domain.EventPhase.BOSS_ACTIVE){
                require(handoff>0 && server.getTickCount()-handoff==800,"one 40-second handoff, no second cinematic wait");
                require(hit&&dodged&&warden.size()==3&&guestDenied&&solidCover,"Warden tell, dodge, legal contact and visitor isolation");
                require(echoArrow&&bow.size()==3,"Echo shot and Marksman three types");
                require(mage.size()==4&&fangsHit&&beamDodged,"Archmage four casts and player outcomes");
                require(r.stop(a)==1,"cleanup");
                require(alive(RiftMobs.Archmage.class).isEmpty()&&alive(RiftMobs.Fireball.class).isEmpty(),"owned combat leaked");
                done=true;
                System.out.println("COPIMINE_TRIALS PASS warden="+warden+" marksman="+bow+" archmage="+mage+
                    " thrustDodge="+dodged+" sweepContact="+hit+" echoArrowOwnerOnly="+echoArrow+" fangsContact="+fangsHit+" beamDodge="+beamDodged+" guestDenied="+guestDenied+" solidCover="+solidCover+" handoffTicks=800");
                server.halt(false);return;
            }
            var wardens=alive(RiftMobs.Warden.class);
            if(!wardens.isEmpty()){
                var w=wardens.getFirst();
                if(!guestDenied){
                    float raw=w.getHealth();
                    require(!w.hurtServer(level,level.damageSources().playerAttack(guest),25)&&raw==w.getHealth(),
                        "late visitor damaged active Warden");
                    guestDenied=true;
                }
                if(w.prepared==null && wStrike!=null){
                    if(wStrike.move()==TrialTelegraph.Move.WARDEN_THRUST) dodged=a.getHealth()==before;
                    if(wStrike.move()==TrialTelegraph.Move.WARDEN_SWEEP) hit=a.getHealth()<before;
                    if(wStrike.move()==TrialTelegraph.Move.WARDEN_SONIC){
                        solidCover=a.getHealth()==before;
                        for(var block:cover.entrySet())level.setBlock(block.getKey(),block.getValue(),3);
                        cover.clear();
                    }
                    wStrike=null;a.setHealth(a.getMaxHealth());
                }
                if(w.prepared!=null){
                    var cast=w.prepared;
                    if(warden.add(cast.move())){
                        wStrike=cast;before=a.getHealth();
                        if(cast.move()==TrialTelegraph.Move.WARDEN_SONIC){
                            var dir=cast.to().subtract(cast.from()).normalize();
                            var base=BlockPos.containing(w.position().add(dir.scale(3.2)));
                            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)for(int y=0;y<4;y++){
                                var block=base.offset(x,y,z);
                                cover.put(block,level.getBlockState(block));
                                level.setBlock(block,Blocks.OBSIDIAN.defaultBlockState(),3);
                            }
                            move(a,w.position().add(dir.scale(7)));
                        }
                    }
                    if(cast.move()==TrialTelegraph.Move.WARDEN_THRUST)move(a,w.position().add(3.2,0,0));
                    if(cast.move()==TrialTelegraph.Move.WARDEN_SWEEP)
                        move(a,w.position().add(cast.to().subtract(cast.from()).normalize().scale(2.4)));
                }else if(warden.size()==3&&dodged&&hit){
                    wardenKilled=server.getTickCount();
                    b.setGameMode(GameType.SPECTATOR);
                    kill(w,a);
                }
                else move(a,w.position().add(0,0,warden.size()==2?9:3.3));
                return;
            }
            var echoes=alive(RiftMobs.Echo.class);
            if(wardenKilled>0 && server.getTickCount()-wardenKilled<=35){
                require(echoes.isEmpty(),"Echo started with an incomplete frozen roster");
                if(server.getTickCount()-wardenKilled==35)b.setGameMode(GameType.SURVIVAL);
                return;
            }
            if(!echoes.isEmpty()){
                for(var echo:echoes){
                    var owner=echo.duel.owner().equals(a.getUUID())?a:b;
                    if(owner==a&&!echoArrow){
                        move(a,echo.position().add(0,0,7));
                        for(var arrow:alive(Arrow.class))if(arrow.getOwner()==echo){
                            require(r.trialArrowAllowed(arrow,a,true)&&!r.trialArrowAllowed(arrow,b,true),"owner-only");
                            echoArrow=true;
                        }
                    }else kill(echo,owner);
                }
                return;
            }
            var archmages=alive(RiftMobs.Archmage.class);
            if(!archmages.isEmpty()){
                var arch=archmages.getFirst();
                if(arch.prepared==null && mStrike!=null){
                    if(mStrike.move()==TrialTelegraph.Move.FANGS)fangsHit=a.getHealth()<mBefore;
                    if(mStrike.move()==TrialTelegraph.Move.BEAM)beamDodged=a.getHealth()==mBefore;
                    mStrike=null;a.setHealth(a.getMaxHealth());
                }
                if(arch.prepared!=null){
                    var cast=arch.prepared;
                    if(mage.add(cast.move())){mStrike=cast;mBefore=a.getHealth();}
                    if(cast.move()==TrialTelegraph.Move.BEAM)move(a,arch.position().add(6,0,0));
                    if(cast.move()==TrialTelegraph.Move.FANGS)
                        move(a,arch.position().add(cast.to().subtract(cast.from()).normalize().scale(5)));
                    if(cast.move()==TrialTelegraph.Move.SPEARS)move(a,arch.position().add(6,0,0));
                }else if(mage.size()==4&&fangsHit&&beamDodged)kill(arch,a);
                else move(a,arch.position().add(0,0,6));
                return;
            }
            var marks=alive(RiftMobs.Marksman.class);
            if(!marks.isEmpty()){
                var m=marks.getFirst();
                if(m.prepared!=null)bow.add(m.prepared.move());
                move(a,m.position().add(0,0,10));
                a.setHealth(a.getMaxHealth());
                if(bow.size()==3 && m.prepared==null)for(var other:marks)kill(other,a);
            }
        }catch(Throwable failure){
            done=true;
            System.err.println("COPIMINE_TRIALS FAILED warden="+warden+" marksman="+bow+" archmage="+mage+
                " dodged="+dodged+" hit="+hit+" echo="+echoArrow+" fangs="+fangsHit+" beam="+beamDodged+
                " status="+r.statusLine());
            failure.printStackTrace();server.halt(false);
        }
    }
}
