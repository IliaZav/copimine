package me.copimine.fabric.event;
import java.nio.file.*;
import java.util.*;
import me.copimine.fabric.RiftMobs.*;
import me.copimine.fabric.items.EventItems;
import me.copimine.fabric.platform.TabStatusWire;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Entity;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.InteractionHand;
import me.copimine.endevent.domain.EventPhase;

public final class CmEndTrial115 implements DedicatedServerModInitializer {
 final boolean kilnProbe=Boolean.getBoolean("copimine.test.kilnProbe");
 int jet,plate;
 final Map<UUID,Long> poolHits=new HashMap<>(),plateHits=new HashMap<>();
 final Set<String> musicTracks=new LinkedHashSet<>();
 int tabPackets;
 TabStatusWire.TabStatus lastTab;

 void sniffR106(PersonalWaveReviewServer.Peer peer){
    if(peer==null||peer.c==null)return;
    for(Object msg:peer.c.outboundMessages()){
       if(msg instanceof ClientboundCustomPayloadPacket cp){
          if(cp.payload() instanceof EventMusicWire.MusicFrame mf && mf.playing() && !mf.soundPath().isBlank()){
             if(musicTracks.add(mf.soundPath())){
                System.out.println("R106_MUSIC_RX track="+mf.soundPath()+" gen="+mf.generation()+" vol="+mf.volume());
             }
          }else if(cp.payload() instanceof TabStatusWire.TabStatus ts){
             tabPackets++;
             lastTab=ts;
          }
       }
    }
 }

 void kilnContact(ServerPlayer player,int index){
    if(index>=4)return;
    int side=index/2;
    var moving=ForgeChains.plates[side];
    boolean lava=index%2==0;
    var ring=ForgeChains.splashRing[side];
    var target=lava?(ring==null?null:ring.position()):(moving==null?null:moving.finish);
    var hits= lava ? ForgeChains.jetHit : ForgeChains.plateHit;
    var observed=lava?poolHits:plateHits;
    var id=player.getUUID();
    var stamp=hits.get(id);
    if(stamp!=null&&!stamp.equals(observed.get(id))){
       if(lava&&target!=null&&Math.hypot(player.getX()-target.x,player.getZ()-target.z)<=2.9&&Math.abs(player.getY()-target.y)<=1.2)jet++;
       if(!lava)plate++;
       observed.put(id,stamp);
    }
    if(target==null||!Double.isFinite(target.lengthSqr())||target.distanceToSqr(new Vec3(2048.5,72,2048.5))>34*34)return;
    var seat=new Vec3(target.x,72,target.z);
    if(player.level().noBlockCollision(player,player.getBoundingBox().move(seat.subtract(player.position()))))
        player.connection.teleport(seat.x,seat.y,seat.z,0,0);
 }
 int vaultTicks;final int[] activeTicks=new int[4];
 static Object field(Object v,String name)throws Exception{
  var f=(v instanceof Class<?> c?c:v.getClass()).getDeclaredField(name);f.setAccessible(true);return f.get(v instanceof Class<?>?null:v);
 }
 static void check(boolean b,String t){if(!b)throw new AssertionError(t);}
 final PersonalWaveReviewServer f=new PersonalWaveReviewServer();
 PersonalWaveReviewServer.Peer signedPeer(MinecraftServer server,String name,Vec3 pos)throws Exception {
  var profile=new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)),name);
  var cookie=net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false);
  var p=new ServerPlayer(server,f.w,profile,cookie.clientInformation());
  var conn=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
  var c=new io.netty.channel.embedded.EmbeddedChannel(conn);
  var address=net.minecraft.network.Connection.class.getDeclaredField("address");address.setAccessible(true);address.set(conn,new java.net.InetSocketAddress("127.0.0.1",45000+p.getId()%1000));
  var peer=new PersonalWaveReviewServer.Peer(p,c);server.getPlayerList().placeNewPlayer(conn,p,cookie);
  p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);me.copimine.fabric.anticheat.FixturePeer.join(p,c);
  p.connection.teleport(pos.x,pos.y,pos.z,0,0);f.peers.add(peer);return peer;
 }
 PersonalWaveReviewServer.Peer q;
 final List<PersonalWaveReviewServer.Peer> group=new ArrayList<>();
 int maxForge=0, fourth=-1, unlocked=-1;int stage=0,from=0;boolean done;
 void geometry(ServerLevel w,RiftService r)throws Exception{
  var dir=r.dir().resolve("arena-phase-bridge");
  var plan=ArenaPhaseBridge.load(dir,r.arena());
  for(int x=122;x<=132;x++)for(int z=123;z<=132;z++)w.getChunk(x,z);
  for(int x=1944;x<2048;x++)for(int y=72;y<=73;y++){
   var pos=new BlockPos(x,y,2048);
   check(w.getBlockState(pos).getCollisionShape(w,pos).isEmpty()&&w.getBlockState(new BlockPos(x,71,2048)).isFaceSturdy(w,new BlockPos(x,71,2048),Direction.UP),"blocked passage "+pos);
  }
  for(var cell:plan.cells())check(w.getBlockState(cell.pos()).equals(cell.before()),"noncanonical bridge");
  System.out.println("R105_PREBATTLE loaded cells="+plan.cells().size());
 }
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 final Set<Integer> visited=new TreeSet<>();
 int last;
 void wave(ServerLevel w,RiftService r,int t){
  var all=new ArrayList<>(group);all.addFirst(q);
  var area=new AABB(2010,64,2010,2086,112,2086);
  var mobs=w.getEntitiesOfClass(Entity.class,area,x->x.isAlive()&&
   (x instanceof Carrier||x instanceof Riftling||x instanceof PortalGiant||x instanceof Obelisk||x instanceof Echo||x instanceof Tower||x instanceof Ram||x instanceof Seal));
  var seals=w.getEntitiesOfClass(Seal.class,area,Seal::isAlive);
  var drops=w.getEntitiesOfClass(ItemEntity.class,area,x->x.getItem().is(EventItems.CHARGE));
  if(visited.add(r.wave())||t%200==0)System.out.println("R105_WAVE t="+t+" "+r.statusLine()+" live="+mobs.stream().map(x->x.getClass().getSimpleName()).toList()+" drops="+drops.size());
  if(last!=r.wave()){last=r.wave();System.out.println("R105_WAVE_START "+last+" radius="+r.arena().radius());}
  for(int i=0;i<all.size();i++){
   var p=all.get(i).p;check(p.isAlive(),"wave casualty");
   p.setHealth(p.getMaxHealth());p.getFoodData().setFoodLevel(20);
   if(!seals.isEmpty()){
    var a=seals.get(i%seals.size());if(p.distanceTo(a)>2.5)p.connection.teleport(a.getX()+.6,72,a.getZ(),0,0);
    continue;
   }
   if(r.wave()==1){
    int slot=-1;
    for(int k=0;k<9;k++)if(p.getInventory().getItem(k).is(EventItems.CHARGE))slot=k;
    if(slot>=0&&slot<9){
     if(!p.isUsingItem()){
      p.connection.teleport(2049.5,72,2048.5,0,0);p.getInventory().setSelectedSlot(slot);
      if(r.beginChargeDelivery(p,InteractionHand.MAIN_HAND)==1)p.startUsingItem(InteractionHand.MAIN_HAND);
     }
     continue;
    }
    if(!drops.isEmpty()&&i==0){var a=drops.getFirst();p.connection.teleport(a.getX(),a.getY(),a.getZ(),0,0);a.playerTouch(p);continue;}
   }
   if(r.wave()==2){
    var own=mobs.stream().filter(x->x instanceof Riftling && p.getUUID().equals(WaveTwoPersonal.ownerId(x))).toList();
    if(!own.isEmpty()&&t%7==0){
      var a=own.get((i+t/7)%own.size());
      p.connection.teleport(a.getX()+1.3,Math.max(72,a.getY()),a.getZ(),0,0);
      a.hurtServer(w,w.damageSources().playerAttack(p),45f);
    }
    continue;
   }
   if(r.wave()==3){
    var portal=r.state().waveThreePortal;
    if(portal!=null&&!portal.captured()&&portal.x()>2000){
     if(i==0&&t%400==0)System.out.println("W3_BOT page="+r.state().cooldowns.getOrDefault("seal.w3.tides.page."+portal.index(),0L)+" issued="+portal.normalIssued()+" mask="+portal.normalLiveMask()+" giant="+portal.giantState());
     if(i<2||mobs.isEmpty()){
     double a=Math.toRadians(portal.yaw())+i*Math.PI/3;
     double dist=i<2?1.85:5.5;
     var position=new Vec3(portal.x()+Math.cos(a)*dist,portal.y(),portal.z()+Math.sin(a)*dist);
     if(p.position().distanceToSqr(position)>.12)p.connection.teleport(position.x,position.y,position.z,0,0);
     p.setOnGround(true);continue;
     }
    }
   }
   if(r.wave()==4){
    var orb=w.getEntitiesOfClass(ObeliskBall.class,area,b->b.isAlive()&&b.obeliskShot()&&!b.reflected).stream()
       .min(Comparator.comparingDouble(b->b.distanceToSqr(p))).orElse(null);
    if(orb!=null){
     p.connection.teleport(orb.getX(),Math.max(72,orb.getY()-1.5),orb.getZ()+1,0,0);
     p.connection.handleAttack(new net.minecraft.network.protocol.game.ServerboundAttackPacket(orb.getId()));
    }else if(t%12==0)p.connection.teleport(2048.5+2*Math.cos(i),72,2048.5+2*Math.sin(i),0,0);
    continue;
   }
   if(r.wave()==6){
    var ram=w.getEntitiesOfClass(Ram.class,area,Ram::isAlive).stream().findFirst().orElse(null);
    var tower=w.getEntitiesOfClass(Tower.class,area,x->x.isAlive()&&x.form()!=7&&!x.collapsing()).stream().findFirst().orElse(null);
    if(ram!=null&&ram.armour()>0&&tower!=null){
     var aim=tower.position().subtract(ram.position()).multiply(1,0,1).normalize();
     var dest=tower.position().add(aim.scale(tower.form()==5?8.7:7.3));
     if(dest.distanceToSqr(new Vec3(2048.5,72,2048.5))<32*32&&p.position().distanceToSqr(dest)>1)
        p.connection.teleport(dest.x,72,dest.z,0,0);
     if(t%6==0)for(var x:mobs)if(x instanceof Riftling&&x.distanceTo(p)<3)x.hurtServer(w,w.damageSources().playerAttack(p),45f);
     continue;
    }
   }
   if(r.wave()==7){
    var echo=EchoNative.armed(r,p.getUUID());
    if(!r.waveSevenReady(p)&&t%20==0){
      p.connection.teleport(2048.5+5*Math.sin(i),72,2048.5+5*Math.cos(i),0,0);
      continue;
    }
    if(echo!=null&&echo.isAlive()&&t%10==0){
     var dest=echo.position().add(new Vec3(2048.5-echo.getX(),0,2048.5-echo.getZ()).normalize().scale(1.9));
     p.connection.teleport(dest.x,dest.y,dest.z,0,0);
     p.getInventory().setSelectedSlot(0);
     if(t%20==0)echo.hurtServer(w,w.damageSources().playerAttack(p),45f);
     else p.connection.handleAttack(new net.minecraft.network.protocol.game.ServerboundAttackPacket(echo.getId()));
     if(t%400==0)System.out.println("R105_DUEL owner="+i+" target="+echo.getClass().getSimpleName()+" hp="+echo.getHealth()+" ready="+r.waveSevenReady(p));
    }
    continue;
   }
   if(mobs.isEmpty()||t%6!=0)continue;
   var a=mobs.get((i+t/24)%mobs.size());double angle=i*.628;
   p.connection.teleport(a.getX()+Math.cos(angle)*1.6,Math.max(72,a.getY()),a.getZ()+Math.sin(angle)*1.6,0,0);
   p.getInventory().setSelectedSlot(0);
   a.hurtServer(w,w.damageSources().playerAttack(p),45f);
  }
 }
 static List<net.minecraft.resources.Identifier> registeredChannels(){
  return List.of(
   ArenaFrame.ID.id(),
   me.copimine.fabric.Protocol.State.ID.id(),
   me.copimine.fabric.Protocol.Fx.ID.id(),
   me.copimine.fabric.WaveThreePortalFrame.ID.id(),
   me.copimine.fabric.WaveFourFrame.ID.id(),
   me.copimine.fabric.EliteAbilityFrame.ID.id(),
   me.copimine.fabric.SealSceneFractureFrame.ID.id(),
   me.copimine.fabric.Protocol.Shock.ID.id(),
   me.copimine.fabric.SealSceneFrame.ID.id(),
   me.copimine.fabric.SealVictoryFrame.ID.id(),
   me.copimine.fabric.SealTentacleStrikeFrame.TYPE.id(),
   me.copimine.ivabyss.VaultFrame.ID.id(),
   me.copimine.ivabyss.AbyssFrame.ID.id(),
   me.copimine.fabric.OverloadSceneFrame.ID.id(),
   me.copimine.fabric.InfernoFrame.ID.id(),
   me.copimine.fabric.GuardianGeyserFrame.TYPE.id(),
   me.copimine.fabric.HealSeverWire.Frame.TYPE.id(),
   EventMusicWire.MusicFrame.ID.id(),
   TabStatusWire.TabStatus.ID.id(),
    me.copimine.fabric.WaveFiveFogFrame.ID.id(),
    me.copimine.fabric.WaveSevenCastFrame.ID.id(),
    me.copimine.fabric.WaveTwoFrame.ID.id(),
    me.copimine.fabric.wave2vision.ChorusFrame.ID.id(),
    me.copimine.fabric.wave2vision.PerceptionFrame.ID.id(),
    me.copimine.fabric.wave2vision.GhostFrame.ID.id(),
    me.copimine.fabric.wave2vision.CouncilFrame.ID.id(),
    me.copimine.fabric.wave2vision.VisionFrame.ID.id(),
    me.copimine.fabric.WaveTwoRuptureFrame.ID.id()
  );
 }
 boolean rune118(){return "1".equals(System.getenv("CMEND_RUNES_118"));}
 List<Seal> initialAt(ServerLevel w,BlockPos q){return w.getEntitiesOfClass(Seal.class,new AABB(q).inflate(.12),e->e.entityTags().contains("copimine.cmend.initial_rune")&&e.distanceToSqr(q.getX()+.5,q.getY(),q.getZ()+.5)<.0001);}
 void checkedRunes(ServerLevel w,boolean occupied){
  for(var q:DungeonRiftEntry.plan.seals()){
   check(w.getBlockState(q).isAir()&&w.getBlockState(q.below()).isFaceSturdy(w,q.below(),net.minecraft.core.Direction.UP),"rune changed floor/physical plate");
   var es=initialAt(w,q);check(es.size()==1&&es.getFirst().maxHp()==1&&!es.getFirst().isPickable()&&!es.getFirst().isPushable(),"marker count/physical entity at "+q+" count="+es.size()+" loaded="+w.hasChunkAt(q)+" max="+(es.isEmpty()?-1:es.getFirst().maxHp()));
   if(!occupied)check(es.getFirst().hp()==0,"unoccupied rune lit");
  }
 }
 void tick(MinecraftServer s){
  if(done||s.getTickCount()<25)return;
  try{
   var w=s.overworld();var r=RiftService.get();int t=s.getTickCount();
   check("127.0.0.1".equals(s.getLocalIp())&&Files.exists(Path.of("loopback-fixture.marker")),"lab only");
   check(t<73000,"timeout "+stage+" "+r.statusLine()+" hall="+HallRun.hall+" stage="+(q==null?-1:HallRun.stage(q.p)));
   if(stage==0&&rune118()&&"2".equals(System.getenv("CMEND_RUNE_COLD_BOOT"))){
    check(r.phase()==EventPhase.COLLECTING&&CmEndCommands.planned(1)==10,"cold core not collecting");
    var core=r.arena().core();
    f.w=w;q=signedPeer(s,"ColdRuneAdmin",new Vec3(core.getX()+.5,core.getY(),core.getZ()+2.5));
    s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"op ColdRuneAdmin");
    for(var pos:DungeonRiftEntry.plan.seals()){w.setChunkForced(pos.getX()>>4,pos.getZ()>>4,true);w.getChunkAt(pos);} stage=11;from=t;return;
   }
   if(stage==11){
    f.drain(q);q.p.doTick(); if(t-from<100)return;
    checkedRunes(w,false);
    var old=List.copyOf(DungeonRiftEntry.plan.seals());var core=r.arena().core();
    s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack(),"cmend core delete");
    check(!r.active(),"delete left fight active");
    for(var pos:old){check(initialAt(w,pos).isEmpty()&&w.getBlockState(pos).isAir(),"delete left rune");}
    check(!w.getBlockState(core).is(Blocks.LODESTONE),"delete left core");
    System.out.println("R118_COLD_RESTORE_DELETE PASS markers=unique noPlate=true noForeignWrite=true");
    done=true;s.halt(false);return;
   }
   if(stage==10){
    if(t-from<35)return;
    checkedRunes(w,false);
    System.out.println("R118_COLD_SAVE PASS all rune cells air, floor intact");
    done=true;s.halt(false);return;
   }
   if(stage==0){
    check(HallRun.enabled&&DungeonRiftEntry.mapped(w),"route not loaded");
    geometry(w,r);
    f.w=w;q=signedPeer(s,"RouteTester108",new Vec3(2048.5,72,2050.5));f.kit(q.p);
    q.p.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(new net.fabricmc.fabric.impl.networking.RegistrationPayload(net.fabricmc.fabric.impl.networking.RegistrationPayload.REGISTER,registeredChannels())));
    var core=r.arena().core();int fixedRadius=r.arena().radius();
    q.p.connection.teleport(core.getX()+.5,core.getY(),core.getZ()+2.5,180,31);
    q.p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,Vec3.atCenterOf(core));
    s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack(),"cmend core set 10");
    check(!Files.exists(r.dir().resolve("cmend-core.properties")),"ordinary player configured core");
    s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"op RouteTester108");
    q.p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,Vec3.atCenterOf(core));
    s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack(),"cmend core set 10");
    check(Files.isRegularFile(r.dir().resolve("cmend-core.properties")),"core set did not persist");
    check(r.phase()==EventPhase.COLLECTING && !r.active() && r.arena().radius()==fixedRadius && r.arena().core().equals(core),"core creation state or arena size");
    check(CmEndCommands.planned(1)==10,"requested player scale");System.out.println("CMEND_CORE_SET PASS collecting=true fixedRadius="+fixedRadius+" planned=10");
    if(rune118()&&"1".equals(System.getenv("CMEND_RUNE_COLD_BOOT"))){stage=10;from=t;return;}
    q.p.connection.teleport(1945.5,72,2023.5,0,0);
    for(int j=1;j<10;j++){
      var extra=signedPeer(s,"CmTrial108_"+j,new Vec3(1945.5,72,2023.5));f.kit(extra.p);
      extra.p.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(new net.fabricmc.fabric.impl.networking.RegistrationPayload(net.fabricmc.fabric.impl.networking.RegistrationPayload.REGISTER,registeredChannels())));
      group.add(extra);
    }
    stage=1;
    s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 90");
    return;
   }
   if(r.phase()==EventPhase.RECOVERY_REQUIRED && q!=null){for(Object obj:q.c.outboundMessages())if(obj instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket cp)System.out.println("CMEND_RECOVERY_MESSAGE "+cp.content().getString());}
   sniffR106(q);
   f.drain(q);q.p.doTick();var p=q.p;check(p.isAlive(),"tester died");
    if(stage<5)for(var bot:group){f.drain(bot);bot.p.doTick();check(bot.p.isAlive(),"participant died in dungeon");bot.p.setHealth(bot.p.getMaxHealth());bot.p.getFoodData().setFoodLevel(20);}
    var participants=new ArrayList<>(group);participants.addFirst(q);
   if(stage<5&&t%200==0)System.out.println("R105_STAGE "+stage+" pos="+p.position()+" hall="+HallRun.hall+" route="+HallRun.stage(p)+" state="+r.phase()+" before="+DungeonRiftEntry.before()+" eligible="+DungeonRiftEntry.eligible(p)+" time="+w.getGameTime());
   if(stage<5&&t>1800)throw new AssertionError("admission stalled "+stage);
   if(stage==1||stage==2){
    for(var mob:List.copyOf(HallRun.sentries))if(mob.isAlive())mob.hurtServer(w,w.damageSources().playerAttack(p),100);
    if(stage==1&&participants.stream().allMatch(bot->HallRun.stage(bot.p)==1)){stage=2;for(var bot:participants)bot.p.connection.teleport(1945.5,72,2074.5,0,0);}
    if(stage==2&&participants.stream().allMatch(bot->HallRun.stage(bot.p)==2)){
      check(participants.stream().allMatch(bot->HallRun.hasShard(bot.p)),"missing earned personal shard");
      stage=3;from=t;for(var bot:participants)bot.p.connection.teleport(2047.5,72,2048.5,0,0);
    }
    return;
   }
   if(stage==3&&t-from>30){
      var a=DungeonRiftEntry.plan.altar();
      var cores=w.getEntitiesOfClass(Core.class,new AABB(a).inflate(3),c->c.entityTags().contains("copimine.cmend.idle_core"));
      check(cores.size()==1,"missing/duplicate collecting model "+cores.size());
      if(rune118()){
       checkedRunes(w,false);
       var pos=DungeonRiftEntry.plan.seals().getFirst();
       w.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
       check(!DungeonRiftEntry.marked(w)&&w.getBlockState(pos).is(Blocks.STONE),"foreign cell overwritten");
       w.removeBlock(pos,false);
       check(DungeonRiftEntry.marked(w),"marker could not recover");
       checkedRunes(w,false);
       System.out.println("R118_DECALS PASS signed cells only, air not plate, foreign obstruction preserved");
      }
      int j=0;
      for(var bot:participants){
       var actor=bot.p;int slot=-1;
       for(int k=0;k<9;k++)if(HallRun.own(actor,actor.getInventory().getItem(k)))slot=k;
       check(slot>=0,"shard slot");actor.getInventory().setSelectedSlot(slot);
       var use=cores.getFirst().interact(actor,InteractionHand.MAIN_HAND,new Vec3(0,0.5,0));
       check(HallRun.stage(actor)==3&&!HallRun.hasShard(actor),"pledge from model "+use);
       var seal=DungeonRiftEntry.plan.seals().get(j++%DungeonRiftEntry.plan.seals().size());
       actor.connection.teleport(seal.getX()+.5,seal.getY(),seal.getZ()+.5,0,0);
      }
      System.out.println("CMEND_ACTUAL_PLEDGE PASS earned=10 consumed=10 distinct participants");
      stage=4;from=t;return;
   }
   if(stage==4&&t-from==85){check(DungeonRiftEntry.charge>0,"not charging");p.connection.teleport(2056.5,72,2048.5,0,0);
    if(rune118()){
      var pos=DungeonRiftEntry.plan.seals().getFirst();
      check(initialAt(w,pos).getFirst().hp()==1,"occupied rune not lit");
      int idx=0;for(var bot:participants){if(idx++%DungeonRiftEntry.plan.seals().size()==0)bot.p.connection.teleport(2056.5,72,2048.5,0,0);}
    }
   }
   if(stage==4&&t-from==100){check(DungeonRiftEntry.charge==0&&!r.active(),"not reset");var seal=DungeonRiftEntry.plan.seals().getFirst();p.connection.teleport(seal.getX()+.5,seal.getY(),seal.getZ()+.5,0,0);
    if(rune118()){
     check(initialAt(w,seal).getFirst().hp()==0,"departed rune still lit");
     int idx=0;for(var bot:participants){if(idx++%DungeonRiftEntry.plan.seals().size()==0)bot.p.connection.teleport(seal.getX()+.5,seal.getY(),seal.getZ()+.5,0,0);}
     System.out.println("R118_RUNE_OCCUPANCY PASS lit when standing, off after exit, shared hold reset");
    }
   }
   if(stage==4&&r.active()){
    check(t-from>=300&&participants.stream().allMatch(bot->HallRun.stage(bot.p)==4)&&r.state().official && r.state().roster.size()==10,"ritual bypass or fake roster");
    stage=5;from=t;System.out.println("MAP_NATIVE RITUAL holds=200 reset=true "+r.statusLine());
    if(rune118()){for(var pos:DungeonRiftEntry.plan.seals())check(initialAt(w,pos).isEmpty(),"initial rune survived wave start");System.out.println("R118_RUNE_CLEANUP PASS");}
   }
   if(stage==5&&t-from>75){
    check(r.phase()!=EventPhase.RECOVERY_REQUIRED&&r.wave()==1,"wave not started "+r.statusLine());
    check(r.state().roster.equals(participants.stream().map(bot->bot.p.getUUID()).collect(java.util.stream.Collectors.toSet())),"admitted roster differs from players that pledged");
    System.out.println("CMEND_NATURAL_W1 PASS halls=2 admission=10 wave=1 official=true no admin start");
    if("1".equals(System.getenv("CMEND_TEST_ONLY_W1"))){done=true;s.halt(false);return;}
    stage=8;from=t;
    s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 260");
   }
   if(stage==8){
    check(r.phase()!=EventPhase.RECOVERY_REQUIRED,"wave recovery "+r.statusLine());
    check(r.wave()>0,"event aborted during wave trial");
    if(r.wave()<=7&&r.bossMob()==null){
     for(var bot:group){f.drain(bot);bot.p.doTick();}
     wave(w,r,t);return;
    }
    check(visited.size()==7,"missed wave "+visited);
    System.out.println("R105_WAVES PASS "+visited);stage=6;from=t;
   }
   if(stage==6){
    check(r.phase()!=EventPhase.RECOVERY_REQUIRED,"unexpected recovery "+r.statusLine());
    var actor=r.bossMob();
    int index=0;
    for(var extra:group){
     var x=extra.p;f.drain(extra);x.doTick();check(x.isAlive(),"lost actor");x.setHealth(x.getMaxHealth());x.getFoodData().setFoodLevel(20);
     if(actor!=null&&actor.phase()==2){
      kilnContact(x,index);
      if(index>=4&&index<6&&actor.cast()>=9&&actor.cast()<=11){
       var links=ForgeChains.cords[index-4].nodes;
       if(links.size()>2){
        var node=links.get(links.size()*3/4);
        var foot=new Vec3(node.x,72,node.z);
        if(foot.distanceToSqr(new Vec3(2048.5,72,2048.5))<33*33
            &&x.level().noBlockCollision(x,x.getBoundingBox().move(foot.subtract(x.position()))))
          x.connection.teleport(foot.x,foot.y,foot.z,0,0);
       }
      }
     }
     if(actor!=null&&actor.phase()==3&&r.bossVulnerable(actor)&&vaultTicks<1800){
      var lc=RaidHands.controller();
      var list=RaidHands.groups.get(lc);
      var arm=list==null?null:list.stream().filter(a->a.target.equals(x.getUUID())).findFirst().orElse(null);
      if(arm!=null&&arm.held){x.move(net.minecraft.world.entity.MoverType.SELF,x.getDeltaMovement());}
      else if(arm==null&&t%15==0){
       double angle=index*.6981317;
       double d=index==0?3.5:9+index;
       var dest=actor.position().add(d*Math.cos(angle),0,d*Math.sin(angle));
       double floor=r.bossHazardFloor(dest.x,dest.z,72);
       if(Double.isFinite(floor)&&r.bossArena().distanceSqr(dest.x,dest.z)<48*48)
          x.connection.teleport(dest.x,floor,dest.z,0,0);
      }
     }
     index++;
    }
    if(actor!=null&&actor.phase()==3&&r.bossVulnerable(actor))vaultTicks++;
    p.setHealth(p.getMaxHealth());p.getFoodData().setFoodLevel(20);
    if(t%250==0)System.out.println("MAP_NATIVE BOSS tick="+t+" phase="+r.phase()+" radius="+r.bossArena().radius()+" player="+p.position()+" actor="+(r.bossMob()==null?"none":r.bossMob().phase()+"/"+r.bossMob().cast()+"/"+r.bossMob().getHealth()+"/"+r.bossMob().position()));
    if(r.phase()==EventPhase.UNLOCKED){
     if(unlocked<0){unlocked=t;p.connection.teleport(2112.5,72,2048.5,0,0);}
     if(t-unlocked<60)return;
     check(FinalRoomPortal.complete&&fourth>0&&me.copimine.fabric.world.WorldModule.endOpen(),"physical victory portal failed");
     check(VictoryGateRuntime.nativeOpened==35,"gate count "+VictoryGateRuntime.nativeOpened);
     for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)check(w.getBlockState(FinalRoomPortal.center.offset(x,0,z)).is(Blocks.END_PORTAL),"bad portal");
     System.out.println("R106_MUSIC_TRACKS count="+musicTracks.size()+" tracks="+musicTracks);
     System.out.println("R106_TAB_TELEMETRY count="+tabPackets+" last="+(lastTab==null?"null":lastTab.onlinePlayers()+"/"+lastTab.onlineAdmins()+"/tps="+lastTab.tps()+"/mspt="+lastTab.mspt()));
     System.out.println("MAP_NATIVE VICTORY PASS portal=9 gates=35 official="+r.state().official+" radius="+r.bossArena().radius());
     stage=7;from=t;
     p.connection.teleport(2116.5,72.05,2048.5,0,0);
     return;
    }
    var g=r.bossMob();if(g==null)return;
    if(g.phase()==3&&fourth<0){
     fourth=t;
     System.out.println("R105_KILN_CONTACT jet="+jet+" plate="+plate);
     if(kilnProbe){
      check(jet>0&&plate>0,"missing direct kiln hits");
      System.out.println("BOSS_III_NATIVE PASS jet="+jet+" plate="+plate);
      done=true;s.halt(false);return;
     }
    }
    if(g.phase()==3){
     var scene=(SealSceneDirector)field(r,"sealScene");
     if(scene.running()&&scene.age()>=443&&scene.age()<448){
      var proofs=(Map<?,?>)field(RoundStageHooks.class,"PROOFS");
      var stageInfo=proofs.get(field(r,"presentation"));
      var decor=(me.copimine.fabric.SealSceneFractureFrame)field(stageInfo,"decor");
      var frame=scene.frame();
      var land=new Vec3(frame.landX(),frame.landY(),frame.landZ());
      System.out.println("MAP_PROOF age="+scene.age()+" stale="+(w.getGameTime()-decor.tick())+" land="+land+" valid="+((java.lang.reflect.Method)field(RoundStageHooks.class,"LANDABLE")).invoke(null,w,g,land));
      for(var spot:decor.anchors()){
       var at=new BlockPos(spot.x(),spot.y(),spot.z());
       var supported=((java.lang.reflect.Method)field(RoundStageHooks.class,"SUPPORTED")).invoke(null,w,at.above(),g);
       if(!at.equals(supported))System.out.println("MAP_ANCHOR_BAD "+at+" world="+w.getBlockState(at)+" found="+supported);
      }
     }
    }
    if(!r.bossVulnerable(g))return;
    if(++activeTicks[g.phase()]< (g.phase()==2?3600:1200))return;
    if(g.phase()==3&&vaultTicks<1800){
     check(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,ArenaFrame.ID),"vault payload missing");
     return;
    }
    if(g.phase()==3&&t-fourth<1100)return;
    p.getInventory().setSelectedSlot(0);
    if(t%12==0){
     var aim=g.position().add(new Vec3(2048.5-g.getX(),0,2048.5-g.getZ()).normalize().scale(2.2));
     if(!w.noBlockCollision(p,p.getBoundingBox().move(aim.subtract(p.position()))))aim=g.position().add(-2.2,0,0);
     if(w.noBlockCollision(p,p.getBoundingBox().move(aim.subtract(p.position()))))p.connection.teleport(aim.x,aim.y,aim.z,90,0);
    }
    if(t%12==0&&p.distanceTo(g)<4.0)g.hurtServer(w,w.damageSources().playerAttack(p),65f);
   }
   if(stage==7){
    if(p.level()!=w){System.out.println("MAP_NATIVE CROSS "+p.level().dimension().identifier());done=true;s.halt(false);}
    else check(t-from<240,"no end traversal");
   }
  }catch(Throwable e){e.printStackTrace();System.out.println("MAP_NATIVE FAIL "+e);done=true;s.halt(false);}
 }
}
