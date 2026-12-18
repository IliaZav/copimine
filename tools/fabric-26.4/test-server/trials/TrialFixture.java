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
import net.minecraft.world.phys.*;

public final class TrialFixture implements DedicatedServerModInitializer {
    final RiftService r=RiftService.get();
    final Set<TrialTelegraph.Move> warden=EnumSet.noneOf(TrialTelegraph.Move.class);
    final Set<TrialTelegraph.Move> mage=EnumSet.noneOf(TrialTelegraph.Move.class);
    final Set<TrialTelegraph.Move> bow=EnumSet.noneOf(TrialTelegraph.Move.class);
    final List<EmbeddedChannel> channels=new ArrayList<>();
    final Map<BlockPos,BlockState> cover=new LinkedHashMap<>();
    final List<ServerPlayer> players=new ArrayList<>();
    record Tell(ServerPlayer player,me.copimine.fabric.Protocol.Fx fx){}
    final List<Tell> warnings=new ArrayList<>();
    ServerPlayer a,b,guest;
    ServerLevel level;
    Vec3 center;
    int start,wardenKilled,handoff;
    boolean done,dodged,hit,echoArrow,fangsHit,beamDodged,guestDenied,solidCover;
    boolean heavyTest,heavyHit,wardenLow,wardenStandTold,wardenStandDone,echoLow,echoStandTold,echoStandDone,spearsLaunched;
    float wardenOuter,echoStranger,echoOwner;
    boolean requireExpanded=Boolean.getBoolean("copimine.test.trials.expanded");
    TrialTelegraph wStrike,mStrike;
    float before,mBefore;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.trials"))throw new IllegalStateException("local-only opt in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    void move(ServerPlayer p,Vec3 at){
        p.level().getChunkAt(BlockPos.containing(at));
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
        p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        p.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(
            new net.fabricmc.fabric.impl.networking.RegistrationPayload(
                net.fabricmc.fabric.impl.networking.RegistrationPayload.REGISTER,
                List.of(me.copimine.fabric.Protocol.Fx.ID.id()))));
        p.setGameMode(GameType.SURVIVAL);
        // Embedded test actors have no client movement stream; keep their scripted
        // position stable between explicit terrain probes, without touching trial physics.
        p.setNoGravity(true);
        move(p,pos);
        return p;
    }
    <T extends Entity> List<T> alive(Class<T> type){
        return level.getEntitiesOfClass(type,new AABB(center,center).inflate(43),Entity::isAlive);
    }
    void kill(LivingEntity victim,ServerPlayer owner){
        require(victim.hurtServer(level,level.damageSources().playerAttack(owner),9000),"could not finish "+victim.getType());
    }
    void resumeHandoff(MinecraftServer server)throws Exception{
        var dir=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("copimine");
        var save=dir.resolve("event.properties");
        if(start==0){
            require(r.phase()==me.copimine.endevent.domain.EventPhase.RECOVERY_REQUIRED,
                    "prior Wave 7 must cold-enter explicit recovery");
            require(r.resumeEmpty(server)==1,"resume was not queued");
            start=server.getTickCount();
        }
        require(server.getTickCount()-start<180,"recovery did not resume the saved handoff");
        var w=server.overworld();
        require(w.getEntitiesOfClass(RiftMobs.Archmage.class,new AABB(-45,-76,-45,45,-35,45),Entity::isAlive).isEmpty(),
                "an already-completed Archmage reappeared");
        if(r.phase()!=me.copimine.endevent.domain.EventPhase.PRE_BOSS_COOLDOWN)return;
        var state=me.copimine.fabric.event.RunState.load(save);
        require(state.progress==4&&state.handoffAtMillis>0,"handoff receipt absent");
        if(Boolean.getBoolean("copimine.test.trials.existingReceipt"))
            require(state.handoffAtMillis==Long.parseLong(java.nio.file.Files.readString(java.nio.file.Path.of("handoff-test.receipt"))),
                "restart issued another 40-second handoff");
        else java.nio.file.Files.writeString(java.nio.file.Path.of("handoff-test.receipt"),Long.toString(state.handoffAtMillis));
        System.out.println("COPIMINE_TRIALS_RECOVERY PASS progress=4 noArchmage=true preservedDeadline="+
            Boolean.getBoolean("copimine.test.trials.existingReceipt")+" deadline="+state.handoffAtMillis);
        done=true;server.halt(false);
    }
    void tick(MinecraftServer server){
        if(done || server.getTickCount()<25)return;
        try{
            if(Boolean.getBoolean("copimine.test.trials.recovery")){resumeHandoff(server);return;}
            for(int i=0;i<channels.size();i++){
                players.get(i).doTick();
                Object packet;
                while((packet=channels.get(i).readOutbound())!=null){
                    if(packet instanceof ClientboundKeepAlivePacket ka)
                        players.get(i).connection.handleKeepAlive(new ServerboundKeepAlivePacket(ka.getId()));
                    if(packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                            && custom.payload() instanceof me.copimine.fabric.Protocol.Fx fx
                            && fx.label().equals("trial_burst_warning"))warnings.add(new Tell(players.get(i),fx));
                    ReferenceCountUtil.release(packet);
                }
            }
            if(level==null){
                level=server.overworld();BlockPos pos=level.getRespawnData().pos();
                // Isolate scripted multi-player terrain from the engine's first-generation
                // flat/spawn normalization, which can settle N/S chunks at different Y.
                center=new Vec3(pos.getX()+.5,80,pos.getZ()+.5);
                for(int x=-43;x<=43;x++)for(int z=-43;z<=43;z++){
                    var floor=BlockPos.containing(center.add(x,-1,z));
                    level.getChunkAt(floor);
                    level.setBlock(floor,Blocks.SMOOTH_STONE.defaultBlockState(),2);
                }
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
            require(server.getTickCount()-start<2300,"timeout "+r.statusLine()+" "+warden+" "+mage+" "+bow+" echo="+echoArrow);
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
                require(hit&&dodged&&warden.containsAll(Set.of(TrialTelegraph.Move.WARDEN_THRUST,
                    TrialTelegraph.Move.WARDEN_SWEEP,TrialTelegraph.Move.WARDEN_SONIC))&&guestDenied&&solidCover,"Warden tell, dodge, legal contact and visitor isolation");
                require(echoArrow&&bow.size()==3,"Echo shot and Marksman three types");
                if(requireExpanded){
                    require(heavyHit&&wardenStandDone&&echoStandDone&&spearsLaunched,
                        "expanded Warden heavy, two last stands and physical spears");
                    require(warnings.stream().filter(t->t.fx().ticks()==40).map(Tell::player).collect(java.util.stream.Collectors.toSet()).equals(Set.of(a,b)),
                            "Warden radius broadcast must reach the two admitted players only");
                    require(warnings.stream().filter(t->t.fx().ticks()==36).map(Tell::player).collect(java.util.stream.Collectors.toSet()).equals(Set.of(a)),
                            "Echo danger circle must be private to owner");
                    require(warnings.stream().allMatch(t->t.fx().a()==6),"packet and actual six-block blast radius");
                }
                require(mage.size()==4&&fangsHit&&beamDodged,"Archmage four casts and player outcomes");
                require(r.stop(a)==1,"cleanup");
                require(alive(RiftMobs.Archmage.class).isEmpty()&&alive(RiftMobs.Fireball.class).isEmpty(),"owned combat leaked");
                done=true;
                System.out.println("COPIMINE_TRIALS PASS warden="+warden+" marksman="+bow+" archmage="+mage+
                    " thrustDodge="+dodged+" sweepContact="+hit+" echoArrowOwnerOnly="+echoArrow+" fangsContact="+fangsHit+" beamDodge="+beamDodged+" guestDenied="+guestDenied+" solidCover="+solidCover+" heavyHit="+heavyHit+" wardenLastStand="+wardenStandDone+" echoPrivateLastStand="+echoStandDone+
                    " physicalSpears="+spearsLaunched+" handoffTicks=800");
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
                    if(wStrike.move()==TrialTelegraph.Move.WARDEN_THRUST){
                        if(heavyTest){
                            heavyHit=a.getHealth()<before-3 && a.getDeltaMovement().horizontalDistanceSqr()>.16;
                            require(heavyHit,"heavy contact/impulse "+a.getHealth()+" vs "+before+" v="+a.getDeltaMovement());
                        }else dodged=a.getHealth()==before;
                    }
                    if(wStrike.move()==TrialTelegraph.Move.WARDEN_LAST_STAND){
                        require(wardenStandTold && a.getHealth()<before && b.getHealth()==wardenOuter,
                                "Warden last stand must hit only the player in range");
                        require(w.isAlive() && w.getHealth()>0 && w.lastStand,"explosion must not auto-win");
                        wardenStandDone=true;
                    }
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
                    if(warden.add(cast.move()) || requireExpanded && cast.move()==TrialTelegraph.Move.WARDEN_THRUST
                            && dodged && !heavyHit && wStrike==null){
                        heavyTest=dodged && cast.move()==TrialTelegraph.Move.WARDEN_THRUST;
                        wStrike=cast;before=a.getHealth();
                        if(cast.move()==TrialTelegraph.Move.WARDEN_LAST_STAND){
                            require(!wardenStandTold,"Warden last stand replay");
                            wardenStandTold=true;wardenOuter=b.getHealth();
                            require(a.getHealth()==before,"Warden warning already hit");
                        }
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
                    if(cast.move()==TrialTelegraph.Move.WARDEN_THRUST)
                        move(a,heavyTest?w.position().add(cast.to().subtract(cast.from()).normalize().scale(3.1)):w.position().add(3.2,0,0));
                    if(cast.move()==TrialTelegraph.Move.WARDEN_LAST_STAND){
                        move(a,cast.from().add(2.2,0,0));move(b,cast.from().add(-9,0,0));
                    }
                    if(cast.move()==TrialTelegraph.Move.WARDEN_SWEEP)
                        move(a,w.position().add(cast.to().subtract(cast.from()).normalize().scale(2.4)));
                }else if(warden.contains(TrialTelegraph.Move.WARDEN_SONIC)&&dodged&&hit){
                    if(!requireExpanded || wardenStandDone){
                        wardenKilled=server.getTickCount();
                        b.setGameMode(GameType.SPECTATOR);
                        kill(w,a);
                    }else if(heavyHit && !wardenLow){
                        move(a,w.position().add(0,0,3.3));a.setHealth(a.getMaxHealth());
                        require(w.hurtServer(level,level.damageSources().playerAttack(a),w.getHealth()-w.getMaxHealth()*.15f),"low HP heavy Warden setup");
                        wardenLow=true;
                    }else move(a,w.position().add(0,0,3.3));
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
                    }else if(owner==a && requireExpanded && !echoStandDone){
                        if(!echoLow){
                            a.setHealth(a.getMaxHealth());b.setHealth(b.getMaxHealth());
                            move(a,echo.position().add(3.5,0,0));move(b,echo.position().add(2.1,0,0));
                            require(echo.hurtServer(level,level.damageSources().playerAttack(a),echo.getHealth()*.84f),"low HP Echo setup");
                            echoLow=true;
                            echoOwner=a.getHealth();echoStranger=b.getHealth();
                        }else if(echo.duel.chargingLastStand()){
                            if(!echoStandTold){
                                // First bow shot was a separate, legal action before the pulse tell.
                                // Measure from the first observed warning frame, not that arrow's release.
                                echoOwner=a.getHealth();echoStranger=b.getHealth();echoStandTold=true;
                            }else require(a.getHealth()==echoOwner,"Echo warning dealt early damage");
                            move(a,echo.position().add(2.4,0,0));move(b,echo.position().add(1.7,0,0));
                        }else if(echoStandTold){
                            require(a.getHealth()<echoOwner && b.getHealth()==echoStranger && echo.isAlive(),
                                    "owner-only Echo blast "+a.getHealth()+"/"+echoOwner+" other "+b.getHealth()+"/"+echoStranger);
                            echoStandDone=true;
                        }else move(a,echo.position().add(3.5,0,0));
                    }else kill(echo,owner);
                }
                return;
            }
            var archmages=alive(RiftMobs.Archmage.class);
            if(!archmages.isEmpty()){
                var arch=archmages.getFirst();
                if(arch.prepared==null && mStrike!=null){
                    if(mStrike.move()==TrialTelegraph.Move.SPEARS)
                        spearsLaunched=alive(RiftMobs.Fireball.class).stream().anyMatch(x->x.straight
                                && x.entityTags().contains("copimine.trial_spear") && x.getDeltaMovement().length()>.5);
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
