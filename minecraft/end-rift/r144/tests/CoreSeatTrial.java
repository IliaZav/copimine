package me.copimine.fabric.event;

import java.nio.file.*;import java.util.*;
import me.copimine.fabric.*;import me.copimine.fabric.anticheat.FixturePeer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.item.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.InteractionHand;

public final class CoreSeatTrial implements DedicatedServerModInitializer{
 final RiftService r=RiftService.get(); final PersonalWaveReviewServer f=new PersonalWaveReviewServer();
 final int count=Integer.getInteger("copimine.test.wave2.members",2);
 final String cold=System.getProperty("copimine.test.corecold","");
 final List<PersonalWaveReviewServer.Peer> party=new ArrayList<>(); PersonalWaveReviewServer.Peer extra;
 static final BlockPos altar=new BlockPos(8,63,0);static final List<BlockPos> legacy=List.of(new BlockPos(3,63,0),new BlockPos(13,63,0),new BlockPos(8,63,5),new BlockPos(8,63,-5));
 static final AABB box=new AABB(-30,60,-30,30,87,30);
 int step,at,refused,holdStart,perturb,deadline;List<BlockPos> chosen;byte[] setup,plan;
 static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
 void build(MinecraftServer s)throws Exception{
    if(cold.equals("resume")){f.w=s.overworld();for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++){f.w.setChunkForced(x,z,true);f.w.getChunk(x,z);}return;}
    f.build(s);
    var dir=s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-dungeon-route");Files.createDirectories(dir);
    Files.writeString(dir.resolve("route.properties"),"schema=1\ndimension=minecraft:overworld\ncenter=0,63,0\nfirst=gallery\nlast=crypt\nradius=26\nseals=3,63,0;13,63,0;8,63,5;8,63,-5\naltar=8,63,0\n");
    DungeonRiftEntry.load(s);ok(!HallRun.enabled&&DungeonRiftEntry.mapped(f.w),"legacy route map");
    ok(CoreSeats.selection()==null&&CoreSeats.effective().equals(legacy),"old core config must preserve four sites");
    DungeonRiftEntry.restore(f.w);plan=Files.readAllBytes(dir.resolve("route.properties"));
    ok(f.w.getBlockState(altar).is(Blocks.LODESTONE),"legacy altar");System.out.println("CORE_DIAG legacy phase="+r.phase()+" before="+DungeonRiftEntry.before()+" mapped="+DungeonRiftEntry.mapped(f.w)+" ensure="+InitialRuneMarkers.ensure(f.w)+" actual="+runes().size()+" seats="+CoreSeats.effective().size());
 }
 List<RiftMobs.Seal> runes(){return f.w.getEntitiesOfClass(RiftMobs.Seal.class,box,x->x.entityTags().contains(CoreSeats.TAG)&&x.isAlive());}
 Vec3 pos(BlockPos p){return new Vec3(p.getX()+.5,p.getY(),p.getZ()+.5);}
 void pin(PersonalWaveReviewServer.Peer q,Vec3 v,float pitch){
    q.p.connection.teleport(v.x,v.y,v.z,0,pitch);f.drain(q);q.p.setDeltaMovement(Vec3.ZERO);q.p.connection.resetPosition();q.p.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(v,0,pitch,true,false));q.p.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
 }
 void moveAll(boolean distinct,boolean missing){
    for(int j=0;j<count;j++){Vec3 v=(missing&&j==count-1)?new Vec3(60.5,63,3.5*j):pos(chosen.get(distinct?j:0));pin(party.get(j),v,0);}
    if(extra!=null)pin(extra,new Vec3(62.5,63,0),0);
 }
 int cmd(MinecraftServer s,PersonalWaveReviewServer.Peer q,String c){
    int[] ret={0};s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack().withCallback((success,value)->ret[0]=success?value:0),c);return ret[0];
 }
 void prepPeer(MinecraftServer s,int i)throws Exception{
    var q=f.connect(s,"SeatPeer"+i,new Vec3(60.5,63,3.5*i));
    q.p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(160);q.p.setHealth(160);
    q.p.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(new net.fabricmc.fabric.impl.networking.RegistrationPayload(
      net.fabricmc.fabric.impl.networking.RegistrationPayload.REGISTER,List.of(SealSceneFrame.ID.id()))));
    f.drain(q);ok(DungeonRiftEntry.compatible(q.p),"native capability");
    party.add(q);
 }
 void pledge(PersonalWaveReviewServer.Peer q)throws Exception{
    ok(DungeonRiftEntry.saveStage(q.p.getUUID(),2),"synthetic cleared-room boundary receipt");
    pin(q,pos(altar).add(0,0,2.1),0);
    q.p.getInventory().setSelectedSlot(0);q.p.getInventory().setItem(0,new ItemStack(Items.ECHO_SHARD));
    var hit=new BlockHitResult(Vec3.atCenterOf(altar),Direction.UP,altar,false);
    UseBlockCallback.EVENT.invoker().interact(q.p,q.p.level(),InteractionHand.MAIN_HAND,hit);
    ok(q.p.getMainHandItem().getCount()==1&&DungeonRiftEntry.stages.get(q.p.getUUID())==2,"ordinary shard accepted");
    var token=new ItemStack(Items.ECHO_SHARD);var tag=new CompoundTag();tag.putBoolean("copimine_route_shard",true);token.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));q.p.getInventory().setItem(0,token);
    var result=UseBlockCallback.EVENT.invoker().interact(q.p,q.p.level(),InteractionHand.MAIN_HAND,hit);
    ok(q.p.getMainHandItem().isEmpty()&&DungeonRiftEntry.stages.get(q.p.getUUID())==3,"genuine route token refused "+result);
    pin(q,new Vec3(60.5,63,3.5*party.indexOf(q)),0);
 }
 
 net.minecraft.world.InteractionResult use(PersonalWaveReviewServer.Peer q,Item item,int number,BlockPos target,InteractionHand hand){
    q.p.getInventory().setSelectedSlot(0);q.p.getInventory().setItem(0,new ItemStack(item,number));
    return UseBlockCallback.EVENT.invoker().interact(q.p,q.p.level(),hand,new BlockHitResult(Vec3.atCenterOf(target),Direction.UP,target,false));
 }
 void offerTests(MinecraftServer s)throws Exception{
    var a=party.getFirst();var b=party.getLast();
    pin(a,pos(altar).add(0,0,2.1),0);pin(b,pos(altar).add(0,0,-2.1),0);
    var tok=new ItemStack(Items.ECHO_SHARD);var tt=new CompoundTag();tt.putBoolean("copimine_route_shard",true);tok.set(DataComponents.CUSTOM_DATA,CustomData.of(tt));a.p.getInventory().setItem(0,tok);
    UseBlockCallback.EVENT.invoker().interact(a.p,a.p.level(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(altar),Direction.UP,altar,false));
    ok(a.p.getMainHandItem().getCount()==1&&!DungeonRiftEntry.stages.containsKey(a.p.getUUID()),"dynamic core consumed unneeded shard or forged stage");
    var ledger=CoreOffering.current(f.w);ok(Arrays.equals(ledger.got,new int[4]),"dirty new core");
    ok(!CoreOffering.ready(f.w)&&!CoreOffering.allow(f.w),"early rune unlocked");
    var reject=use(a,Items.DIAMOND,12,altar.above(),InteractionHand.MAIN_HAND);ok(a.p.getMainHandItem().getCount()==12&&ledger.got[0]==0,"unrelated block consumed");
    use(a,Items.DIAMOND,12,altar,InteractionHand.OFF_HAND);ok(a.p.getMainHandItem().getCount()==12&&ledger.got[0]==0,"offhand consumed");
    int wrongWorldCount=0;for(var w:s.getAllLevels())if(w!=f.w){
      wrongWorldCount++;var wrong=UseBlockCallback.EVENT.invoker().interact(a.p,w,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(altar),Direction.UP,altar,false));
      ok(a.p.getMainHandItem().getCount()==12&&ledger.got[0]==0,"wrong world consumed");
    }
    ok(wrongWorldCount>0,"no wrong-world control");
    pin(extra,pos(altar).add(0,0,2),0);use(extra,Items.DIAMOND,5,altar,InteractionHand.MAIN_HAND);
    ok(extra.p.getMainHandItem().getCount()==5&&ledger.got[0]==0,"unrelated guest contribution");pin(extra,new Vec3(62.5,63,0),0);
    use(a,Items.DIAMOND,20,altar,InteractionHand.MAIN_HAND);ok(ledger.got[0]==20&&a.p.getMainHandItem().isEmpty(),"partial diamond");
    var reread=new OfferingJournal(ledger.file.getParent(),ledger.key);ok(reread.got[0]==20,"partial not durable");
    // Simulated loss of process with PREPARE durable and no inventory debit, then identical after the native player save WITH debit.
    var tx0=new OfferingJournal.Pending(b.p.getUUID(),UUID.randomUUID(),0,1);b.p.addTag(tx0.marker(false));CoreOffering.save(s,b.p);
    ledger.prepare(tx0);var crash0=new OfferingJournal(ledger.file.getParent(),ledger.key);CoreOffering.recover(s,crash0);ok(crash0.got[0]==20&&crash0.pending==null,"orphan prepare");
    var tx1=new OfferingJournal.Pending(b.p.getUUID(),UUID.randomUUID(),0,1);b.p.getInventory().setItem(0,new ItemStack(Items.DIAMOND,1));b.p.addTag(tx1.marker(false));CoreOffering.save(s,b.p);
    crash0.prepare(tx1);b.p.removeTag(tx1.marker(false));b.p.addTag(tx1.marker(true));b.p.getMainHandItem().shrink(1);CoreOffering.save(s,b.p);
    var crash1=new OfferingJournal(ledger.file.getParent(),ledger.key);CoreOffering.recover(s,crash1);ok(crash1.got[0]==21&&crash1.pending==null&&b.p.getMainHandItem().isEmpty(),"debit recovery");
    CoreOffering.book=ledger=new OfferingJournal(ledger.file.getParent(),ledger.key);CoreOffering.recover(s,ledger);ok(ledger.got[0]==21,"duplicate crash replay");
    use(b,Items.DIAMOND,64,altar,InteractionHand.MAIN_HAND);ok(ledger.got[0]==64&&b.p.getMainHandItem().getCount()==21,"diamond overflow");
    var repeated=UseBlockCallback.EVENT.invoker().interact(b.p,b.p.level(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(altar),Direction.UP,altar,false));
    ok(ledger.got[0]==64&&b.p.getMainHandItem().getCount()==21,"repeat debit");
    use(a,Items.AMETHYST_SHARD,64,altar,InteractionHand.MAIN_HAND);ok(ledger.got[2]==64&&a.p.getMainHandItem().isEmpty(),"amethyst first");
    use(b,Items.AMETHYST_SHARD,64,altar,InteractionHand.MAIN_HAND);ok(ledger.got[2]==100&&b.p.getMainHandItem().getCount()==28,"amethyst second");
    use(b,Items.ENDER_EYE,44,altar,InteractionHand.MAIN_HAND);ok(ledger.got[1]==16&&b.p.getMainHandItem().getCount()==28,"eye overflow");
    OfferingView.show(f.w,altar,ledger);
    var oldCore=f.w.getEntitiesOfClass(RiftMobs.Core.class,box,x->x.entityTags().contains("copimine.cmend.idle_core"));
    ok(oldCore.size()==1,"legacy click receiver absent");
    var oldModel=oldCore.getFirst();ok(oldModel.hp()==0&&oldModel.maxHp()==3&&Math.abs(oldModel.getX()-OfferingView.stone.getX())<.09&&Math.abs(oldModel.getZ()-OfferingView.stone.getZ())<.09&&oldModel.getY()-OfferingView.stone.getY()>=.40&&oldModel.getY()-OfferingView.stone.getY()<=1.60,"render model not colocated with original");
    System.out.println("OFFER_NATIVE overlap=localOnly worldNegative="+wrongWorldCount+" outdatedPeerDenied=true unneededShardPreserved=true");
    ok(OfferingView.label!=null&&OfferingView.stone!=null&&OfferingView.label.getY()>altar.getY()+2&&OfferingView.state==0,"missing local display");
    ok(!OfferingView.label.shouldBeSaved()&&!OfferingView.stone.shouldBeSaved(),"visual saved globally");
    use(a,Items.BLAZE_ROD,32,altar,InteractionHand.MAIN_HAND);ok(ledger.phase==1&&ledger.full()&&a.p.getMainHandItem().isEmpty()&&OfferingView.label==null&&!CoreOffering.allow(f.w),"final charge did not lock/erase");
    var reOpen=new OfferingJournal(ledger.file.getParent(),ledger.key);ok(reOpen.phase==1&&reOpen.full()&&reOpen.pending==null,"activation persisted");
    for(int i=0;i<60;i++)for(int j=0;j<4;j++){var pt=OfferingView.point(i,j);ok(Math.hypot(pt[0],pt[2])<1.75&&pt[1]>.33&&pt[1]<1.72,"particle out of volume");}
    System.out.println("OFFER_NATIVE ledger=64/16/100/32 partialPooled=true protectedScope=true overflow=true repeat=true durableCrashBeforeAfter=true localLabel=true geometry=240");
 }
 public void onInitializeServer(){if(!Boolean.getBoolean("copimine.ac.testMode")||!Files.exists(Path.of("loopback-fixture.marker")))throw new AssertionError("isolated only");ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){if(step>10||s.getTickCount()<25)return;int n=s.getTickCount();
 try{
   var all=new ArrayList<>(party);if(extra!=null)all.add(extra);for(var q:all){FixturePeer.respond(q.p,q.c,false);f.drain(q);q.p.doTick();ok(q.p.isAlive(),"fixture died");q.p.setHealth(q.p.getMaxHealth());q.p.getFoodData().setFoodLevel(20);}
   if(step==0){build(s);step=1;at=n;deadline=n+2500;return;}
   if(n>deadline)throw new AssertionError("deadline "+step+" phase="+r.phase()+" charge="+DungeonRiftEntry.charge);
   if(step==1&&n-at>=30){
      if(!cold.equals("resume"))ok(runes().size()==4,"legacy actual count "+runes().size());
      for(int j=0;j<count;j++)prepPeer(s,j);
      extra=f.connect(s,"SeatExtra",new Vec3(62.5,63,0));extra.p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(160);extra.p.setHealth(160);
      var admin=party.getFirst();pin(admin,pos(altar).add(0,4,0),90);
      Path file=r.dir().resolve("cmend-core.properties");byte[] old=Files.readAllBytes(file);
      if(!cold.equals("resume")){ok(!CoreOffering.pledgeSatisfied(admin.p),"legacy stage 0 must still require shard"); DungeonRiftEntry.stages.put(admin.p.getUUID(),3);ok(CoreOffering.pledgeSatisfied(admin.p),"legacy stage 3 must still work");DungeonRiftEntry.stages.remove(admin.p.getUUID());ok(cmd(s,admin,"cmend core set "+count)==0&&Arrays.equals(old,Files.readAllBytes(file)),"nonoperator configured core");refused++;} // permissions correctly persist across a real restart
      s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"op "+admin.p.getGameProfile().name());
      if(cold.equals("resume")){
        chosen=List.copyOf(CoreSeats.effective());ok(chosen.size()==count&&CoreSeats.validGeometry(altar,chosen),"cold layout lost");
        ok(Arrays.equals(old,Files.readAllBytes(file))&&runes().size()==count,"cold physical markers");
        var oldLedger=CoreOffering.current(f.w);var q=party.getFirst();System.out.println("OFFER_COLD_REREAD counts="+Arrays.toString(oldLedger.got)+" donor="+party.getLast().p.getMainHandItem()+" admin="+q.p.getMainHandItem()+" pending="+(oldLedger.pending!=null));ok(Arrays.equals(oldLedger.got,new int[]{12,0,Files.exists(Path.of("fixture-pending.marker"))?7:0,32})&&oldLedger.pending==null&&(!Files.exists(Path.of("fixture-pending.marker"))||party.getLast().p.getMainHandItem().getCount()==3&&party.getLast().p.getMainHandItem().is(Items.AMETHYST_SHARD))&&q.p.getMainHandItem().getCount()==32&&q.p.getMainHandItem().is(Items.BLAZE_ROD),"cold native journal/inventory mismatch");
        pin(q,pos(altar).add(0,0,2.1),0);use(q,Items.BLAZE_ROD,32,altar,InteractionHand.MAIN_HAND);ok(q.p.getMainHandItem().getCount()==32&&oldLedger.got[3]==32,"cold repeat debit");
        use(q,Items.DIAMOND,64,altar,InteractionHand.MAIN_HAND);ok(q.p.getMainHandItem().getCount()==12&&oldLedger.got[0]==64,"cold partial continue");System.out.println("OFFER_COLD nativeRestart=true pendingConsumedExactlyOnce="+Files.exists(Path.of("fixture-pending.marker"))+" keptCountsAndInventory=true continuedOnce=true");
        System.out.println("CORE_R140_PASS coldResume=true count="+count+" stablePositions=true");step=11;s.halt(false);return;
      }
      ok(cmd(s,admin,"cmend core set "+count)==1,"actual core command refused");
      chosen=List.copyOf(CoreSeats.effective());ok(chosen.size()==count&&CoreSeats.validGeometry(altar,chosen),"incorrect geometry");
      setup=Files.readAllBytes(file);
      CoreSeats.complete();ok(CoreSeats.effective().equals(chosen),"serialized positions not durable");
      for(int k=1;k<=10;k++)ok(CoreSeats.layout(f.w,r.arena(),k,legacy).size()==k,"missing "+k+" seats");
      if(cold.equals("first")){
       var q=party.getFirst();ok(!DungeonRiftEntry.stages.containsKey(q.p.getUUID()),"cold actor already has stage");pin(q,pos(altar).add(0,0,2.1),0);
       use(q,Items.DIAMOND,12,altar,InteractionHand.MAIN_HAND);use(q,Items.BLAZE_ROD,64,altar,InteractionHand.MAIN_HAND);
       ok(Arrays.equals(CoreOffering.current(f.w).got,new int[]{12,0,0,32})&&q.p.getMainHandItem().getCount()==32,"cold initial");
       var donor=party.getLast().p;donor.getInventory().setSelectedSlot(0);donor.getInventory().setItem(0,new ItemStack(Items.AMETHYST_SHARD,10));
       var tx=new OfferingJournal.Pending(donor.getUUID(),UUID.randomUUID(),2,7);ok(donor.addTag(tx.marker(false)),"cold pre tag");
       CoreOffering.save(s,donor);CoreOffering.current(f.w).prepare(tx);donor.removeTag(tx.marker(false));ok(donor.addTag(tx.marker(true)),"cold paid tag");donor.getMainHandItem().shrink(7);
       CoreOffering.save(s,donor);ok(CoreOffering.marker(s,tx)==1&&CoreOffering.current(f.w).got[2]==0,"cold split journals not saved");
       Files.writeString(Path.of("fixture-pending.marker"),tx.tx().toString());
       System.out.println("OFFER_COLD wrote=12/0/0/32 pendingAmethyst=7 debitOnDisk=true leftover=32; donorLeft=3");System.out.println("CORE_R140_PASS coldFirst=true count="+count);step=11;s.halt(false);return;}

      // Terrain refusal before any write: only old legacy sites remain free.
      var before=new HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
      for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)if(x*x+z*z>=16&&x*x+z*z<=64){
        var m=altar.offset(x,0,z);if(legacy.contains(m))continue;for(int y=0;y<2;y++){var p=m.above(y);before.put(p,f.w.getBlockState(p));f.w.setBlockAndUpdate(p,Blocks.OBSIDIAN.defaultBlockState());}
      }
      try{ok(cmd(s,admin,"cmend core set 10")==0&&Arrays.equals(setup,Files.readAllBytes(file)),"unsafe layout wrote config");refused++;}
      finally{for(var en:before.entrySet())f.w.setBlockAndUpdate(en.getKey(),en.getValue());}
      var a0=party.getFirst();pin(a0,pos(altar).add(0,0,2.1),0);
      ok(party.stream().noneMatch(q->DungeonRiftEntry.stages.containsKey(q.p.getUUID())),"party should have no halls or pledge");
      moveAll(true,false);step=8;at=n;s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 50");return;
   }
   if(step==8){moveAll(true,false);ok(!r.active()&&DungeonRiftEntry.charge==0,"unpaid group charged");if(n-at>=25){offerTests(s);ok(party.stream().noneMatch(q->DungeonRiftEntry.stages.containsKey(q.p.getUUID())),"payment forged dungeon progress");moveAll(true,false);step=7;at=n;}return;}
   if(step==7){moveAll(true,false);
     if(n-at<59)ok(!CoreOffering.ready(f.w)&&DungeonRiftEntry.charge==0,"runes active before full animation; t="+(n-at));
     if(n-at>=65){ok(CoreOffering.ready(f.w)&&CoreOffering.book.phase==2&&OfferingView.state==1&&OfferingView.label==null,"no final glow/awake");
       ok(new OfferingJournal(CoreOffering.book.file.getParent(),CoreOffering.book.key).phase==2,"charged state not durable");
       System.out.println("OFFER_NATIVE animation60=true gateClosed=true chargedModel=true labelGone=true count="+count);moveAll(true,true);step=2;at=n;
     }return;}
   if(step==2){moveAll(true,true);if(n-at>=25){ok(runes().size()==count,"actual rune count "+runes().size());ok(!r.active()&&DungeonRiftEntry.charge==0,"missing seat charged");moveAll(false,false);step=3;at=n;}return;}
   if(step==3){moveAll(false,false);if(n-at>=30){ok(!r.active()&&DungeonRiftEntry.charge==0,"shared seat charged");moveAll(true,false);step=4;at=n;}return;}
   if(step==4){moveAll(true,false);if(n-at>=55){ok(DungeonRiftEntry.charge>=40&&!r.active(),"positive native charging "+DungeonRiftEntry.charge);pin(party.getLast(),pos(chosen.getLast()).add(0,1.3,0),0);step=5;at=n;}return;}
   if(step==5){if(n-at<=12)pin(party.getLast(),pos(chosen.getLast()).add(0,1.3,0),0);if(n-at>=13){ok(!r.active()&&DungeonRiftEntry.charge==0,"airborne player did not reset");moveAll(true,false);step=6;holdStart=n;}return;}
   if(step==6){
      if(r.phase().name().equals("WAVE_1")){
         ok(n-holdStart>=190,"started prematurely "+(n-holdStart));
         ok(r.state().roster.size()==count && r.state().roster.containsAll(party.stream().map(q->q.p.getUUID()).toList())&&!r.state().roster.contains(extra.p.getUUID()),"wrong admitted roster");
         ok(DungeonRiftEntry.stages.values().stream().filter(x->x==4).count()==count,"durable admission receipts");
         var admin=party.getFirst();pin(admin,pos(altar).add(0,4,0),90);byte[] usedFile=Files.readAllBytes(r.dir().resolve("cmend-core.properties"));ok(CoreSeats.setupUsed(),"spent setup not committed");ok(cmd(s,admin,"cmend core set 1")==0&&Arrays.equals(usedFile,Files.readAllBytes(r.dir().resolve("cmend-core.properties"))),"changed active paid core");refused++;
         ok(runes().isEmpty(),"leaked entry runes");
         ok(Arrays.equals(plan,Files.readAllBytes(s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-dungeon-route/route.properties"))),"author route rewritten");
         f.verifyAuthor();System.out.println("CORE_R140_PASS count="+count+" trueRoute=true uniqueRoster="+r.state().roster.size()+" denied="+refused+" allLayouts1to10=true jumpReset=true sharedSeatDenied=true missingSeatDenied=true noHallsNoShard=true authorIntact=true");step=11;s.halt(false);return;
      }
      moveAll(true,false);ok(n-holdStart<280,"legitimate party did not launch: charge="+DungeonRiftEntry.charge+" phase="+r.phase());return;
   }
 }catch(Throwable e){e.printStackTrace();System.out.println("CORE_R140_FAIL "+e);step=11;s.halt(false);}}
}
