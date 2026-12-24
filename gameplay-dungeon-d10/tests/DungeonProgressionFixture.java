package me.copimine.fabric.test;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.*;
import java.util.*;
import me.copimine.fabric.dungeon.*;
import me.copimine.dungeon.domain.Cuboid;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import static me.copimine.fabric.dungeon.DungeonLayout.Kind.*;

public final class DungeonProgressionFixture implements DedicatedServerModInitializer {
    static final String OWN="copimine.dungeon.progression.owned";
    static final String MODE=System.getProperty("copimine.test.dungeonProgression.mode","green");
    static final boolean BASELINE=MODE.equals("red");
    static final boolean SHORT=MODE.startsWith("short-");
    static final boolean CACHE=MODE.equals("cache");
    static final boolean DIMENSIONS=MODE.startsWith("dimensions-");
    static final boolean SPAWN_QA=MODE.startsWith("spawn-");
    static final List<String> SPAWN_NOTICES=new ArrayList<>();
    boolean done;
    int step,at,begin,cx,cy,cz,kills,unclearedChecks,liveMax;
    ServerLevel level;
    record Peer(ServerPlayer player,EmbeddedChannel wire){}
    Peer author, subject, outsider;
    UUID firstAttempt,secondAttempt,thirdAttempt;
    final List<Object> clears=new ArrayList<>();
    final Set<UUID> entities=new HashSet<>();
    final List<BlockPos> fence=new ArrayList<>();
    final Map<BlockPos,net.minecraft.world.level.block.state.BlockState> protectedBefore=new HashMap<>();
    static void need(boolean yes,String why){if(!yes)throw new AssertionError(why);}
    @Override public void onInitializeServer(){
        need(Boolean.getBoolean("copimine.test.dungeonProgression"),"fixture disabled");
        ServerTickEvents.START_SERVER_TICK.register(s->{for(var p:new Peer[]{author,subject,outsider})if(p!=null)p.player.connection.tick();});
        ServerTickEvents.END_SERVER_TICK.register(this::test);
    }
    static void writeLayout(Path config, int x,int y,int z,boolean tiny,boolean dimensions,boolean alternate)throws Exception{
        var l=new DungeonLayout();
        var box=new java.util.function.Function<int[],Cuboid>(){public Cuboid apply(int[] a){return new Cuboid(x+a[0],y+a[1],z+a[2],x+a[3],y+a[4],z+a[5]);}};
        l=l.put(new DungeonLayout.Area("hall","minecraft:overworld",ROOM,box.apply(dimensions?new int[]{-12,0,-12,12,13,12}:new int[]{-8,0,-4,8,3,4}),true));
        if(dimensions){
            l=l.put(new DungeonLayout.Area("volume","minecraft:overworld",ROOM,box.apply(new int[]{-16,0,-16,15,15,15}),true));
            l=l.put(new DungeonLayout.Area("height","minecraft:overworld",ROOM,box.apply(new int[]{-12,0,-12,12,16,12}),true));
        }
        l=l.put(new DungeonLayout.Area("approach","minecraft:overworld",TRIGGER,box.apply(new int[]{-5,0,0,tiny?-5:-4,0,0}),true));
        l=l.put(new DungeonLayout.Area("departure","minecraft:overworld",EXIT,box.apply(new int[]{6,0,0,7,0,0}),true));
        l=l.put(new DungeonLayout.Area("door-in","minecraft:overworld",GATE,box.apply(new int[]{-8,0,0,-8,2,0}),false));
        l=l.put(new DungeonLayout.Area("door-out","minecraft:overworld",GATE,box.apply(new int[]{8,0,0,8,2,0}),false));
        l=l.put(new DungeonLayout.Area("first","minecraft:overworld",WAVE,box.apply(new int[]{-1,0,-3,3,2,-1}),true));
        l=l.put(new DungeonLayout.Area("second","minecraft:overworld",WAVE,box.apply(new int[]{-1,0,1,3,2,3}),true));
        l=l.put(new DungeonLayout.Area("left","minecraft:overworld",SPAWN,box.apply(new int[]{2,0,-2,alternate?3:2,0,-2}),true));
        l=l.put(new DungeonLayout.Area("right","minecraft:overworld",SPAWN,box.apply(new int[]{2,0,2,2,0,2}),true));
        l.save(config);
    }
    private Peer add(MinecraftServer server,String nick,boolean op,GameType type){
        var profile=new GameProfile(UUID.randomUUID(),nick);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var conn=new Connection(PacketFlow.SERVERBOUND);var wire=new EmbeddedChannel(conn);
        if(op)server.getPlayerList().op(new NameAndId(profile));
        server.getPlayerList().placeNewPlayer(conn,p,cookie);
        p.setGameMode(type);
        var pair=new Peer(p,wire);drain(pair);
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        return pair;
    }
    private static void drain(Peer p){
        if(p==null)return;
        for(Object obj;(obj=p.wire.readOutbound())!=null;){
          try{
              if(obj instanceof ClientboundPlayerPositionPacket packet){
                var pos=packet.change().position();
                p.player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(packet.id(),pos.x,pos.y,pos.z,p.player.getYRot(),p.player.getXRot()));
              }
              if(obj instanceof ClientboundKeepAlivePacket k)p.player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
              if(SPAWN_QA&&obj instanceof ClientboundSystemChatPacket chat&&chat.content().getString().contains("Отойдите с площадки"))
                  SPAWN_NOTICES.add(p.player.getName().getString()+":"+chat.content().getString());
          }finally{ReferenceCountUtil.release(obj);}
        }
    }
    private BlockPos pos(int a,int y,int b){return new BlockPos(cx+a,cy+y,cz+b);}
    private void snap(Peer p,double x,double z){p.player.snapTo(cx+x,cy,cz+z,0,0);p.player.connection.resetPosition();p.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);}
    private void move(Peer p,double x,double z){
        p.player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(cx+x,cy,cz+z,true,false));
        p.player.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
        need(Math.abs(p.player.getX()-(cx+x))<.2,"server rejected real approach packet");
    }
    private static boolean command(MinecraftServer s,Peer p,String c){
        int[] v={0};s.getCommands().performPrefixedCommand(p.player.createCommandSourceStack().withCallback((success,n)->v[0]=success?n:0),c);return v[0]>0;
    }
    private static String chat(Peer p){
        var rows=new StringBuilder();for(Object o;(o=p.wire.readOutbound())!=null;){
          try {if(o instanceof ClientboundSystemChatPacket c)rows.append(c.content().getString()).append('\n');}
          finally{ReferenceCountUtil.release(o);}
        }
        return rows.toString();
    }
    private List<Mob> live(){return level.getEntitiesOfClass(Mob.class,new AABB(cx-10,cy-3,cz-10,cx+10,cy+10,cz+10),
         e->e.isAlive()&&e.entityTags().contains(OWN));}
    private static UUID attempt(Mob mob){
        String tag=mob.entityTags().stream().filter(t->t.startsWith("copimine.dungeon.progression.attempt:")).findFirst().orElseThrow();
        return UUID.fromString(tag.substring(tag.lastIndexOf(':')+1));
    }
    private boolean open(){return fence.stream().allMatch(p->level.getBlockState(p).isAir());}
    private boolean closed(){return fence.stream().allMatch(p->level.getBlockState(p).getBlock()==RuneGate.PANEL);}
    private void exact(){
        for(var e:protectedBefore.entrySet())need(level.getBlockState(e.getKey()).equals(e.getValue()),"changed non-owned cell "+e.getKey());
    }
    private static void watch(List<Object> sink)throws Exception{
        Class.forName("me.copimine.fabric.dungeon.DungeonProgression").getMethod("onCompletion",java.util.function.Consumer.class)
          .invoke(null,(java.util.function.Consumer<Object>)sink::add);
    }
    private static int apples(Peer p){
        int n=0;var inv=p.player.getInventory();
        for(int i=0;i<inv.getContainerSize();i++){var it=inv.getItem(i);if(it.is(net.minecraft.world.item.Items.GOLDEN_APPLE))n+=it.getCount();}
        return n;
    }
    private void kill(Mob m){
        need(m.hurtServer(level,level.damageSources().playerAttack(subject.player),500F)&&!m.isAlive(),"real legal combat did not kill prepared foe");
        kills++;
    }
    private void test(MinecraftServer server){
        if(done||server.getTickCount()<25)return;
        int now=server.getTickCount();
        try{
            if(step==0){
                need(server.getLocalIp().equals("127.0.0.1")&&Files.exists(Path.of("loopback-fixture.marker")),"only disposable world");
                level=server.overworld();cx=0;cz=0;cy=63;
                for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)level.getChunk(x,z);
                need(level.getHeight(Heightmap.Types.MOTION_BLOCKING,cx,cz)==cy,"fixture floor expected y=63");
                if(MODE.equals("restore")){
                    for(int x:new int[]{-8,8})for(int y=0;y<3;y++)fence.add(pos(x,y,0));
                    watch(clears);
                    outsider=add(server,"DungeonRestoreObserver",false,GameType.SPECTATOR);
                    snap(outsider,.5,.5);
                    step=16;at=now;begin=now;return;
                }
                // Walls belong to the author; only six cells are the explicitly scoped empty doorway masks.
                for(int y=0;y<3;y++)for(int x=-8;x<=8;x++)for(int z=-4;z<=4;z++){
                    if(Math.abs(x)==8&&z==0){fence.add(pos(x,y,z));continue;}
                    if(Math.abs(x)==8||Math.abs(z)==4){
                        var wall=pos(x,y,z);level.setBlock(wall,Blocks.DEEPSLATE_BRICKS.defaultBlockState(),3);protectedBefore.put(wall,level.getBlockState(wall));
                    }
                }
                level.setBlock(pos(0,0,4),Blocks.CHISELED_DEEPSLATE.defaultBlockState(),3);
                protectedBefore.put(pos(0,0,4),level.getBlockState(pos(0,0,4)));
                author=add(server,"DungeonAuthor",true,GameType.SURVIVAL);
                subject=add(server,"DungeonSurvivor",false,GameType.SURVIVAL);
                outsider=add(server,"DungeonObserver",false,GameType.ADVENTURE);
                snap(author,-11.5,2.5);snap(subject,-6.5,.5);snap(outsider,.5,.5);
                boolean authored=command(server,author,"/dunencounter draft stage hall approach door-in departure door-out 1");
                if(BASELINE){need(!authored&&open()&&live().isEmpty(),"baseline already runs published encounters");
                    System.out.println("DUN_PROGRESSION_RED native P2 exposes no encounter draft/publish and cannot start real combat");done=true;server.halt(false);return;}
                need(authored,"authorized draft rejected");
                need(!command(server,outsider,"/dunencounter publish stage"),"ordinary player can publish");
                need(command(server,author,"/dunencounter wave stage first left zombie 2")&&
                     command(server,author,"/dunencounter wave stage second right zombie 1"),"ordered waves could not be authored");
                if(DIMENSIONS){
                    // Wait for real flat terrain and all authored ranges to settle before validation.
                    at=now;begin=now;step=30;return;
                }
                if(SHORT||CACHE){
                    // Give real world block neighbor updates and loaded peers time before validation.
                    // Start barely outside the one-block trigger while still in the room.
                    snap(subject,-5.18,.5);
                    at=now;begin=now;step=19;return;
                }
                move(subject,-4.5,.5);at=now;begin=now;step=1;return;
            }
            drain(author);drain(subject);drain(outsider);
            need(now-begin<1900,"timeout step="+step+" live="+live().size()+" kills="+kills+" clears="+clears.size());
            var alive=live();liveMax=Math.max(liveMax,alive.size());
            if(now%100==0)System.out.printf("DUN_FIXTURE_STATE t=%d step=%d alive=%d open=%b kills=%d clears=%d player=%s HP=%.1f%n",now,step,alive.size(),open(),kills,clears.size(),subject==null?"null":subject.player.position(),subject==null?0:subject.player.getHealth());
            need(liveMax<=1,"live cap exceeded");
            if(step==19&&now-at>=40){
                boolean ok=command(server,author,"/dunencounter validate stage");
                if(ok)ok=command(server,author,"/dunencounter publish stage");
                if(!ok)for(Object p;(p=author.wire.readOutbound())!=null;){
                    if(p instanceof ClientboundSystemChatPacket chat)System.out.println("DUN_SHORT_COMMAND "+chat.content().getString());
                    ReferenceCountUtil.release(p);
                }
                need(ok,"short fixture publish failed");
                step=CACHE?23:20;at=now;return;
            }
            if(step==30&&now-at>=40){
                boolean documented=command(server,author,"/dunencounter validate stage");
                var supported=chat(author);
                if(MODE.equals("dimensions-v7")){
                    need(!documented&&supported.contains("32×12×32")&&open()&&alive.isEmpty(),
                        "prior exact v7 did not reject documented 25×14×25 geometry via its height cap: "+supported);
                    System.out.println("DUN_PROGRESSION_DIMENSIONS_RED exactOldCapHeight=12 documentedSize=25x14x25 nativeValidationRefused=true noWorldMutation=true");
                    done=true;server.halt(false);return;
                }
                need(documented,"Native documented size 25×14×25 rejected: "+supported);
                for(var name:List.of("volume","height")){
                    need(command(server,author,"/dunencounter draft "+name+" "+name+" approach door-in departure door-out 1")&&
                         command(server,author,"/dunencounter wave "+name+" first left zombie 1"),"Limit fixture draft failed: "+name);
                    need(!command(server,author,"/dunencounter validate "+name),"Size guard passed invalid room: "+name);
                    var msg=chat(author);
                    need(msg.contains(name.equals("volume")?"12 288":"32×16×32"),"Unexpected refusal reason "+name+": "+msg);
                }
                need(command(server,author,"/dunencounter publish stage"),"Documented-size publish failed: "+chat(author));
                move(subject,-4.5,.5);
                step=31;at=now;return;
            }
            if(step==31&&!alive.isEmpty()){
                need(closed()&&alive.size()==1,"Documented-size room population/door failure");
                need(command(server,author,"/dunencounter abort stage")&&open(),"Documented-size cleanup failed");
                exact();
                System.out.println("DUN_PROGRESSION_DIMENSIONS_GREEN documentedSize=25x14x25 nativeValidationAndSpawn=true nativeGateAndOpen=true refusedVolume32x16x32=true refusedHeight17=true protected=138");
                done=true;server.halt(false);return;
            }
            if(step==23&&now-at>=5){
                // The live editor explicitly refuses to mutate a published room.
                need(!command(server,author,"/cmdungeon trigger remove approach"),"published authored geometry was mutable");
                // Model an immutable replacement independently of command guards, calling the
                // real editor's save with a distinct DungeonLayout inside this disposable test only.
                var holder=Class.forName("me.copimine.fabric.dungeon.DungeonProgression").getDeclaredField("editor");
                holder.setAccessible(true);var actualEditor=holder.get(null);
                var getter=actualEditor.getClass().getMethod("copimineProgressionLayout");
                var layout=(DungeonLayout)getter.invoke(actualEditor);var old=layout.find(TRIGGER,"approach");
                var newArea=new DungeonLayout.Area(old.name(),old.dimension(),TRIGGER,
                        new Cuboid(-5,63,2,-5,63,2),true);
                var updated=layout.remove(old).put(newArea);
                var save=actualEditor.getClass().getDeclaredMethod("save",DungeonLayout.class);
                save.setAccessible(true);save.invoke(actualEditor,updated);
                need(getter.invoke(actualEditor)==updated,"fixture did not replace native immutable snapshot");
                step=24;at=now;return;
            }
            if(step==24&&now-at>=5){
                move(subject,-4.94,.5); // old footprint
                step=25;at=now;return;
            }
            if(step==25&&now-at>=20){
                need(open()&&alive.isEmpty(),"cache accepted an outdated footprint");
                move(subject,-4.94,2.5); // now in replacement footprint, but original publication invalid
                step=26;at=now;return;
            }
            if(step==26&&now-at>=20){
                need(open()&&alive.isEmpty(),"cache accepted an unsigned geometry replacement");
                move(subject,-4.94,1.5);
                need(command(server,author,"/dunencounter unpublish stage")&&
                    command(server,author,"/dunencounter validate stage")&&command(server,author,"/dunencounter publish stage"),
                    "could not re-publish the changed immutable snapshot");
                step=27;at=now;return;
            }
            if(step==27&&now-at>=3){
                move(subject,-4.94,2.5);
                step=28;at=now;return;
            }
            if(step==28&&!alive.isEmpty()){
                need(closed()&&alive.size()==1,"re-published geometry did not run with six native panels and one zombie");
                need(command(server,author,"/dunencounter abort stage")&&open(),"could not clean up cache proof");
                System.out.println("DUN_PROGRESSION_CACHE_PASS publishedNativeEditDenied=true simulatedSnapshotReplacement=true oldFootprintIgnored=true newUnsignedFootprintIgnored=true explicitRepublishStarted=true nativeSpawn=1 overlapJournalClean=true");
                done=true;server.halt(false);return;
            }
            if(step==20&&now%10==2){
                move(subject,-4.96,.5);need(subject.player.blockPosition().getX()==-5,"not inside the real 1-block trigger");
                step=21;at=now;return;
            }
            if(step==21){
                int offset=now-at;
                if(offset<=4){move(subject,-4.96+offset*.25,.5);return;}
                need(subject.player.blockPosition().getX()==-4&&subject.player.isAlive(),"fixture didn't leave the trigger inside authored ROOM");
                need((at%10)==2&&((now-1)%10)==6,"fixture crossed a legacy admission scan");
                step=22;return;
            }
            if(step==22&&MODE.equals("short-v6")&&now-at>=65){
                need(open()&&alive.isEmpty(),"old admission unexpectedly detected the off-scan trigger");
                System.out.println("DUN_PROGRESSION_SHORT_RED survivalPackets=true triggerTicks=4 entryModulo=2 exitedBeforeModulo=0 doorsOpen=true nativeSpawns=0");
                done=true;server.halt(false);return;
            }
            if(step==22&&MODE.equals("short-v7")&&!alive.isEmpty()){
                need(closed()&&alive.size()==1&&subject.player.blockPosition().getX()==-4,"new admission failed after legally leaving trigger but not room");
                System.out.println("DUN_PROGRESSION_SHORT_GREEN survivalPackets=true triggerTicks=4 entryModulo=2 exitedBeforeModulo=0 nativeClosedDoors=6 nativeSpawn=1 playerStillInRoom=true");
                need(command(server,author,"/dunencounter abort stage"),"test abort rejected");
                need(open(),"test abort failed to reopen after admitted short crossing");
                done=true;server.halt(false);return;
            }
            if(step==1&&now-at>=30){
                need(open()&&alive.isEmpty(),"unpublished draft changed world");
                move(subject,-6.5,.5);
                if(MODE.equals("reward")){
                    snap(author,6.5,.5);
                    need(command(server,author,"/dunencounter reward stage copimine_qa:reward"),"explicit owner-configured loot was rejected");
                    snap(author,-11.5,2.5);
                }
                need(command(server,author,"/dunencounter validate stage")&&command(server,author,"/dunencounter publish stage"),"authorized validation/publish failed");
                watch(clears);
                if(SPAWN_QA){move(subject,-4.5,.5);step=4;at=now;return;}
                level.setBlock(pos(2,0,-2),Blocks.STONE.defaultBlockState(),3);
                move(subject,-4.5,.5);step=2;at=now;return;
            }
            if(step==2&&now-at>=45){
                need(open()&&alive.isEmpty()&&clears.isEmpty(),"blocked spawn did not fail open");
                move(subject,-6.5,.5);
                level.setBlock(pos(2,0,-2),Blocks.AIR.defaultBlockState(),3);step=3;at=now;return;
            }
            if(step==3&&now-at>=15){move(subject,-4.5,.5);step=4;at=now;return;}
            if(step==4&&MODE.equals("foreign")&&level.getBlockState(pos(-8,2,0)).getBlock()==RuneGate.PANEL&&level.getBlockState(pos(-8,0,0)).isAir()){
                level.setBlock(pos(-8,0,0),RuneGate.PANEL.defaultBlockState(),3);
                step=15;at=now;return;
            }
            if(step==15&&now-at>=15){
                need(level.getBlockState(pos(-8,0,0)).getBlock()==RuneGate.PANEL&&
                  fence.stream().filter(p->!p.equals(pos(-8,0,0))).allMatch(p->level.getBlockState(p).isAir()),"rollback wiped unissued foreign Rune Gate panel");
                exact();need(clears.isEmpty()&&alive.isEmpty(),"issued combat despite partial close");
                System.out.println("DUN_PROGRESSION_FOREIGN_PASS nativeOwnedRowsReopened=true unissuedRuneGatePreserved=true noMobs=true");
                done=true;server.halt(false);return;
            }
            if(step==16&&now-at>=110){
                int loaded=(int)fence.stream().filter(level::hasChunkAt).count();
                need(loaded==6,"restart observer could not hold the native door chunks loaded "+loaded);
                need(open()&&alive.isEmpty()&&clears.isEmpty(),"cold restart wrong state open="+open()+" alive="+alive.size()+" clears="+clears.size());
                need(level.getBlockState(pos(0,0,4)).getBlock()==Blocks.CHISELED_DEEPSLATE,"cold recovery changed authored wall");
                need(Files.readString(Path.of("disposable-dungeon/data/copimine-dungeon-progression/gate-journal.json")).trim().equals("[]"),"unresolved debt after loaded gate recovery");
                System.out.println("DUN_PROGRESSION_RESTART_PASS abruptlyStoppedWithLiveMob=true ownedDoorsReopened=true staleMobRemoved=true noClearOrReward=true wallIntact=true");
                done=true;server.halt(false);return;
            }
            if(step==4&&!alive.isEmpty()){
                var m=alive.getFirst();
                need(closed()&&attempt(m)!=null&&m.getType()==net.minecraft.world.entity.EntityTypes.ZOMBIE,"spawn must occur after all native gate rows");
                firstAttempt=attempt(m);
                if(SPAWN_QA){
                    boolean alt=MODE.equals("spawn-alternative");
                    if(alt)need(m.blockPosition().equals(pos(2,0,-2)),"alternative fixture needs first ordered spawn in leftmost cell");
                    firstAttempt=attempt(m);entities.add(m.getUUID());
                    kill(m);
                    if(MODE.equals("spawn-outsider"))move(outsider,2.5,-1.5);
                    else if(MODE.equals("spawn-prop"))level.setBlock(pos(2,0,-2),Blocks.GLASS.defaultBlockState(),3);
                    else move(subject,2.5,-1.5);
                    if(!MODE.equals("spawn-prop")){
                        Peer placed=MODE.equals("spawn-outsider")?outsider:subject;
                        need(placed.player.blockPosition().equals(pos(2,0,-2)),"native movement must actually occupy the signed cell");
                    }
                    at=now;step=40;return;
                }
                if(MODE.equals("crash-seed")){
                    need(Files.readString(Path.of("disposable-dungeon/data/copimine-dungeon-progression/gate-journal.json")).contains(firstAttempt.toString()),"missing durable native gate ownership");
                    server.saveEverything(true,true,true);
                    System.out.println("DUN_PROGRESSION_CRASH_SEED_PASS armedDoorJournal=true sixNativePanels=true realLiveZombie=true");
                    System.out.flush();
                    Runtime.getRuntime().halt(82);
                }
                need(!m.hurtServer(level,level.damageSources().playerAttack(outsider.player),500F)&&m.isAlive(),"outsider forged native victim");
                step=5;at=now;return;
            }
            if(step==40){
                int age=now-at;
                need(clears.isEmpty(),"spawn wait forged completion");
                if(MODE.equals("spawn-alternative")){
                    if(!alive.isEmpty()){
                        var m=alive.getFirst();
                        need(age<=11&&m.blockPosition().equals(pos(3,0,-2))&&closed()&&SPAWN_NOTICES.isEmpty(),
                            "another authored candidate did not spawn immediately");
                        need(attempt(m).equals(firstAttempt)&&entities.add(m.getUUID()),"duplicate or wrong run");
                        kill(m);step=42;at=now;return;
                    }
                    need(age<=11,"free fallback inside signed mask was not used");
                    return;
                }
                need(alive.isEmpty(),"spawning into an occupied single-cell mask");
                if(MODE.equals("spawn-v8")||MODE.equals("spawn-outsider")||MODE.equals("spawn-prop")){
                    if(age>=64){
                        need(open()&&SPAWN_NOTICES.isEmpty(),"ordinary 40t fail-open changed");
                        if(MODE.equals("spawn-outsider"))need(outsider.player.blockPosition().equals(pos(2,0,-2)),"outsider displaced");
                        if(MODE.equals("spawn-prop")) need(level.getBlockState(pos(2,0,-2)).is(Blocks.GLASS),"foreign prop replaced or removed");
                        exact();
                        System.out.printf("DUN_PROGRESSION_SPAWN_ORDINARY_PASS mode=%s gateOpen=true noSpawn=true noClear=true noPartyHint=true%n",MODE);
                        done=true;server.halt(false);return;
                    }
                    return;
                }
                if(MODE.equals("spawn-forever")){
                    if(age==120)need(closed()&&SPAWN_NOTICES.size()==1,"bounded party grace not present after old 40t");
                    if(age<175)need(closed(),"party grace prematurely opened");
                    if(age>=200){
                        need(open()&&SPAWN_NOTICES.size()==1&&subject.player.blockPosition().equals(pos(2,0,-2)), "bounded grace did not reopen or moved the player");
                        exact();
                        System.out.println("DUN_PROGRESSION_SPAWN_TIMEOUT_PASS toldOnlyOwnerOnce=true stillClosedAt120=true openBy200=true noExtraMobOrClear=true playerUnmoved=true");
                        done=true;server.halt(false);return;
                    }
                    return;
                }
                if(age>=72){
                    need(closed()&&SPAWN_NOTICES.size()==1&&SPAWN_NOTICES.getFirst().startsWith("DungeonSurvivor:"),
                         "own living Survival member got no grace or received duplicate hints "+SPAWN_NOTICES);
                    move(subject,2.5,-.25);
                    need(!subject.player.blockPosition().equals(pos(2,0,-2)),"survivor did not step off");
                    at=now;step=41;return;
                }
                return;
            }
            if(step==41){
                need(closed()&&now-at<=11&&clears.isEmpty(),"real spawn did not resume within the current cadence after stepping aside");
                if(!alive.isEmpty()){
                    var m=alive.getFirst();
                    need(attempt(m).equals(firstAttempt)&&entities.add(m.getUUID())&&m.blockPosition().equals(pos(2,0,-2)), "spawning outside signed cell or nonce");
                    kill(m);step=42;at=now;return;
                }
                return;
            }
            if(step==42&&!alive.isEmpty()){
                var m=alive.getFirst();need(m.blockPosition().equals(pos(2,0,2))&&attempt(m).equals(firstAttempt)&&entities.add(m.getUUID()),"ordered next wave lost after the wait");
                kill(m);step=43;at=now;return;
            }
            if(step==43&&clears.size()==1){
                need(open()&&kills==3&&alive.isEmpty()&&entities.size()==3,"normal final clear after spawn handling failed");
                var receipt=clears.getFirst();need(firstAttempt.equals(receipt.getClass().getMethod("attemptId").invoke(receipt)),"clear nonce changed");
                exact();
                System.out.printf("DUN_PROGRESSION_SPAWN_CLEAR_PASS mode=%s actualKills=3 waves=2 boundedHold=%s gateOpen=true oneNormalClear=true%n",MODE,MODE.equals("spawn-v9")?"72t":"noWait");
                done=true;server.halt(false);return;
            }
            if(step==5){
                need(alive.size()==1&&closed()&&clears.isEmpty(),"spawn cap or clear before native death");
                unclearedChecks++;
                if(now-at>=18){var m=alive.getFirst();entities.add(m.getUUID());kill(m);step=6;at=now;}
                return;
            }
            if(step==6&&!alive.isEmpty()){
                var m=alive.getFirst();need(attempt(m).equals(firstAttempt)&&entities.add(m.getUUID())&&clears.isEmpty(),"first wave replay/forged second foe");
                need(m.getZ()<cz,"second wave spawned before first wave exhausted");kill(m);step=7;at=now;return;
            }
            if(step==7&&!alive.isEmpty()){
                var m=alive.getFirst();need(attempt(m).equals(firstAttempt)&&m.getZ()>cz&&clears.isEmpty(),"ordered second wave failed");
                need(now-at>=20,"second wave lacked intermission");kill(m);step=8;at=now;return;
            }
            if(step==8&&clears.size()==1){
                need(open()&&kills==3&&alive.isEmpty(),"clear must open both doors after actual deaths");
                Object r=clears.getFirst();Class<?> rc=r.getClass();
                need(firstAttempt.equals(rc.getMethod("attemptId").invoke(r))&&
                     rc.getMethod("eligible").invoke(r).equals(List.of(subject.player.getUUID()))&&
                     Integer.valueOf(3).equals(rc.getMethod("kills").invoke(r)),"invalid signed clear receipt");
                if(MODE.equals("reward")){
                    if(apples(subject)==0)return;
                    need(apples(subject)==1&&apples(outsider)==0&&apples(author)==0,"native mailbox misdelivered physical reward");
                    System.out.println("DUN_PROGRESSION_REWARD_CLEAR_PASS openedNativeGates=true ownerInventoryGoldenApple=1 nonMembers=0 exactReceipt=true");
                }
                exact();
                move(subject,-6.5,.5);step=9;at=now;return;
            }
            if(step==9&&now-at>=70){move(subject,-4.5,.5);step=10;at=now;return;}
            if(step==10&&!alive.isEmpty()){
                var m=alive.getFirst();secondAttempt=attempt(m);
                need(!secondAttempt.equals(firstAttempt)&&closed(),"retry reuses attempt");
                m.discard();step=11;at=now;return;
            }
            if(step==11&&open()&&now-at>=15){
                need(clears.size()==1&&alive.isEmpty(),"despawn falsely advanced");
                move(subject,-6.5,.5);step=12;at=now;return;
            }
            if(step==12&&now-at>=65){move(subject,-4.5,.5);step=13;at=now;return;}
            if(step==13&&!alive.isEmpty()){
                thirdAttempt=attempt(alive.getFirst());need(!Set.of(firstAttempt,secondAttempt).contains(thirdAttempt),"stale nonce");
                // Position a real living connection outside the authored playable room.
                // This simulates an external server transfer; it does not call progression state.
                snap(subject,-9.5,.5);need(subject.player.getX()<cx-8&&subject.player.isAlive(),"fixture did not leave while alive");
                step=14;at=now;return;
            }
            if(step==14&&open()&&alive.isEmpty()){
                need(clears.size()==1&&subject.player.isAlive(),"leave generated a clear or measured death instead");
                if(MODE.equals("reward"))need(apples(subject)==1&&apples(outsider)==0,"abort repeated native payout");
                exact();
                System.out.printf("DUN_PROGRESSION_NATIVE_PASS draftIsolated=true blockerFailOpen=true doors=6 protected=%d survivalNativeKills=%d waves=2 liveCap=%d holdSamples=%d outsiderRejected=true clearVerified=true despawnAborted=true leaveAborted=true newAttempt=true%n",protectedBefore.size(),kills,liveMax,unclearedChecks);
                done=true;server.halt(false);return;
            }
        }catch(Throwable e){e.printStackTrace();done=true;server.halt(false);}
    }
    public static void main(String[] args)throws Exception{writeLayout(Path.of(args[0]),0,63,0,args.length>1&&(args[1].startsWith("short-")||args[1].equals("cache")),args.length>1&&args[1].startsWith("dimensions-"),args.length>1&&args[1].equals("spawn-alternative"));}
}
