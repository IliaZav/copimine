package me.copimine.fabric.event;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.WaveTwoFrame;
import me.copimine.fabric.WaveTwoRuptureFrame;
import me.copimine.fabric.WaveTwoTimeline;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static me.copimine.fabric.WaveTwoTimeline.*;

/** Server-authoritative frame and lifecycle witness, not a graphics/client-validation test. */
public final class WaveTwoLiveRegression implements DedicatedServerModInitializer {
    private static final int RADIUS=40, ROSTER=2;
    private static final String MODE=System.getProperty("copimine.test.waveTwo.mode","normal");
    private static final boolean CHECK_ROSTER_HIT=Boolean.getBoolean("copimine.test.waveTwo.rosterHitGuard");
    private static final class Peer {
        final String name;
        final ServerPlayer p;
        final EmbeddedChannel channel;
        final List<WaveTwoFrame> views=new ArrayList<>();
        final List<WaveTwoRuptureFrame> ruptures=new ArrayList<>();
        int corrections, camera, explosions;
        Peer(String name,ServerPlayer p,EmbeddedChannel channel){this.name=name;this.p=p;this.channel=channel;}
    }

    private final RiftService r=RiftService.get();
    private final List<Peer> party=new ArrayList<>();
    private final Map<BlockPos,BlockState> structure=new LinkedHashMap<>();
    private Peer outsider, owner;
    private ServerLevel world;
    private Vec3 anchor, chamber;
    private double roofY;
    private int setupTick, clearWait;
    private long started=-1, sceneTick=-1, sceneId, groupAt, originalMarkEpoch;
    private WaveTwoFrame markBeforeReconnect, opening, materialized;
    private WaveTwoRuptureFrame lift, canceled;
    private RiftMobs.Riftling material, reject;
    private boolean done, controls, reconnected, negativeProbes, firstRuptureComplete, markRotated, abort, blockedOpening, ordinaryKilled;
    private float outsiderHp, burstPeerHp;
    private Peer burstPeer;
    private Vec3 outsiderStand, burstPeerStand;

    private static void must(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.waveTwo"))throw new IllegalStateException("test-only mod requires explicit opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        // Same Fabric veto boundary as a third-party plugin, not fake death bookkeeping.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity,source,amount)->entity!=reject);
    }

    private Peer connect(MinecraftServer server,String name,Vec3 at){
        var profile=new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,world,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var peer=new Peer(name,player,new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
        player.setHealth(1024);
        drain(peer);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        player.connection.teleport(at.x,at.y,at.z,0,0);
        boolean capable=!name.equals("WatchLate");
        if(capable)player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(
                RegistrationPayload.REGISTER,List.of(WaveTwoFrame.ID.id(),WaveTwoRuptureFrame.ID.id()))));
        must(capable==ServerPlayNetworking.canSend(player,WaveTwoFrame.ID)&&
                capable==ServerPlayNetworking.canSend(player,WaveTwoRuptureFrame.ID),
                "native play channel negotiation mismatch: "+name);
        drain(peer);
        peer.corrections=0;peer.camera=0;peer.explosions=0;
        return peer;
    }

    private static void drain(Peer peer){
        if(peer==null)return;
        Object packet;
        ClientboundPlayerPositionPacket correction=null;
        while((packet=peer.channel.readOutbound())!=null)try{
            if(packet instanceof ClientboundCustomPayloadPacket payload){
                if(payload.payload() instanceof WaveTwoFrame f)peer.views.add(f);
                if(payload.payload() instanceof WaveTwoRuptureFrame f)peer.ruptures.add(f);
            }else if(packet instanceof ClientboundKeepAlivePacket keep){
                peer.p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(keep.getId()));
            }else if(packet instanceof ClientboundPlayerPositionPacket pos){
                peer.corrections++;correction=pos;
            }else if(packet instanceof ClientboundSetCameraPacket)peer.camera++;
            else if(packet instanceof ClientboundExplodePacket)peer.explosions++;
        }finally{ReferenceCountUtil.release(packet);}
        if(correction!=null){
            var change=correction.change();var pos=change.position();
            peer.p.connection.resetPosition();
            peer.p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(
                    correction.id(),pos.x,pos.y,pos.z,change.yRot(),change.xRot()));
        }
    }

    private void prepare(MinecraftServer server){
        world=server.overworld();var origin=world.getRespawnData().pos();world.getChunk(origin);
        int x=origin.getX(),z=origin.getZ(),y=world.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
        anchor=new Vec3(x+.5,y,z+.5);chamber=anchor.add(8,0,10);roofY=y+5;
        int cx=(int)Math.floor(chamber.x),cz=(int)Math.floor(chamber.z);
        for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++){
            // Inert stone, not grass that can become dirt under an opaque roof.
            structure.put(new BlockPos(cx+dx,y-1,cz+dz),Blocks.DEEPSLATE.defaultBlockState());
            structure.put(new BlockPos(cx+dx,(int)roofY,cz+dz),Blocks.STONE_BRICKS.defaultBlockState());
        }
        for(var e:structure.entrySet())world.setBlockAndUpdate(e.getKey(),e.getValue());
        party.add(connect(server,"WatchNear",anchor.add(-5,0,0)));
        party.add(connect(server,"WatchFar",anchor.add(0,0,-6)));
        must(r.setArenaAt(server,anchor.x,anchor.y,anchor.z,RADIUS)==1,"arena setup failed");
        must(r.wave(party.getFirst().p,2)==1,"explicit native Wave 2 entry failed");
        outsiderStand=chamber.add(0,0,2.4);
        outsider=connect(server,"WatchLate",outsiderStand);
        outsiderHp=outsider.p.getHealth();
        must(!r.bossParticipant(outsider.p),"late entrant reached frozen roster");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 115");
        setupTick=server.getTickCount();
    }

    private void controls(Peer viewer){
        var p=viewer.p;var from=p.position();
        p.getInventory().setSelectedItem(new ItemStack(Items.STONE,3));
        p.connection.resetPosition();
        p.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(from.add(.24,0,0),true,false));
        must(p.position().distanceToSqr(from.add(.24,0,0))<.001,"normal move did not survive native intro");
        p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.DROP_ITEM,BlockPos.containing(from),Direction.DOWN));
        must(p.getInventory().getSelectedItem().getCount()==2,"normal drop locked in native intro");
    }

    private List<RiftMobs.Riftling> group(){
        return world.getEntitiesOfClass(RiftMobs.Riftling.class,new AABB(
                anchor.x-60,anchor.y-10,anchor.z-60,anchor.x+60,anchor.y+28,anchor.z+60),
                e->e.isAlive()&&e.role()==2&&e.generation()==r.bossGeneration());
    }
    private static WaveTwoFrame recent(Peer p){return p.views.isEmpty()?null:p.views.getLast();}
    private WaveTwoRuptureFrame rupture(Peer p,int phase,long eventId){
        return p.ruptures.stream().filter(f->f.phase()==phase&&(eventId<0||f.eventId()==eventId)).findFirst().orElse(null);
    }
    private void checkPeers(){
        for(var p:party){
            must(!p.p.hasDisconnected()&&!SealSceneLocks.isLocked(p.p)&&!p.p.hasEffect(MobEffects.DARKNESS)
                    &&p.camera==0&&p.corrections==0&&p.explosions==0,
                    "Wave 2 changed camera/input/status or broadcast a vanilla explosion for "+p.name);
            for(var f:p.views){
                must(f.generation()==r.bossGeneration()&&f.sceneId()==sceneId,"cross-generation Wave 2 receipt");
                if(f.mode()!=WaveTwoFrame.MARKED)must(f.watchers().isEmpty()&&f.markRemaining()==0,
                        "public or clear receipt exposed a private watcher");
            }
        }
        must(outsider.views.isEmpty()&&outsider.ruptures.isEmpty()&&outsider.explosions==0
                &&outsider.camera==0&&outsider.corrections==0&&!outsider.p.hasEffect(MobEffects.DARKNESS),
                "a packet/status escaped the current admitted roster");
    }
    private void checkField(WaveTwoFrame privateView){
        must(privateView.watchers().size()==WaveTwoFrame.MAX_WATCHERS||privateView.watchers().size()==WaveTwoFrame.FALLBACK_WATCHERS,
                "unexpected private watcher count "+privateView.watchers().size());
        for(var w:privateView.watchers()){
            double x=w.x(),y=w.y(),z=w.z();
            must(r.arena().distanceSqr(x,z)<=RADIUS*RADIUS,"observer outside arena");
            var support=new AABB(x-.13,y-.07,z-.13,x+.13,y+.002,z+.13);
            var body=new AABB(x-.24,y+.025,z-.24,x+.24,y+2.55,z+.24);
            must(!world.noCollision(null,support)&&world.noCollision(null,body),"watcher not on walkable floor: "+w);
        }
    }
    private void checkStart(){
        var left=recent(party.getFirst());var right=recent(party.getLast());
        if(left==null||right==null)return;
        must((left.mode()==WaveTwoFrame.MARKED)!=(right.mode()==WaveTwoFrame.MARKED),
                "first marked owner not unique: "+left+"/"+right);
        owner=left.mode()==WaveTwoFrame.MARKED?party.getFirst():party.getLast();
        var mark=recent(owner);var pub=owner==party.getFirst()?right:left;
        must(pub.mode()==WaveTwoFrame.PUBLIC&&pub.sceneId()==mark.sceneId()
                &&pub.tick()==mark.tick()&&mark.age()<=1,"public/marked intro not synchronized");
        started=r.bossTick()-mark.age();sceneTick=mark.tick()-mark.age();sceneId=mark.sceneId();
        originalMarkEpoch=mark.epoch();
        markBeforeReconnect=mark;
        checkField(mark);checkPeers();
    }
    private void checkIntro(MinecraftServer server,long age){
        if(age<INTRO_TICKS)must(group().isEmpty(),"a real guard existed during the phantom introduction at "+age);
        if(age>=24&&!controls){
            for(var p:party)controls(p);
            controls=true;
        }
        if(age>=224&&!reconnected){
            var current=recent(owner);
            must(current.mode()==WaveTwoFrame.MARKED&&current.watchers().equals(markBeforeReconnect.watchers()),
                    "watcher world poses changed before reconnect");
            markBeforeReconnect=current;
            int slot=party.indexOf(owner);var old=owner;
            var at=old.p.position();server.getPlayerList().remove(old.p);old.channel.finishAndReleaseAll();
            owner=connect(server,old.name,at);party.set(slot,owner);
            must(r.bossParticipant(owner.p),"same UUID lost its admitted identity");
            reconnected=true;
        }
        if(reconnected&&age>=230&&age<INTRO_TICKS){
            var f=recent(owner);
            must(f!=null&&f.mode()==WaveTwoFrame.MARKED&&f.sceneId()==sceneId&&f.epoch()==originalMarkEpoch
                    &&f.seed()==markBeforeReconnect.seed()&&f.watchers().equals(markBeforeReconnect.watchers())&&f.age()>=224,
                    "rejoin replayed time, changed world poses, or moved the mark");
        }
        if(opening==null){
            opening=owner.views.stream().filter(f->f.activation()==WaveTwoFrame.WARNING).findFirst().orElse(null);
            if(opening!=null)must(opening.age()==ARM_AT&&opening.tick()-sceneTick==ARM_AT,
                    "opening WARNING did not start at exactly 340t: "+opening.age()+" / "+(opening.tick()-sceneTick));
            else must(age<=ARM_AT+1,"opening warning never published");
        }
        if(MODE.equals("blocked")&&opening!=null&&!blockedOpening){
            var target=opening.watchers().get(opening.selected());
            var projected=new Vec3(target.x(),target.y()+1.8,target.z());
            var from=owner.p.getEyePosition();
            var ray=new ClipContext(from,projected,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner.p);
            must(world.clip(ray).getType()==HitResult.Type.MISS,"the server warned a watcher that was already occluded");
            var watcherBody=new AABB(target.x()-.60,target.y(),target.z()-.60,target.x()+.60,target.y()+3.04,target.z()+.60);
            // Choose one empty voxel actually crossed by the eye ray. The
            // warning may select a legal nearby watcher, so an arbitrary wide
            // wall or fixed minimum margin around the midpoint is not valid.
            for(double fraction:new double[]{.5,.44,.56,.38,.62,.32,.68,.26,.74}){
                var pos=BlockPos.containing(from.lerp(projected,fraction));
                var voxel=new AABB(pos.getX(),pos.getY(),pos.getZ(),pos.getX()+1,pos.getY()+1,pos.getZ()+1);
                var state=world.getBlockState(pos);
                if(!state.isAir()||voxel.intersects(watcherBody)
                        ||party.stream().anyMatch(p->voxel.intersects(p.p.getBoundingBox()))
                        ||voxel.intersects(outsider.p.getBoundingBox()))continue;
                world.setBlockAndUpdate(pos,Blocks.STONE_BRICKS.defaultBlockState());
                var hit=world.clip(ray);
                if(hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos)){blockedOpening=true;break;}
                world.setBlockAndUpdate(pos,state);
            }
            must(blockedOpening,"no independent stone voxel occluded the valid warned ray: "+from+" -> "+projected);
        }
    }
    private void openGroup(long age,List<RiftMobs.Riftling> alive){
        if(alive.isEmpty()){must(age<=INTRO_TICKS+1,"missing group at live boundary");return;}
        must(age==INTRO_TICKS&&opening!=null&&opening.age()==ARM_AT,"actual group not exactly 20t after its opening mark");
        int expected=Math.clamp(6+ROSTER,8,18);
        must(alive.size()==expected&&alive.stream().allMatch(e->e.getType()==RiftMobs.RIFT_ENDER),
                "opening materialization did not replace one actual group slot: "+alive.size());
        var transformed=alive.stream().filter(e->e.variant()==REBORN_VARIANT).toList();
        if(MODE.equals("blocked")){
            must(blockedOpening&&transformed.isEmpty()&&owner.views.stream().noneMatch(f->f.activation()==WaveTwoFrame.MATERIALIZED),
                    "a warned watcher was materialized through an actual obstruction");
            System.out.printf("COPIMINE_WAVE_TWO_FIXTURE_BLOCKED_PASS warned=true trueBlock=true ordinaryGroup=%d reborn=0%n",alive.size());
            done=true;return;
        }
        must(transformed.size()==1,"opening selected zero or multiple genuine Reborn Endermen");
        material=transformed.getFirst();
        materialized=owner.views.stream().filter(f->f.activation()==WaveTwoFrame.MATERIALIZED).findFirst().orElse(null);
        must(materialized!=null&&materialized.selected()==opening.selected()&&materialized.tick()-opening.tick()==20,
                "materialized receipt did not seal the warned watcher once");
        var at=opening.watchers().get(opening.selected());
        must(material.position().distanceToSqr(new Vec3(at.x(),at.y(),at.z()))<2.25,"materialized at the wrong selected watcher");
        groupAt=r.bossTick();
        System.out.printf("WAVE_TWO_LIVE scene=%d warnAge=%d groupAge=%d size=%d marked=%s watchers=%d%n",
                sceneId,opening.age(),age,alive.size(),owner.name,opening.watchers().size());
    }

    private void sceneDeath(RiftMobs.Riftling actor,Peer killer,boolean veto){
        Vec3 stand=chamber.add(-2.2,0,0);
        actor.snapTo(chamber.x,chamber.y,chamber.z,0,0);actor.setDeltaMovement(Vec3.ZERO);
        killer.p.snapTo(stand.x,stand.y,stand.z,0,0);killer.p.setDeltaMovement(Vec3.ZERO);
        must(r.bossParticipant(killer.p)&&killer.p.isAlive()&&killer.p.hasLineOfSight(actor)
                &&actor.distanceToSqr(killer.p)<9,"lethal probe not a legitimate participant in range and line of sight");
        reject=veto?actor:null;
        boolean accepted;
        try{accepted=actor.hurtServer(world,world.damageSources().playerAttack(killer.p),9000);}
        finally{reject=null;}
        must(veto?!accepted&&actor.isAlive():accepted&&!actor.isAlive(),
                veto?"prior damage veto leaked an accepted kill":"legal native lethal hit did not kill a genuine group member");
    }
    private void checkPhysicalSafety(){
        must(outsider.p.getHealth()==outsiderHp&&outsider.p.position().distanceToSqr(outsiderStand)<.01
                &&outsider.p.getDeltaMovement().horizontalDistance()<.03,
                "visual rupture dealt damage, displaced, or launched the nearby unadmitted player");
        must(structure.entrySet().stream().allMatch(e->world.getBlockState(e.getKey()).equals(e.getValue())),
                "native scene mutated physical floor or chamber roof");
    }
    private void checkRupture(){
        if(lift==null){
            lift=rupture(owner,WaveTwoRuptureFrame.LIFT,-1);
            if(lift==null){must(r.bossTick()-groupAt<45,"legal native death did not publish LIFT");return;}
            must(lift.age()==0&&lift.sceneId()==sceneId&&lift.generation()==r.bossGeneration()
                    &&new Vec3(lift.x(),lift.y(),lift.z()).distanceToSqr(chamber)<1&&lift.lift16()>0
                    &&lift.lift16()<WaveTwoRuptureFrame.MAX_LIFT16&&lift.y()+lift.lift16()/16d+2.91<=roofY+.005,
                    "death lift ignores actual floor/roof context: "+lift);
            for(var p:party)must(rupture(p,WaveTwoRuptureFrame.LIFT,lift.eventId())!=null,"particle-only or private duplicate death scene");
        }
        if(MODE.equals("abort"))return;
        if(!firstRuptureComplete){
            checkPhysicalSafety();
            long physicsAge=world.getGameTime()-lift.tick();
            if(burstPeer==null&&physicsAge>=BURST_AT-3){
                burstPeer=party.stream().filter(p->p!=owner).findFirst().orElseThrow();
                burstPeerStand=chamber.add(0,0,-2.1);
                var p=burstPeer.p;
                p.snapTo(burstPeerStand.x,burstPeerStand.y,burstPeerStand.z,0,0);
                p.setDeltaMovement(Vec3.ZERO);
                burstPeerHp=p.getHealth();
                // Keep unrelated vanilla melee outside this one burst probe; real
                // actors remain alive and the event drives their normal AI.
                for(var guard:group())if(guard.position().distanceToSqr(chamber)<12*12){
                    var far=anchor.add(-16,0,17);
                    guard.snapTo(far.x,far.y,far.z,0,0);guard.setDeltaMovement(Vec3.ZERO);
                }
            }
            var burst=rupture(owner,WaveTwoRuptureFrame.BURST,lift.eventId());
            if(burst!=null){
                must(burst.age()==BURST_AT&&burst.tick()-lift.tick()==BURST_AT,"burst not exactly 60+4 world ticks after lift");
                for(var p:party)must(rupture(p,WaveTwoRuptureFrame.BURST,lift.eventId())!=null,"tracked audience did not receive committed burst");
                if(physicsAge<=BURST_AT+2){
                    must(burstPeer!=null&&r.bossParticipant(burstPeer.p)&&burstPeer.p.getHealth()==burstPeerHp
                            &&burstPeer.p.position().distanceToSqr(burstPeerStand)<.01
                            &&burstPeer.p.getDeltaMovement().horizontalDistance()<.03&&burstPeer.p.getDeltaMovement().y<.12,
                            "phase BURST applied real damage/knockback to an admitted viewer within 2.1 blocks");
                }
            }
            var end=rupture(owner,WaveTwoRuptureFrame.CLEAR,lift.eventId());
            if(end!=null){
                must(burst!=null&&end.tick()-lift.tick()==DEATH_END&&end.age()==DEATH_END,
                        "death scene cleanup did not occur at exact tick 94");
                firstRuptureComplete=true;
            }else must(world.getGameTime()-lift.tick()<=DEATH_END+2,"native death scene never reached bounded cleanup");
        }
    }
    private void combat(MinecraftServer server,List<RiftMobs.Riftling> alive){
        must(!r.phase().name().equals("RECOVERY_REQUIRED")&&r.state().progress==0&&!alive.isEmpty(),
                "phantom, canceled death, or one real death advanced/failed the group");
        long age=r.bossTick()-groupAt;
        if(age>=6&&!negativeProbes){
            must(material.isAlive()&&owner.ruptures.isEmpty(),"spawn was immediately treated as fake death");
            sceneDeath(material,owner,true);
            float old=material.getHealth();
            if(CHECK_ROSTER_HIT){
                must(outsider.p.isAlive()&&!r.bossParticipant(outsider.p)&&outsider.p.hasLineOfSight(material)
                        &&material.distanceToSqr(outsider.p)<9,"outside hit control is not a real nearby visible target");
                must(!material.hurtServer(world,world.damageSources().playerAttack(outsider.p),1)
                        &&material.getHealth()==old&&material.isAlive(),
                        "non-roster player actually damaged this genuine Wave 2 opponent");
                must(r.state().progress==0&&party.stream().allMatch(p->p.ruptures.isEmpty()),
                        "outside hit created progress or a private death receipt");
            }
            must(material.hurtServer(world,world.damageSources().playerAttack(owner.p),1)
                    &&material.isAlive()&&material.getHealth()<old,"nonlethal control damage did not land");
            negativeProbes=true;return;
        }
        if(age>=24&&material.isAlive()){
            must(owner.ruptures.isEmpty(),"blocked lethal or accepted nonlethal minted a fake rupture");
            sceneDeath(material,owner,false);
            must(!material.isInvisible(),"real Watcher corpse concealed from unnegotiated bystander");
            return;
        }
        if(!material.isAlive())checkRupture();
        if(MODE.equals("abort")){
            if(lift==null)return;
            canceled=lift;
            must(canceled.age()<=2&&rupture(owner,WaveTwoRuptureFrame.BURST,canceled.eventId())==null,
                    "cancellation probe accidentally waited beyond lift");
            must(r.stop(owner.p)==1,"normal abort refused on active wave");
            abort=true;clearWait=server.getTickCount();return;
        }
        if(age>=190&&firstRuptureComplete&&!ordinaryKilled){
            var ordinary=alive.stream().filter(e->e.variant()!=REBORN_VARIANT).findFirst().orElseThrow();
            sceneDeath(ordinary,owner,false);
            ordinaryKilled=true;
        }
        if(ordinaryKilled)for(var p:party)must(p.ruptures.stream().noneMatch(f->f.eventId()>0&&f.eventId()!=lift.eventId()),
                "death of a different ordinary Enderman minted a fake rupture");
        for(var viewer:party){
            var f=recent(viewer);
            if(viewer!=owner&&f!=null&&f.mode()==WaveTwoFrame.MARKED&&f.epoch()>originalMarkEpoch){
                must(!markRotated&&firstRuptureComplete&&age>=MARK_TICKS&&age<=MARK_TICKS+1&&f.markRemaining()==MARK_TICKS,
                        "mark change did not occur 400 server ticks after the first real group: "+age);
                must(recent(owner)!=null&&recent(owner).mode()!=WaveTwoFrame.MARKED,"old mark retained private visibility");
                markRotated=true;break;
            }
        }
        if(!markRotated){must(age<=MARK_TICKS+2,"mark did not rotate while real guards were alive");return;}
        checkPhysicalSafety();
        System.out.printf("WAVE12_LIVE_W2_PASS legacyCorpsePreserved=true watchers=%d opening=%d→%d variant=%d groupsSlotCount=%d "+
                "rotation=%d currentPoseReconnect=true private=true roofCap=%d lift=%d burst=%d end=%d noExplosion=true admittedNoBurstDamage=true controls=true ordinaryExcluded=true rosterHitGuard=%s%n",
                opening.watchers().size(),opening.age(),materialized.age(),REBORN_VARIANT,Math.clamp(6+ROSTER,8,18),
                age,lift.lift16(),DEATH_LIFT,BURST_AT,DEATH_END,CHECK_ROSTER_HIT?"PASS":"not-requested");
        done=true;server.halt(false);
    }

    private void verifyAbort(MinecraftServer server){
        for(var p:party){
            must(rupture(p,WaveTwoRuptureFrame.BURST,canceled.eventId())==null,
                    "stale rupture manufactured a burst after attempt abort");
            must((recent(p)!=null&&recent(p).mode()==WaveTwoFrame.CLEAR)
                    &&rupture(p,WaveTwoRuptureFrame.CLEAR,0)!=null,"normal abort did not clear viewer and queued rupture state");
        }
        checkPhysicalSafety();
        if(server.getTickCount()-clearWait<DEATH_END+3)return;
        must(outsider.views.isEmpty()&&outsider.ruptures.isEmpty()&&outsider.explosions==0,"abort leaked to outside roster");
        System.out.println("COPIMINE_WAVE_TWO_FIXTURE_CANCEL_PASS acceptedLift=true waveAndRuptureClear=true staleBurst=false");
        done=true;server.halt(false);
    }

    private void tick(MinecraftServer server){
        if(done||server.getTickCount()<25)return;
        try{
            for(var p:party)drain(p);drain(outsider);
            if(setupTick==0){prepare(server);return;}
            must(server.getTickCount()-setupTick<1160,"native Wave 2 fixture timeout "+r.statusLine()+" started="+started);
            if(started<0){
                must(group().isEmpty(),"old or invalid runtime spawned combat before any native INTRO receipt");
                // ArenaLease loads the real chunks before the event clock advances.
                // After that, missing typed age 0 is an immediate genuine failure.
                must(server.getTickCount()-setupTick<420 && r.bossTick()<=12,"no initial native Watcher lease after arena readiness");
                checkStart();return;
            }
            if(abort){verifyAbort(server);return;}
            long age=r.bossTick()-started;
            checkPeers();
            if(groupAt==0){
                checkIntro(server,age);
                if(age>=INTRO_TICKS)openGroup(age,group());
                if(done)server.halt(false);
            }else combat(server,group());
        }catch(Throwable failure){
            done=true;System.err.println("COPIMINE_WAVE_TWO_FIXTURE_FAILED t="+r.bossTick()+" status="+r.statusLine());
            failure.printStackTrace();server.halt(false);
        }
    }
}
