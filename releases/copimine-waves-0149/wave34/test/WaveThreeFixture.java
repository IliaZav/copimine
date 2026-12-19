package me.copimine.fabric.event;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.WaveThreePortalFrame;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class WaveThreeFixture implements DedicatedServerModInitializer {
    private static final String MODE=System.getProperty("copimine.test.waveThree.mode","normal");
    private static final Path CHECKPOINT=Path.of("wave-three-checkpoint.properties");
    private static final int ROSTER=2,RADIUS=40,OPEN_TICKS=36,HOLD_TICKS=100,CLOSE_TICKS=44;
    private static final int CLEAR=0,OPENING=1,ACTIVE=2,SEALED_GUARD=3,CLOSING=4;
    private static final int HOLDER=1,GIANT=2;
    private static final String GIANT_TYPE="copimine:portal_giant";
    private static final class Peer {
        final String name;
        ServerPlayer p;
        final EmbeddedChannel channel;
        final List<WaveThreePortalFrame> views=new ArrayList<>();
        Peer(String name,ServerPlayer p,EmbeddedChannel channel){this.name=name;this.p=p;this.channel=channel;}
    }

    private record Save(int index,double x,double y,double z,float yaw,int normalBudget,int issued,long mask,
                        int giantState,float giantHp,int helperIssued,long helperMask,boolean captured) {
        static Save parse(String raw){
            var a=raw.split(",",-1);
            need(a.length==13,"invalid persisted portal receipt: "+raw);
            return new Save(Integer.parseInt(a[0]),Double.parseDouble(a[1]),Double.parseDouble(a[2]),Double.parseDouble(a[3]),
                    Float.parseFloat(a[4]),Integer.parseInt(a[5]),Integer.parseInt(a[6]),Long.parseLong(a[7]),
                    Integer.parseInt(a[8]),Float.parseFloat(a[9]),Integer.parseInt(a[10]),Long.parseLong(a[11]),Boolean.parseBoolean(a[12]));
        }
        Vec3 at(){return new Vec3(x,y,z);}
    }

    private final RiftService r=RiftService.get();
    private ServerLevel world;
    private Vec3 anchor;
    private Peer a,b,outsider;
    private int setupTick,normalPeak,helperPeak;
    private final Set<Integer> helperVariants=new HashSet<>();
    private long started,beginHold,openedAt,closedAt,lastClear;
    private long originalGeneration;
    private final int[][] beats=new int[2][3];
    private final long[][] scenes=new long[2][3];
    private final long[] openings={-1,-1,-1},closings={-1,-1,-1},clearings={-1,-1,-1};
    private final Set<UUID> giantIdentity=new HashSet<>();
    private final Map<BlockPos,BlockState> footprint=new LinkedHashMap<>();
    private WaveThreePortalFrame current;
    private RiftMobs.Portal marker;
    private LivingEntity veto;
    private Vec3 giantOrigin;
    private Save saved;
    private long restoredAt=-1, retiredMask;
    private int suspendSteps, controlPhase=-1;
    private float expectedRecoveryGiantHp;
    private boolean done,giantGateProof,ordinaryCapProof,firstQuit,firstDeath,auraProof,giantWalked;

    private static void need(boolean condition,String failure){if(!condition)throw new AssertionError(failure);}
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.waveThree"))throw new IllegalStateException("test-only mod requires explicit opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity,source,amount)->entity!=veto);
    }

    private static UUID uuid(String name){return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));}
    private Peer connect(MinecraftServer server,String name,Vec3 at){
        var profile=new GameProfile(uuid(name),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,world,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var peer=new Peer(name,p,new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
        p.setHealth(1024);
        drain(peer, -1);
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        p.connection.teleport(at.x,at.y,at.z,0,0);
        p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(
                RegistrationPayload.REGISTER,List.of(WaveThreePortalFrame.ID.id()))));
        need(ServerPlayNetworking.canSend(p,WaveThreePortalFrame.ID),"portal Fabric channel was not advertised");
        drain(peer,-1);
        return peer;
    }

    private void drain(Peer peer,int slot){
        if(peer==null)return;
        Object packet;
        ClientboundPlayerPositionPacket correction=null;
        while((packet=peer.channel.readOutbound())!=null)try{
            if(packet instanceof ClientboundCustomPayloadPacket payload&&payload.payload() instanceof WaveThreePortalFrame f){
                peer.views.add(f);
                if(slot<0)continue;
                need(f.index()>=0&&f.index()<3&&f.generation()==r.state().generation,
                        "foreign/stale portal payload="+f);
                long scene=scenes[slot][f.index()];
                need(scene==0||scene==f.sceneId(),"duplicate authoritative scene identity at one index");
                scenes[slot][f.index()]=f.sceneId();
                beats[slot][f.index()]|=1<<f.stage();
                if(slot==0||a==null||!a.p.isAlive()||a.p.hasDisconnected())frame(f);
            }else if(packet instanceof ClientboundKeepAlivePacket keep){
                peer.p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(keep.getId()));
            }else if(packet instanceof ClientboundPlayerPositionPacket pos)correction=pos;
        }finally{ReferenceCountUtil.release(packet);}
        if(correction!=null){
            var change=correction.change();var pos=change.position();
            peer.p.connection.resetPosition();
            peer.p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(
                    correction.id(),pos.x,pos.y,pos.z,change.yRot(),change.xRot()));
        }
    }

    private void frame(WaveThreePortalFrame f){
        int index=f.index();
        // A dead/disconnected participant can get a private visual CLEAR
        // while the actual portal remains active for the rest of the roster.
        if(f.stage()==CLEAR&&closings[index]<0)return;
        current=f;
        switch(f.stage()){
            case OPENING->{
                if(openings[index]<0){openings[index]=r.bossTick()-f.age();certifyFootprint(f);}
                need(f.progress()==0||MODE.equals("resume"),"opening gave live hold progress");
            }
            case ACTIVE->{
                if(frameFirstActive[f.index()]<0){
                    frameFirstActive[f.index()]=r.bossTick();
                    if(openings[index]>=0)need(frameFirstActive[index]-openings[index]==OPEN_TICKS,
                            "release was not at 36t: "+(frameFirstActive[index]-openings[index]));
                }
            }
            case SEALED_GUARD->need(index==1&&f.progress()==HOLD_TICKS&&(f.flags()&GIANT)!=0,
                    "invalid keeper lock receipt "+f);
            case CLOSING->{
                if(closings[index]<0)closings[index]=r.bossTick()-f.age();
                need(f.progress()==HOLD_TICKS,"render dissolved without a real completed capture");
                if(index==1&&MODE.equals("normal"))need(giantGateProof,"second gate began dissolving before legal Giant defeat");
            }
            case CLEAR->{
                if(clearings[index]<0)clearings[index]=r.bossTick();
                if(closings[index]>=0)need(clearings[index]-closings[index]>=CLOSE_TICKS-1,
                        "portal vanished before 44t dissolve");
                lastClear=r.bossTick();
            }
            default->throw new AssertionError("unknown portal stage "+f.stage());
        }
    }
    private final long[] frameFirstActive={-1,-1,-1};

    private void certifyFootprint(WaveThreePortalFrame f){
        var at=new Vec3(f.x(),f.y(),f.z());
        var feet=BlockPos.containing(at);
        var support=BlockPos.containing(at.add(0,-.045,0));
        need(r.arena().distanceSqr(at.x,at.z)<RADIUS*RADIUS
                &&world.getBlockState(support).isFaceSturdy(world,support,Direction.UP),
                "typed portal has no real legal base "+f);
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)for(int h=0;h<=6;h++){
            var pos=feet.offset(dx,h,dz);var block=world.getBlockState(pos);
            need(block.isAir(),"portal wrote a physical block at "+pos+" "+block);
            footprint.putIfAbsent(pos,block);
        }
    }
    private AABB arenaBox(){return new AABB(anchor.x-55,anchor.y-10,anchor.z-55,anchor.x+55,anchor.y+28,anchor.z+55);}
    private List<RiftMobs.Portal> portals(){return world.getEntitiesOfClass(RiftMobs.Portal.class,arenaBox(),RiftMobs.Portal::isAlive);}
    private static String kind(LivingEntity e){return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();}
    private List<LivingEntity> giants(){return world.getEntitiesOfClass(LivingEntity.class,arenaBox(),e->e.isAlive()&&kind(e).equals(GIANT_TYPE));}
    private List<RiftMobs.Riftling> guards(){
        return world.getEntitiesOfClass(RiftMobs.Riftling.class,arenaBox(),
                e->e.isAlive()&&e.role()==3&&e.generation()==r.state().generation&&!helper(e));
    }
    private static boolean helper(RiftMobs.Riftling e){return e.entityTags().contains("copimine.wave3.helper");}
    private List<RiftMobs.Riftling> helpers(){
        return world.getEntitiesOfClass(RiftMobs.Riftling.class,arenaBox(),
                e->e.isAlive()&&e.role()==3&&e.generation()==r.state().generation&&helper(e));
    }
    private int budget(int i){return Math.clamp(7+(ROSTER-1)/3+2*i,7,17)-(i==1?1:0);}
    private int cap(){return Math.clamp(3+(ROSTER-1)/4,3,7);}
    private void put(Peer peer,Vec3 at){
        if(peer==null||!peer.p.isAlive())return;
        peer.p.snapTo(at.x,at.y,at.z,0,0);peer.p.setDeltaMovement(Vec3.ZERO);
    }
    private Vec3 relative(WaveThreePortalFrame f,double distance,double height){
        var spot=new Vec3(f.x(),f.y(),f.z());
        return spot.add(anchor.subtract(spot).multiply(1,0,1).normalize().scale(distance)).add(0,height,0);
    }
    private void stand(Peer peer,double distance,double height){
        if(peer==null||!peer.p.isAlive())return;
        put(peer,relative(current,distance,height));
        // Real vanilla status packet, without fabricating a second position
        // in an EmbeddedChannel that does not tick its network listener.
        // The airborne negative probe intentionally claims grounded too;
        // it must still fail the production collision/support check.
        peer.p.connection.resetPosition();
        peer.p.connection.handleMovePlayer(new ServerboundMovePlayerPacket.StatusOnly(true,false));
    }
    private void legalHit(LivingEntity victim,Peer p,float amount){
        need(p.p.isAlive()&&r.participant(p.p)&&p.p.hasLineOfSight(victim)
                &&victim.hurtServer(world,world.damageSources().playerAttack(p.p),amount),
                "actual portal hit rejected "+kind(victim)+" at "+victim.position()+" by "+p.name+" "+p.p.position());
    }
    private void closeRange(Peer p,LivingEntity victim){
        for(int t=0;t<8;t++){
            double angle=t*Math.PI/4;
            var at=victim.position().add(2.4*Math.cos(angle),0,2.4*Math.sin(angle));
            var relative=p.p.getBoundingBox().move(p.p.position().scale(-1));
            if(!world.noCollision(null,relative.move(at))||r.arena().distanceSqr(at.x,at.z)>=RADIUS*RADIUS
                    ||!world.getBlockState(BlockPos.containing(at.add(0,-.1,0))).isFaceSturdy(
                    world,BlockPos.containing(at.add(0,-.1,0)),Direction.UP))continue;
            put(p,at);
            if(p.p.hasLineOfSight(victim))return;
        }
        throw new AssertionError("no valid admitted line of sight to "+kind(victim));
    }

    private void prepare(MinecraftServer server)throws Exception{
        world=server.overworld();var spawn=world.getRespawnData().pos();world.getChunk(spawn);
        int x=spawn.getX(),z=spawn.getZ(),y=world.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
        anchor=new Vec3(x+.5,y,z+.5);
        a=connect(server,"PortalA",anchor.add(-3,0,0));
        b=connect(server,"PortalB",anchor.add(0,0,-3));
        if(MODE.equals("resume")){
            var checkpoint=read(CHECKPOINT);
            saved=Save.parse(checkpoint.getProperty("receipt"));retiredMask=Long.parseLong(checkpoint.getProperty("retired"));
            expectedRecoveryGiantHp=Float.parseFloat(checkpoint.getProperty("actual.hp"));
            originalGeneration=Long.parseLong(checkpoint.getProperty("generation"));
            need(r.resumeEmpty(server)==1,"public resume did not accept the saved Wave III attempt");
        }else{
            need(r.setArenaAt(server,anchor.x,anchor.y,anchor.z,RADIUS)==1&&r.wave(a.p,3)==1,
                    "explicit native Wave III staging failed");
            originalGeneration=r.state().generation;
        }
        outsider=connect(server,"PortalLate",anchor.add(2,0,0));
        need(!r.participant(outsider.p),"the late viewer entered the frozen roster");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 115");
        setupTick=server.getTickCount();
    }

    private void memberRespawn(MinecraftServer server,Peer peer,Vec3 at){
        var dead=peer.p;
        dead.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        var alive=server.getPlayerList().getPlayer(dead.getUUID());
        need(alive!=null&&alive!=dead&&alive.isAlive(),"vanilla respawn failed after real holder death");
        peer.p=alive;
        drain(peer,peer==a?0:1);
        alive.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        alive.setHealth(alive.getMaxHealth());
        put(peer,at);
    }

    /** All four discontinuities use the real marker's same lease. Every step
     * sets the next input, then inspects the authoritative progress next tick. */
    private void captureFirst(MinecraftServer server,long now){
        long progress=marker.progress;
        switch(controlPhase){
            case -1->{
                if(started==0){
                    a.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(
                            RegistrationPayload.UNREGISTER,List.of(WaveThreePortalFrame.ID.id()))));
                    need(!ServerPlayNetworking.canSend(a.p,WaveThreePortalFrame.ID), "fixture could not drop portal channel");
                    started=now;
                }
                stand(a,2.42,0);stand(b,5,0);
                if(Boolean.getBoolean("copimine.test.wave34.baseline")&&progress>0){
                    System.out.println("WAVE3_BASELINE_RED invisibleHold="+progress);
                    done=true;server.halt(false);return;
                }
                need(progress==0,"portal capture accepted a player without its typed visible scene");
                if(now-started>=13){
                    a.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(
                            RegistrationPayload.REGISTER,List.of(WaveThreePortalFrame.ID.id()))));
                    need(ServerPlayNetworking.canSend(a.p,WaveThreePortalFrame.ID),"fixture could not resume portal channel");
                    stand(a,5,0);started=0;controlPhase=0;
                    System.out.println("WAVE3_VISIBLE_HOLD_PASS untypedActiveProgress=0");
                }
            }
            case 0->{
                stand(outsider,0,0);stand(a,2.58,0);stand(b,5,0);
                if(started==0)started=now;
                need(progress==0,"outside 2.50 radius or non-roster viewer charged portal");
                if(now-started>=9){started=now;controlPhase=1;}
            }
            case 1->{
                stand(a,1.8,1.35);stand(b,5,0);
                need(progress==0,"a different/unbacked floor charged the portal");
                if(now-started>=9){stand(a,2.42,0);stand(b,5,0);started=now;controlPhase=2;}
            }
            case 2->{
                stand(a,2.42,0);
                if(progress>=27){stand(a,5,0);stand(b,2.42,0);started=now;controlPhase=3;}
            }
            case 3->{
                if(now==started+1)need(progress<=1,"replacement owner inherited another player's hold");
                stand(a,5,0);stand(b,2.42,0);
                if(progress>=23){stand(b,5,0);started=now;controlPhase=4;}
            }
            case 4->{
                need(progress==0,"leaving portal radius did not clear the uninterrupted hold");
                stand(a,2.42,0);started=now;controlPhase=5;
            }
            case 5->{
                stand(a,2.42,0);
                if(progress>=22){
                    need(a.p.hurtServer(world,world.damageSources().generic(),9000)&&!a.p.isAlive(),"real holder death rejected");
                    started=now;controlPhase=6;
                }
            }
            case 6->{
                need(progress==0,"the dead player's uninterrupted hold persisted");
                memberRespawn(server,a,relative(current,5,0));firstDeath=true;
                stand(b,2.42,0);started=now;controlPhase=7;
            }
            case 7->{
                stand(b,2.42,0);
                if(progress>=21){
                    server.getPlayerList().remove(b.p);b.channel.finishAndReleaseAll();b=null;
                    started=now;controlPhase=8;
                }
            }
            case 8->{
                need(progress==0,"logged-out holder left an active charge");
                if(now-started>=5){
                    b=connect(server,"PortalB",relative(current,5,0));firstQuit=true;
                    need(r.participant(b.p),"same UUID could not return after quitting");
                    stand(a,2.42,0);beginHold=now;controlPhase=9;
                }
            }
            default->fullCapture(now);
        }
    }

    private void fullCapture(long now){
        stand(a,2.42,0);
        if(beginHold==0){beginHold=now;return;}
        long expected=now-beginHold;
        if(expected<HOLD_TICKS)need(marker.progress==expected&&current.stage()==ACTIVE,
                "hold advanced early, or stalled on valid floor: expected="+expected+" actual="+marker.progress);
        if(expected==HOLD_TICKS){
            need(marker.progress==HOLD_TICKS,"legal same-owner hold did not commit on tick 100");
            if(current.index()!=1||giants().isEmpty())need(current.stage()!=SEALED_GUARD,"wrong Giant seal on a normal portal");
        }
    }


    private long blockedAt=-1;
    private WaveThreePortalTerrain.Placement obstructedPortal;
    private BlockPos blocker;
    private void terrainLoss(MinecraftServer server){
        long now=r.bossTick();
        need(outsider.views.isEmpty(),"late nonparticipant received a real portal frame");
        if(blockedAt>=0 && r.phase().name().equals("RECOVERY_REQUIRED")){
            need(now-blockedAt<=9,"physical portal obstruction was detected late");
            need(r.state().progress==0 && r.state().waveThreePortal!=null
                 && r.state().waveThreePortal.index()==0 && !r.state().waveThreePortal.captured(),
                 "obstruction changed the saved portal receipt or wave progress");
            need(portals().isEmpty(),"obstructed portal native entity did not retire");
            need(a.views.stream().anyMatch(f->f.stage()==CLEAR && f.index()==0)
                 && b.views.stream().anyMatch(f->f.stage()==CLEAR && f.index()==0),
                 "physical recovery did not clear both client views");
            need(world.getBlockState(blocker).is(net.minecraft.world.level.block.Blocks.OBSIDIAN),
                 "the guard rewrote the world obstruction");
            System.out.println("COPIMINE_WAVE_THREE_FIXTURE_TERRAIN_LOSS_PASS heldPathStillValid=true causeRealHeadBlock=true checkpointPreserved=true visualClear=true terrainUntouched=true");
            done=true;server.halt(false);return;
        }
        if(current==null || current.stage()!=ACTIVE)return;
        stand(a,2.42,0);stand(b,5,0);
        if(blockedAt<0){
            var real=portals().stream().findFirst().orElseThrow();
            if(real.progress<15)return;
            obstructedPortal=new WaveThreePortalTerrain.Placement(new Vec3(current.x(),current.y(),current.z()),current.yaw());
            need(WaveThreePortalTerrain.usable(world,r.arena(),obstructedPortal),"fixture did not start with usable arch");
            blocker=BlockPos.containing(obstructedPortal.base().add(0,4.2,0));
            need(world.getBlockState(blocker).isAir(),"fixture head block location was already occupied");
            world.setBlockAndUpdate(blocker,net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState());
            need(!WaveThreePortalTerrain.usable(world,r.arena(),obstructedPortal),"solid upper geometry did not interrupt the authored opening");
            need(WaveThreePortalTerrain.canHold(world,obstructedPortal,a.p),"control path changed: the remote capture route is no longer traversable");
            blockedAt=now;
        }else need(now-blockedAt<18,"physically obstructed LIVE portal retained the armed scene and hold");
    }

    private void readNative(MinecraftServer server)throws Exception{
        if(MODE.equals("terrain-loss")){terrainLoss(server);return;}
        long now=r.bossTick();
        need(outsider.views.isEmpty(),"late nonparticipant received a real portal frame");
        need(!r.phase().name().equals("RECOVERY_REQUIRED")||MODE.equals("resume")&&current==null,
                "unexpected recovery: "+r.statusLine());
        need(footprint.entrySet().stream().allMatch(e->world.getBlockState(e.getKey()).equals(e.getValue())),
                "native portal wrote real blocks during open, hold or dissolve");
        if(current==null){need(now<=14||MODE.equals("resume"),"real arena started without native portal frame");return;}
        if(r.phase().name().equals("INTERMISSION_3")){
            finish(server);return;
        }
        var portals=portals();need(portals.size()<=1,"more than one real portal actor");
        if(current.stage()==CLEAR)return;
        if(portals.isEmpty()){
            need(current.stage()==OPENING,"portal renderer exists without a real scene actor");return;
        }
        var found=portals.getFirst();
        if(marker!=found){
            marker=found;beginHold=0;openedAt=now;closedAt=0;giantOrigin=null;
        }
        var frameAt=new Vec3(current.x(),current.y(),current.z());
        need(found.index==current.index()&&found.position().distanceToSqr(frameAt)<.025,
                "native XYZ did not match the real retained portal anchor: "+found.position()+" / "+frameAt);
        need(r.state().progress==current.index(),"completed portals were counted before their staged dissolve");
        need(current.spawnSerial()<=budget(current.index())+(current.index()==1?3:0),
                "certified scene spent more logical actor slots than its frozen budget");
        var giants=giants();
        need(giants.size()<=1&&(current.index()==1||giants.isEmpty()),"genuine Giant present outside its one reserved index");
        for(var g:giants)giantIdentity.add(g.getUUID());
        int normalLive=guards().size();
        need(normalLive<=cap(),"ordinary portal live cap exceeded: index="+current.index()+" live="+normalLive);
        normalPeak=Math.max(normalPeak,normalLive);
        var helpers=helpers();
        need(helpers.size()<=2&&(current.index()==1||helpers.isEmpty()),"helper count escaped its one Giant");
        for(var e:helpers){
            need(e.getType()==RiftMobs.RIFT_SKELETON&&e.variant()>=16&&e.variant()<18,"unowned/helper type or slot leaked");
            helperVariants.add(e.variant());
        }
        helperPeak=Math.max(helperPeak,helpers.size());
        if(MODE.equals("resume")){resumeProof(server,now,giants);return;}
        if(current.stage()==OPENING){need(marker.progress==0,"real hold started in opening");return;}
        if(current.stage()==CLOSING){need(marker.progress==HOLD_TICKS,"closing marker lost capture proof");return;}
        if(MODE.equals("suspend")&&current.index()==1){suspend(server,now,giants);return;}
        if(current.index()==0&&MODE.equals("normal")){
            captureFirst(server,now);
            ordinaryCapProof|=normalLive==cap();
        }else if(current.index()==1&&MODE.equals("normal")){
            giantProbe(server,now,giants);
        }else fullCapture(now);
        // Long-lived authored guards need not be wiped by the harness. Their
        // real spawn cap and cleanup are checked with living actors in play.
    }

    private Properties read(Path path)throws Exception{
        var p=new Properties();
        try(var in=Files.newInputStream(path)){p.load(in);}
        return p;
    }
    private String journal()throws Exception{
        return read(r.dir().resolve("event.properties")).getProperty("portal3.receipt","");
    }

    private void giantProbe(MinecraftServer server,long now,List<LivingEntity> giants)throws Exception{
        if(giants.isEmpty()){
            need(giantGateProof||now-openedAt<OPEN_TICKS+50,"second portal did not materialize its reserved Giant");
            return;
        }
        var boss=giants.getFirst();
        if(giantOrigin==null)giantOrigin=boss.position();
        giantWalked|=boss.position().subtract(giantOrigin).horizontalDistance()>.55;
        need(!boss.isNoGravity()&&Math.abs(boss.getY()-anchor.y)<1.8,"Giant was not grounded on normal terrain");
        if(!giantWalked&&now-openedAt<=OPEN_TICKS+48&&current.stage()!=SEALED_GUARD){
            stand(a,6.8,0);stand(b,8,0);return;
        }

        // Guard navigation stays real. A short staged position probe puts one
        // actual normal guard near the moving aura and another outside 3.5m,
        // without changing their effects or the Giant's native cast clock.
        var normal=guards().stream().filter(g->g.getType()!=RiftMobs.RIFT_ENDER).toList();
        if(giantWalked&&!auraProof&&normal.size()>=2){
            var near=normal.get(0);var far=normal.get(1);
            if(near.distanceToSqr(boss)<3.5*3.5&&near.hasEffect(MobEffects.REGENERATION)
                    &&near.hasEffect(MobEffects.RESISTANCE)&&!far.hasEffect(MobEffects.REGENERATION)
                    &&!far.hasEffect(MobEffects.RESISTANCE)&&!boss.hasEffect(MobEffects.REGENERATION)
                    &&!boss.hasEffect(MobEffects.RESISTANCE))auraProof=true;
            else{
                var at=boss.position();near.snapTo(at.x,at.y,at.z+1.85,0,0);
                far.snapTo(at.x,at.y,at.z+6.6,0,0);
                near.setDeltaMovement(Vec3.ZERO);far.setDeltaMovement(Vec3.ZERO);
            }
        }
        if(now%10==0){
            var raw=journal();
            if(!raw.isBlank()){
                var receipt=Save.parse(raw);
                need(receipt.normalBudget()==budget(1)&&receipt.issued()<=receipt.normalBudget()
                        &&receipt.helperIssued()<=2&&Long.bitCount(receipt.helperMask())<=2,
                        "persisted ordinary/helper quota escaped bounds: "+raw);
            }
        }
        if(current.stage()==SEALED_GUARD){
            stand(a,2.42,0);
            need(marker.progress==HOLD_TICKS&&r.state().progress==1,"full charge progressed through a still-live keeper");
            if(closedAt==0){closedAt=now;return;}
            if(now-closedAt<8||!auraProof||helperVariants.size()<2){
                need(now-openedAt<=1660,"live Giant did not show grounded movement, aura and both legal helper slots: walk="+
                        giantWalked+" aura="+auraProof+" helpers="+helperVariants);
                return;
            }
            closeRange(b,boss);float hp=boss.getHealth();
            closeRange(outsider,boss);
            need(!r.participant(outsider.p)&&outsider.p.hasLineOfSight(boss)&&boss.distanceToSqr(outsider.p)<9
                    &&!boss.hurtServer(world,world.damageSources().playerAttack(outsider.p),1)&&boss.getHealth()==hp,
                    "an outside player could actually damage the bound Giant");
            veto=boss;
            try{
                need(!boss.hurtServer(world,world.damageSources().playerAttack(b.p),9000)&&boss.getHealth()==hp,
                        "a vetoed Giant death awarded progress");
            }finally{veto=null;}
            legalHit(boss,b,9000);
            need(!boss.isAlive(),"legal admitted keeper hit did not kill a genuine actor");
            giantGateProof=true;return;
        }
        fullCapture(now);
    }

    private void suspend(MinecraftServer server,long now,List<LivingEntity> giants)throws Exception{
        if(giants.isEmpty()||current.stage()!=ACTIVE)return;
        var giant=giants.getFirst();
        if(suspendSteps==0){
            closeRange(b,giant);legalHit(giant,b,19);need(giant.isAlive()&&giant.getHealth()<giant.getMaxHealth(),"saved Giant not wounded");
            stand(a,2.42,0);suspendSteps=1;return;
        }
        stand(a,2.42,0);
        if(suspendSteps==1&&marker.progress>=14&&!guards().isEmpty()){
            var ordinary=guards().getFirst();
            closeRange(b,ordinary);legalHit(ordinary,b,9000);
            need(!ordinary.isAlive(),"fixture could not retire a real ordinary guard before restart");
            suspendSteps=2;return;
        }
        if(marker.progress<39||suspendSteps<2)return;
        need(marker.progress<100&&current.progress()>0,"partial same-owner hold not staged before cold save");
        var raw=journal();var receipt=Save.parse(raw);
        need(receipt.index()==1&&receipt.giantState()==2,"live Giant identity not persisted before normal stop: "+raw);
        retiredMask=((1L<<receipt.issued())-1)&~receipt.mask();
        need(retiredMask!=0,"accepted ordinary defeat never produced a durable retired slot");
        var checkpoint=new Properties();
        checkpoint.setProperty("actual.hp",Float.toString(giant.getHealth()));
        checkpoint.setProperty("generation",Long.toString(r.state().generation));
        checkpoint.setProperty("receipt",raw);checkpoint.setProperty("retired",Long.toString(retiredMask));
        try(var stream=Files.newOutputStream(CHECKPOINT)){checkpoint.store(stream,"test only");}
        System.out.printf("COPIMINE_WAVE_THREE_FIXTURE_SUSPENDED index=1 charged=%d issuer=%d live=%s GiantHP=%.1f%n",
                marker.progress,receipt.issued(),Long.toBinaryString(receipt.mask()),giant.getHealth());
        done=true;server.halt(false);
    }

    private void resumeProof(MinecraftServer server,long now,List<LivingEntity> giants)throws Exception{
        need(current.index()==saved.index()&&r.state().generation==originalGeneration&&r.state().progress==1,
                "resume reopened a retired index or changed generation");
        need(saved.at().distanceToSqr(new Vec3(current.x(),current.y(),current.z()))<.001&&saved.yaw()==current.yaw(),
                "recovery rerolled the certified preview anchor/rotation");
        if(current.stage()!=ACTIVE||giants.isEmpty())return;
        if(restoredAt<0)restoredAt=now;
        var live=giants.getFirst();var persisted=Save.parse(journal());
        need(marker.progress==0&&current.progress()==0&&current.index()==1,"old partial capture returned after losing holder");
        need(live.getHealth()==expectedRecoveryGiantHp&&persisted.giantHp()==expectedRecoveryGiantHp
                &&persisted.giantState()==2&&giants.size()==1,
                "cold resume changed the outstanding Giant slot/HP");
        need(persisted.normalBudget()==saved.normalBudget()&&persisted.issued()>=saved.issued()
                &&persisted.issued()<=persisted.normalBudget()&&(persisted.mask()&retiredMask)==0,
                "cold resume replenished a retired ordinary slot or rerolled debt");
        if(now-restoredAt<22)return;
        System.out.printf("COPIMINE_WAVE_THREE_FIXTURE_RESTART_PASS index=%d anchorSame=true partialReset=true "+
                "normalIssued=%d→%d retiredSlotsPreserved=true nativeGiant=1 giantHP=%.1f%n",
                current.index(),saved.issued(),persisted.issued(),live.getHealth());
        done=true;server.halt(false);
    }

    private void finish(MinecraftServer server){
        need(MODE.equals("normal")&&r.state().progress==3&&firstDeath&&firstQuit&&giantGateProof&&ordinaryCapProof
                &&giantWalked&&auraProof&&helperVariants.size()==2,
                "portal objective completed without all native lifecycle controls");
        need(giantIdentity.size()==1&&giants().isEmpty()&&portals().isEmpty()&&guards().isEmpty()&&helpers().isEmpty(),
                "a retired marker or subordinate is still active at the next wave boundary");
        for(int i=0;i<3;i++){
            int flags=(1<<OPENING)|(1<<ACTIVE)|(1<<CLOSING)|(1<<CLEAR)|(i==1?1<<SEALED_GUARD:0);
            for(int peer=0;peer<2;peer++)need((beats[peer][i]&flags)==flags,"a mandatory portal stage was missing "+peer+":"+i
                    +" bits="+beats[peer][i]);
            need(clearings[i]-closings[i]>=CLOSE_TICKS-1&&(i==0||openings[i]>=clearings[i-1]),
                    "overlapping portals or skipped dissolve");
        }
        if(r.bossTick()-lastClear<18)return;
        System.out.printf("COPIMINE_WAVE_THREE_FIXTURE_PASS portals=3 capture=100 open=36 close=44 switchReset=true leaveReset=true "+
                "deathReset=true quitReset=true nonRoster=false noBlocks=true giantActor=1 giantLegalDeath=true "+
                "giantWalk=%s aura=%s ordinaryPeak=%d helpersSpawned=%d helperPeak=%d intermission3=true%n",
                giantWalked,auraProof,normalPeak,helperVariants.size(),helperPeak);
        done=true;server.halt(false);
    }

    private void tick(MinecraftServer server){
        if(done||server.getTickCount()<25)return;
        try{
            drain(a,0);drain(b,1);drain(outsider,-1);
            if(setupTick==0){prepare(server);return;}
            need(server.getTickCount()-setupTick<2670,"native portal watchdog phase="+r.statusLine()+" frame="+current
                    +" markerProgress="+(marker==null?-1:marker.progress)+" testControl="+controlPhase);
            readNative(server);
        }catch(Throwable failure){
            done=true;
            System.err.println("COPIMINE_WAVE_THREE_FIXTURE_FAILED t="+r.bossTick()+" state="+r.statusLine());
            failure.printStackTrace();server.halt(false);
        }
    }
}
