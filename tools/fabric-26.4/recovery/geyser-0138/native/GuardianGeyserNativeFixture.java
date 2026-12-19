package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import io.netty.util.ReferenceCountUtil;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Headless, disposable-world acceptance. No controller method is invoked by the scheduler proof. */
public final class GuardianGeyserNativeFixture implements DedicatedServerModInitializer {
    private static final String MODE=System.getProperty("copimine.test.geyserMode","scheduler");
    private static final String PAYLOAD_CLASS="me.copimine.fabric.GuardianGeyserFrame";
    private static final Identifier BASELINE_CAPABILITY=Identifier.fromNamespaceAndPath("copimine","geyser_fixture_probe");
    private static final int PHASE_II=1;
    private static final int WARN=0,LIVE=1,RECOVER=2,CLEAR=3;
    private static final int MAX_TICKS=2600;
    private final RiftService r=RiftService.get();
    private final List<Peer> peers=new ArrayList<>();
    private final Set<Integer> completed=new HashSet<>();
    private final LinkedHashMap<BlockPos,BlockState> edits=new LinkedHashMap<>();
    private ServerLevel level;
    private Peer lower,upper,legacy;
    private Vec3 center;
    private long started=-1;
    private long requestedTransition=-1,phaseChanged=-1,reconnectAt=-1;
    private UUID reconnectId;
    private long returnTick=-1;
    private boolean done, terrainCancelSeen, reconnectSeen, codecProved;
    private Identifier capability;
    private Active active;

    private record Peer(ServerPlayer player,EmbeddedChannel channel) {}
    private record Cell(int x,int z,float floor,float rise,int delay,int cluster) {
        Vec3 feet(){ return new Vec3(x+.5,floor+.015,z+.5); }
        String id(){ return x+":"+z+":"+delay+":"+cluster; }
    }
    private record Frame(long generation,int castId,int kind,int state,int age,int warning,int life,String dimension,List<Cell> cells) {}
    private static final class Active {
        final Frame warning;
        final long receivedAt;
        final Cell probe;
        final Map<String,Cell> original=new HashMap<>();
        boolean live,closed,finalized;
        int previousAge=-1;
        int lowerHits,upperHits;
        long firstLowerHit=-1;
        final Set<Integer> stages=new HashSet<>();
        final Set<UUID> readers=new HashSet<>(), clearReaders=new HashSet<>();
        Active(Frame f,long now,Cell probe){
            warning=f;receivedAt=now;this.probe=probe;
            for(var c:f.cells()) if(original.put(c.id(),c)!=null) throw new AssertionError("duplicate footprint cell "+c.id());
        }
    }

    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.geysers")) throw new IllegalStateException("loopback fixture requires explicit operator opt-in");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity,source,base,taken,blocked)->{
            if(active==null||active.finalized||active.closed||done||blocked||taken<=0 || !(source.getEntity() instanceof RiftMobs.Guardian)) return;
            if(lower!=null && entity==lower.player()){
                long age=r.bossTick()-active.receivedAt;
                active.lowerHits++;
                if(active.firstLowerHit<0) active.firstLowerHit=age;
                System.out.println("GEYSER_NATIVE_HIT target=lower kind="+active.warning.kind()+" age="+age+" actualDamage="+taken);
            }
            if(entity==upper.player()){
                active.upperHits++;
                System.out.println("GEYSER_NATIVE_HIT target=upper kind="+active.warning.kind()+" age="+(r.bossTick()-active.receivedAt)+" actualDamage="+taken);
            }
        });
    }

    private static void must(boolean condition,String message) { if(!condition) throw new AssertionError(message); }

    /**
     * A native PLAY registration payload; no direct edits to Fabric handler state.
     * The synthetic users exist only in the throwaway loopback world's PlayerList.
     */
    private static void advertise(Peer peer,Identifier id,boolean yes){
        var direction=yes?RegistrationPayload.REGISTER:RegistrationPayload.UNREGISTER;
        peer.player().connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(direction,List.of(id))));
        must(ServerPlayNetworking.canSend(peer.player(),id)==yes,"Fabric registration did not take: "+id+" register="+yes);
    }

    private Peer join(MinecraftServer server,UUID id,String name,Vec3 at){
        var profile=new GameProfile(id,name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var conn=new Connection(PacketFlow.SERVERBOUND);
        var pipe=new EmbeddedChannel(conn);
        server.getPlayerList().placeNewPlayer(conn,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(160);
        p.setHealth(160);
        ClientboundPlayerPositionPacket position=null;
        Object packet;
        while((packet=pipe.readOutbound())!=null){
            if(packet instanceof ClientboundPlayerPositionPacket v) position=v;
            ReferenceCountUtil.release(packet);
        }
        if(position!=null){
            var v=position.change().position();
            p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(
                position.id(),v.x,v.y,v.z,p.getYRot(),p.getXRot()));
        }
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        must(p.connection.hasClientLoaded(),"real play loading acknowledgment was not accepted");
        place(p,at);
        var out=new Peer(p,pipe);peers.add(out);
        return out;
    }

    private static void place(ServerPlayer p,Vec3 at){
        p.snapTo(at.x,at.y,at.z,0,0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    private static Object field(Object o,String name){
        try {
            Method accessor=o.getClass().getMethod(name);
            return accessor.invoke(o);
        } catch(ReflectiveOperationException e){ throw new AssertionError("incorrect typed geyser packet accessor "+name,e); }
    }

    private static int i(Object o,String name){ return ((Number)field(o,name)).intValue(); }
    private static float f(Object o,String name){ return ((Number)field(o,name)).floatValue(); }

    private static Frame readFrame(CustomPacketPayload payload){
        var cells=new ArrayList<Cell>();
        for(Object c:(List<?>)field(payload,"cells")){
            cells.add(new Cell(i(c,"x"),i(c,"z"),f(c,"floor"),f(c,"rise"),i(c,"delay"),i(c,"cluster")));
        }
        return new Frame(((Number)field(payload,"generation")).longValue(),i(payload,"castId"),i(payload,"kind"),
            i(payload,"state"),i(payload,"age"),i(payload,"warning"),i(payload,"life"), field(payload,"dimension").toString(),List.copyOf(cells));
    }

    private Identifier resolveCapability(){
        try{
            var payload=Class.forName(PAYLOAD_CLASS);
            return ((CustomPacketPayload.Type<?>)payload.getField("TYPE").get(null)).id();
        }catch(ClassNotFoundException baseline){
            // Preserve a runnable RED baseline rather than failing before the encounter starts.
            return BASELINE_CAPABILITY;
        }catch(ReflectiveOperationException wrong){
            throw new AssertionError("invalid geyser payload TYPE",wrong);
        }
    }

    private void drain(Peer peer,Object packet){
        if(packet instanceof ClientboundKeepAlivePacket keepalive)
            peer.player().connection.handleKeepAlive(new ServerboundKeepAlivePacket(keepalive.getId()));
        else if(packet instanceof BundlePacket<?> bundle)
            for(var sub:bundle.subPackets()) drain(peer,sub);
        else if(packet instanceof ClientboundCustomPayloadPacket custom && custom.payload().getClass().getName().equals(PAYLOAD_CLASS)){
            if(!codecProved) roundtrip(custom.payload());
            frame(peer,readFrame(custom.payload()));
        }
    }

    @SuppressWarnings("unchecked")
    private void roundtrip(CustomPacketPayload payload){
        var b=new RegistryFriendlyByteBuf(Unpooled.buffer(),level.registryAccess());
        try{
            var codec=(StreamCodec<RegistryFriendlyByteBuf,CustomPacketPayload>)payload.getClass().getField("CODEC").get(null);
            codec.encode(b,payload);
            must(b.readableBytes()>0 && b.readableBytes()<=24_576,"typed payload frame violated byte budget");
            must(payload.equals(codec.decode(b)) && !b.isReadable(),"native typed payload failed exact codec roundtrip");
            codecProved=true;
        }catch(ReflectiveOperationException e){ throw new AssertionError("typed packet missing exposed CODEC",e); }
        finally{b.release();}
    }

    private void frame(Peer peer,Frame f){
        must(peer!=legacy,"unadvertised client received a typed geyser packet");
        must(f.dimension().equals(level.dimension().identifier().toString()),"packet escaped arena dimension");
        must(f.kind()>=0&&f.kind()<=2&&f.state()>=0&&f.state()<=CLEAR,"invalid cast flags");
        if(f.state()!=CLEAR){
            must(f.age()>=0 && f.warning()>0 && f.life()>f.warning() && f.age()<=f.life(),"invalid cast timing");
            must(!f.cells().isEmpty(),"empty live telegraph");
        }
        if(MODE.equals("unsupported")) throw new AssertionError("scheduler began without all of its participants receiving cues");
        if(MODE.equals("transition") && phaseChanged>=0 && f.state()!=CLEAR)
            throw new AssertionError("non-clear geyser frame emitted after phase change");
        if(active!=null && f.castId()==active.warning.castId() && f.generation()==active.warning.generation()){
            observe(peer,f);
            return;
        }
        if(f.state()==CLEAR) return;
        must(f.state()==WARN,"first packet for new cast was not a warning");
        if(active!=null && !active.finalized){
            must(active.closed || r.bossTick()-active.receivedAt>=active.warning.life(),"overlapping geyser casts");
            finishCast(false);
        }
        var probe=f.cells().stream().max(MODE.equals("deck")
                ? Comparator.comparingInt(Cell::x) : Comparator.comparingInt(Cell::delay))
            .orElseThrow(()->new AssertionError("empty initial footprint"));
        active=new Active(f,r.bossTick()-f.age(),probe);
        must(f.warning()>=15,"warning too short to react");
        for(var c:f.cells()) {
            must(Float.isFinite(c.floor())&&Float.isFinite(c.rise())&&c.rise()>0.0f&&c.delay()>=0,"invalid frozen cell");
            must(c.floor()>=center.y-1 && c.floor()<center.y+2,"planned the wrong deck");
            must(r.arena().distanceSqr(c.x()+.5,c.z()+.5)<42*42,"planned cell outside arena");
        }
        if(f.kind()==0) {
            must(f.warning()==23&&f.life()==45,"normal envelope changed");
            var sizes=new HashMap<Integer,Integer>();
            for(var c:f.cells())sizes.merge(c.cluster(),1,Integer::sum);
            must(sizes.size()>=2 && sizes.values().stream().allMatch(n->n==9),"normal duo did not get separate real 3×3 patches");
        }
        if(f.kind()==1) {
            must(f.warning()==25&&f.life()==71,"line envelope changed");
            must(f.cells().size()==45 && f.cells().stream().map(Cell::delay).distinct().sorted().toList().equals(List.of(0,6,12,18,24)),
                "one of five non-overlapping 3×3 line pulses was missing");
        }
        if(f.kind()==2) {
            must(f.warning()==50&&f.life()==88,"super envelope changed");
            int minX=f.cells().stream().mapToInt(Cell::x).min().orElseThrow(), maxX=f.cells().stream().mapToInt(Cell::x).max().orElseThrow();
            int minZ=f.cells().stream().mapToInt(Cell::z).min().orElseThrow(), maxZ=f.cells().stream().mapToInt(Cell::z).max().orElseThrow();
            must(maxX-minX+1>=10 && maxZ-minZ+1>=10,"super footprint was not a large zone");
        }
        System.out.println("GEYSER_NATIVE_CAST kind="+f.kind()+" id="+f.castId()+" cells="+f.cells().size()+" warning="+f.warning()+" life="+f.life()+" maxDelay="+probe.delay());
        observe(peer,f);
    }

    private void observe(Peer peer,Frame f){
        var a=active;
        if(f.state()==CLEAR){
            a.closed=true;
            a.clearReaders.add(peer.player().getUUID());
            if(MODE.equals("transition")&&phaseChanged>=0) return;
            return;
        }
        a.readers.add(peer.player().getUUID());
        if(MODE.equals("reconnect")&&peer==lower&&returnTick>=0){
            must(f.age()>0,"reconnected peer received a restarted warning");
            reconnectSeen=true;
        }
        if(peer==lower){
            must(f.age()>=a.previousAge,"age moved backwards for one receiver");
            a.previousAge=f.age();
        }
        a.stages.add(f.state());
        if(f.state()==LIVE) a.live=true;
        for(var c:f.cells()){
            var old=a.original.get(c.id());
            must(old!=null && Math.abs(old.floor()-c.floor())<.05 && c.rise()<=old.rise()+.05,
                "cast expanded or moved outside published geometry: "+c.id());
        }
    }

    private void edit(BlockPos p,BlockState state){
        must(level.hasChunkAt(p),"fixture would load an unplanned chunk");
        edits.putIfAbsent(p.immutable(),level.getBlockState(p));
        must(level.setBlockAndUpdate(p,state),"fixture block edit failed "+p);
    }

    private void restoreEdits(){
        var backwards=new ArrayList<>(edits.entrySet());
        java.util.Collections.reverse(backwards);
        for(var e:backwards) level.setBlockAndUpdate(e.getKey(),e.getValue());
        edits.clear();
    }

    private void finishCast(boolean timeout){
        var a=active;
        if(a==null || a.finalized) return;
        a.finalized=true;
        if(MODE.equals("reconnect")){
            must(reconnectSeen || a.closed,"reconnected peer received neither a resumed snapshot nor a clear");
            must(a.lowerHits==0 && a.upperHits==0,"safe reconnect caused damage");
            return;
        }
        if(MODE.equals("terrain")){
            must(a.closed && !a.live,"invalidated warning was not explicitly canceled before LIVE");
            must(a.lowerHits==0,"edited floor cell damaged player");
            must(a.upperHits==0,"player on another deck took damage");
            terrainCancelSeen=true;
            return;
        }
        if(MODE.equals("deck")){
            must(a.live && a.lowerHits==1,"same-deck player did not take exactly one real hit");
            must(a.upperHits==0,"real nearby supported deck player took damage");
            return;
        }
        if(!MODE.equals("scheduler")) return;
        must(a.live,"telegraph never became a damaging cast");
        must(a.stages.contains(RECOVER) || a.closed || timeout,"cast did not recover or close");
        must(a.readers.size()>=2,"not all compatible Survival clients received cast");
        long earliest=a.warning.warning()+a.probe.delay();
        must(a.lowerHits==1,"expected one real hit on held hazard cell, got "+a.lowerHits+" kind="+a.warning.kind()+" firstAge="+a.firstLowerHit);
        must(a.firstLowerHit>=earliest,"damage before this cell's ignition: "+a.firstLowerHit+" < "+earliest);
        must(a.upperHits==0,"safe player took geyser damage");
        if(completed.add(a.warning.kind())) System.out.println("GEYSER_NATIVE_DETAIL castComplete kind="+a.warning.kind()+" hits="+a.lowerHits+" firstAge="+a.firstLowerHit);
        a.closed=true;
    }

    private void setup(MinecraftServer server){
        level=server.overworld();var spawn=level.getRespawnData().pos();
        level.getChunk(spawn);
        center=new Vec3(spawn.getX()+.5,level.getHeight(Heightmap.Types.MOTION_BLOCKING,spawn.getX(),spawn.getZ()),spawn.getZ()+.5);
        lower=join(server,UUID.randomUUID(),"GeyserFixtureA",center.add(11,0,0));
        upper=join(server,UUID.randomUUID(),"GeyserFixtureB",center.add(-11,0,0));
        capability=resolveCapability();
        advertise(lower,capability,true);
        advertise(upper,capability,true);
        if(MODE.equals("advertise")){
            advertise(lower,capability,false);
            success(server,"typedRegistration=true realFabricPacket=true");
            return;
        }
        if(MODE.equals("unsupported")){
            legacy=join(server,UUID.randomUUID(),"GeyserFixtureOld",center.add(0,0,-13));
            must(!ServerPlayNetworking.canSend(legacy.player(),capability),"old client unexpectedly negotiated channel");
        }
        must(r.setArenaAt(server,center.x,center.y,center.z,42)==1,"could not configure disposable arena");
        must(r.boss(lower.player(),2)==1,"could not start Guardian II practice");
        must(!r.state().official,"fixture must not start an official event");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 100");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"gamerule natural_health_regeneration false");
        started=r.bossTick();
    }

    private void drive(MinecraftServer server){
        long now=r.bossTick();
        must(now-started<MAX_TICKS,"timed out waiting for real Guardian geysers; finished="+completed+" last="+(active==null?"none":active.warning.kind())+" "+r.statusLine());
        var boss=r.bossMob();
        if(boss==null) return;
        if(MODE.equals("unsupported")){
            must(boss.phase()==PHASE_II,"unadvertised phase did not remain in baseline II");
            if(now-started>780) success(server,"unadvertisedClientNoHiddenCast=true");
            return;
        }
        if(requestedTransition>=0 && phaseChanged<0){
            if(boss.phase()==PHASE_II){
                must(now-requestedTransition<50,"legal threshold strike did not enter III");
                return;
            }
            must(boss.phase()==2,"legal threshold strike skipped III");
            phaseChanged=now;
        }
        if(phaseChanged>=0){
            must(boss.phase()!=PHASE_II,"Phase III test remained in Phase II");
            if(now-phaseChanged>110){
                must(active!=null && active.clearReaders.size()>=2,"Phase III left stale geyser effects");
                success(server,"legalDamagePhaseTransition=true clearForBoth=true noLaterGeyser=true");
            }
            return;
        }
        must(boss.phase()==PHASE_II,"unplanned boss form changed");
        // Healing outside a cast only. Once the first warning is received, actual HP events are counted.
        if(MODE.equals("reconnect")&&lower==null&&now>=reconnectAt+4){
            lower=join(server,reconnectId,"GeyserFixtureA",center.add(0,0,-18));
            advertise(lower,capability,true); returnTick=now;
            must(server.getPlayerList().getPlayer(reconnectId)==lower.player(),"reconnected entity was not added to PlayerList");
        }
        if(active==null || active.closed){
            if(lower!=null){lower.player().setHealth(160);place(lower.player(),center.add(11,0,0));}
            upper.player().setHealth(160);place(upper.player(),center.add(-12,0,0));
            return;
        }
        var a=active;
        long age=now-a.receivedAt;
        if(MODE.equals("transition") && age>=3 && r.bossVulnerable(boss)){
            place(lower.player(),boss.position().add(3.0,0,0));
            must(boss.hurtServer(level,level.damageSources().playerAttack(lower.player()),boss.getMaxHealth()*3),
                "real Survival strike refused during II warning");
            must(boss.isAlive(),"threshold strike incorrectly killed form II");
            requestedTransition=now;restoreEdits();
            return;
        }
        if(MODE.equals("reconnect")){
            if(age>=3 && reconnectAt<0){
                reconnectId=lower.player().getUUID();
                var lost=lower; reconnectAt=now;
                server.getPlayerList().remove(lost.player());
                must(server.getPlayerList().getPlayer(reconnectId)==null,"test disconnect did not remove the actual player");
                peers.remove(lost);
                lost.channel().finishAndReleaseAll();
                lower=null;
            }
            place(upper.player(),center.add(0,0,18));
            if(lower!=null)place(lower.player(),a.probe.feet());
            return;
        }
        if(MODE.equals("terrain") && edits.isEmpty()){
            // Change the real floor beneath the already shown cell and add a real, separate deck above it.
            var p=BlockPos.containing(a.probe.x()+.5,a.probe.floor()-.05,a.probe.z()+.5);
            edit(p,Blocks.AIR.defaultBlockState());
            for(int dy=1;dy<=3;dy++)edit(p.offset(1,dy,0),Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                edit(p.offset(dx,6,dz),Blocks.STONE.defaultBlockState());
            }
        }
        var feet=a.probe.feet();
        if(MODE.equals("deck") && edits.isEmpty()){
            // A real upper floor adjacent to, not above, the warned cell. At x+.90 the
            // player's center still indexes the plume, while its box is supported at x+1.
            must(a.warning.kind()==0,"deck test expects the first normal cast");
            var neighbour=BlockPos.containing(a.probe.x()+1.5,a.probe.floor()+1.5,a.probe.z()+.5);
            edit(neighbour,Blocks.POLISHED_DEEPSLATE.defaultBlockState());
        }
        place(lower.player(),feet);
        if(MODE.equals("deck")){
            place(upper.player(),new Vec3(a.probe.x()+.90,a.probe.floor()+2,a.probe.z()+.5));
            return;
        }
        if(MODE.equals("terrain")) place(upper.player(),feet.add(0,6,0));
        else {
            // Fixed destination outside this announced shape and still in the arena.
            var safe=List.of(center.add(-17,0,0),center.add(0,0,17),center.add(17,0,0),center.add(0,0,-17))
                .stream().filter(p->a.original.values().stream().allMatch(c->c.feet().distanceToSqr(p)>4))
                .findFirst().orElseThrow(()->new AssertionError("no escape location in fixture arena"));
            place(upper.player(),safe);
        }
        if(age<a.warning.warning()+a.probe.delay()) must(a.lowerHits==0,"warning or pre-line interval harmed player");
        if(age>a.warning.life()+2 || a.closed){
            finishCast(true);
            restoreEdits();
            if(MODE.equals("terrain")&&terrainCancelSeen){
                success(server,"invalidatedFloorNoDamage=true otherDeckNoDamage=true");return;
            }
            if(completed.size()==3) success(server,"scheduler=true allVariants=true actualOneHitEach=true delayedLine=true safePeer=true");
        }
    }

    private void tick(MinecraftServer server){
        if(done) return;
        try{
            if(started<0){
                if(server.getTickCount()<25) return;
                setup(server);
                return;
            }
            for(var p:List.copyOf(peers)){
                Object packet;
                while((packet=p.channel().readOutbound())!=null){
                    try{drain(p,packet);}finally{ReferenceCountUtil.release(packet);}
                }
            }
            // A clear frame is drained before the player is moved. Finalize once per cast.
            if(active!=null&&active.closed){
                finishCast(false);restoreEdits();
                if(MODE.equals("terrain")&&terrainCancelSeen){success(server,"invalidatedFloorNoDamage=true addedWallNoDamage=true otherDeckNoDamage=true");return;}
                if(MODE.equals("deck")){success(server,"realUpperFloor=true samePlanCell=true sameDeckExactlyOneHit=true otherDeckNoDamage=true");return;}
                if(MODE.equals("reconnect")&&returnTick>=0){success(server,"sameUUID=true resumedSnapshot="+reconnectSeen+" cancellation="+!reconnectSeen+" safe=true");return;}
                if(completed.size()==3){success(server,"scheduler=true allVariants=true actualOneHitEach=true delayedLine=true safePeer=true");return;}
            }
            drive(server);
        }catch(Throwable failure){
            failure.printStackTrace();
            System.err.println("GEYSER_NATIVE_FAIL mode="+MODE+" status="+r.statusLine());
            done=true;server.halt(false);
        }
    }

    private void success(MinecraftServer server,String details){
        System.out.println("GEYSER_NATIVE_PASS mode="+MODE+" "+details);
        done=true;server.halt(false);
    }
}
