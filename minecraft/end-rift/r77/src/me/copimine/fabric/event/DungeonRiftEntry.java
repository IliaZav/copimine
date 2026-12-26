package me.copimine.fabric.event;
import me.copimine.fabric.auth.AuthModule;import me.copimine.fabric.dungeon.DungeonProgression;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.*;import net.fabricmc.fabric.api.event.player.UseBlockCallback;import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.core.component.DataComponents;import net.minecraft.core.particles.ParticleTypes;import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.*;import net.minecraft.sounds.*;import net.minecraft.world.item.*;import net.minecraft.world.InteractionHand;import net.minecraft.world.InteractionResult;import net.minecraft.world.level.block.Blocks;import net.minecraft.world.level.storage.LevelResource;import net.minecraft.network.chat.Component;import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.*;import java.util.*;
/** Optional, map-authored bridge from D16 completion to the native official multiplayer ritual.
 * Absent route.properties -> no callbacks alter the world or current/legacy event. No command privilege,
 * command dispatch, fake player, client progress, entity spoofing or teleports. */
public final class DungeonRiftEntry implements DedicatedServerModInitializer{
 record Plan(String dimension,String first,String last,BlockPos altar,List<BlockPos> seals,int radius,double x,double y,double z){}
 static final String TOKEN="copimine_route_shard";static Plan plan;static Path journal;static MinecraftServer server;static final Map<UUID,Integer> stages=new HashMap<>(),noticeTick=new HashMap<>();static Set<UUID> held=Set.of();static int charge,quiet,restoreWarnTick=Integer.MIN_VALUE/2;static boolean broken;static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("CopiMine/Route");
 static BlockPos xyz(String t){var q=t.split(",",-1);if(q.length!=3)throw new IllegalArgumentException("xyz");int x=Integer.parseInt(q[0]),y=Integer.parseInt(q[1]),z=Integer.parseInt(q[2]);if(Math.abs((long)x)>29999000||Math.abs((long)z)>29999000||y< -64||y>319)throw new IllegalArgumentException("map bounds");return new BlockPos(x,y,z);}
 static void reset(){HallRun.enabled=false;HallRun.resetRun();plan=null;server=null;journal=null;stages.clear();noticeTick.clear();held=Set.of();charge=quiet=0;restoreWarnTick=Integer.MIN_VALUE/2;broken=false;}
 static void hint(ServerPlayer p,int tick,String msg){int last=noticeTick.getOrDefault(p.getUUID(),Integer.MIN_VALUE/2);if(tick-last>=35){noticeTick.put(p.getUUID(),tick);p.sendOverlayMessage(Component.literal(msg));}}
 public void onInitializeServer(){HallRun.register();ServerTickEvents.END_SERVER_TICK.register(RiftEffects::tick);ServerLifecycleEvents.SERVER_STARTED.register(DungeonRiftEntry::load);ServerLifecycleEvents.SERVER_STOPPED.register(s->reset());DungeonProgression.onCompletion(DungeonRiftEntry::room);ServerTickEvents.END_SERVER_TICK.register(DungeonRiftEntry::tick);
 UseBlockCallback.EVENT.register((who,w,hand,hit)->{if(!(w instanceof ServerLevel l)||!(who instanceof ServerPlayer p)||hand!=InteractionHand.MAIN_HAND||!mapped(l)||!hit.getBlockPos().equals(plan.altar)||!l.getBlockState(plan.altar).is(Blocks.LODESTONE)||!before()||!eligible(p))return InteractionResult.PASS;
  int i=stages.getOrDefault(p.getUUID(),0);if(i==3){p.sendOverlayMessage(Component.literal("Осколок в ядре. Встань на одну из печатей."));return InteractionResult.FAIL;}
  if(i!=2||!(HallRun.enabled?HallRun.own(p,p.getMainHandItem()):token(p.getMainHandItem()))){p.sendOverlayMessage(Component.literal(i<2?"Сначала пройди оба зала подземелья.":"Ядру нужен осколок из Крипты."));return InteractionResult.FAIL;}
  if(!compatible(p)){
   HallRun.note(p,"Обнови CopiMine через лаунчер. Осколок остался у тебя.");
   return InteractionResult.FAIL;
  }
  if(!marked(l)||!readyForPledge(RiftService.get(),p)){
   p.sendOverlayMessage(Component.literal("Арена ещё не готова. Осколок остался у тебя."));
   return InteractionResult.FAIL;
  }
  // Durable-before-consume: a crash never demands a second payment. The one optional map-only shard
  // can remain intact on a crash in this gap, but the pledge state cannot grant a second contribution.
  if(!saveStage(p.getUUID(),3))return InteractionResult.FAIL;p.getMainHandItem().shrink(1);p.containerMenu.broadcastChanges();l.playSound(null,plan.altar,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,.75f,.63f);l.sendParticles(ParticleTypes.REVERSE_PORTAL,plan.altar.getX()+.5,plan.altar.getY()+.8,plan.altar.getZ()+.5,26,.36,.19,.36,.023);return InteractionResult.SUCCESS;});
 PlayerBlockBreakEvents.BEFORE.register((w,p,pos,state,be)->!(w instanceof ServerLevel l&&mapped(l)&&before()&&(pos.equals(plan.altar)&&state.is(Blocks.LODESTONE)||plan.seals.contains(pos)&&state.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE))));}
 static boolean compatible(ServerPlayer p){
  return net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,me.copimine.fabric.SealSceneFrame.ID);
 }
 static boolean readyForPledge(RiftService r,ServerPlayer player){
  if(!CombatStartPreflight.canStart(r,player))return false;
  try{
   var bridge=ArenaPhaseBridge.load(r.dir().resolve("arena-phase-bridge"),r.arena());
   if(HallRun.enabled&&(bridge==null||FurnaceLease.load(FurnaceLease.dir(r),r.arena())==null))return false;
   return true;
  }catch(IOException|IllegalArgumentException ex){
   LOG.warn("DUNGEON_ROUTE_REFUSED invalid arena bridge before payment",ex);
   return false;
  }
 }
 static boolean token(ItemStack st){var tag=st.get(DataComponents.CUSTOM_DATA);return st.is(Items.ECHO_SHARD)&&tag!=null&&tag.copyTag().getBooleanOr(TOKEN,false);}
 static void load(MinecraftServer s){reset();var dir=s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-dungeon-route");var p=dir.resolve("route.properties");if(!Files.isRegularFile(p))return;
  try{if(Files.size(p)>8192)throw new IOException("route too large");Properties q=new Properties();try(var in=Files.newInputStream(p)){q.load(in);}if(!"1".equals(q.getProperty("schema")))throw new IOException("route schema");String dim=q.getProperty("dimension"),a=q.getProperty("first"),b=q.getProperty("last");if(!"minecraft:overworld".equals(dim)||!a.matches("[a-z][a-z0-9_]{1,39}")||!b.matches("[a-z][a-z0-9_]{1,39}")||a.equals(b))throw new IOException("route identifiers");BlockPos at=xyz(q.getProperty("altar")),center=xyz(q.getProperty("center"));var seals=Arrays.stream(q.getProperty("seals").split(";")).map(DungeonRiftEntry::xyz).distinct().toList();int radius=Integer.parseInt(q.getProperty("radius"));if(radius<12||radius>64||seals.size()<1||seals.size()>8||seals.contains(at)||seals.stream().anyMatch(x->Math.abs(x.getY()-at.getY())>1||x.distSqr(at)>64))throw new IOException("invalid seal envelope");
   plan=new Plan(dim,a,b,at,seals,radius,center.getX()+.5,center.getY(),center.getZ()+.5);server=s;journal=dir.resolve("admissions.properties");if(Files.isRegularFile(journal)){if(Files.size(journal)>262144)throw new IOException("admissions too large");var rows=new Properties();try(var in=Files.newInputStream(journal)){rows.load(in);}for(String k:rows.stringPropertyNames()){int n=Integer.parseInt(rows.getProperty(k));if(n<1||n>4)throw new IOException("state");stages.put(UUID.fromString(k),n);}}
  HallSurvey.install(s,dir);
  HallRun.enabled=Files.isRegularFile(dir.resolve("installed-r74"))&&HallSurvey.HASH.equals(Files.readString(dir.resolve("installed-r74")))&&!Files.exists(dir.resolveSibling("copimine-dungeon-progression").resolve("plans.json"));
  LOG.info("R74_HALL_ENABLED {}",HallRun.enabled); LOG.info("DUNGEON_ROUTE_READY first={} last={} seals={} stageRecords={}",a,b,seals.size(),stages.size());}catch(Exception e){reset();broken=true;LOG.warn("Disabled invalid world-specific dungeon route",e);}}
 static boolean saveStage(UUID id,int n){return saveStages(List.of(id),n);}
 static boolean saveStages(Collection<UUID> ids,int n){if(broken||plan==null||ids.isEmpty())return false;long extra=ids.stream().distinct().filter(id->!stages.containsKey(id)).count();if(stages.size()+extra>4096){for(var id:ids)LOG.warn("DUNGEON_ROUTE_STAGE_SAVE_FAILED player={} targetStage={} reason=ledger_full",id,n);return false;}
  try{Properties p=new Properties();stages.forEach((k,v)->p.setProperty(k.toString(),Integer.toString(v)));for(var id:ids)p.setProperty(id.toString(),Integer.toString(n));Path tmp=Files.createTempFile(journal.getParent(),".admissions-",".part");try{try(var out=Files.newOutputStream(tmp)){p.store(out,"CopiMine route; 1 gallery 2 crypt 3 pledged 4 admitted");}Files.move(tmp,journal,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}for(var id:ids)stages.put(id,n);return true;}catch(Exception e){broken=true;for(var id:ids)LOG.warn("DUNGEON_ROUTE_STAGE_SAVE_FAILED player={} targetStage={} reason={}",id,n,e.toString());LOG.warn("Route ledger unavailable; official start suspended",e);return false;}}
 static void room(DungeonProgression.ClearReceipt c){if(plan==null||broken||!plan.dimension.equals(c.dimension()))return;for(var id:c.eligible()){int n=stages.getOrDefault(id,0);if(c.roomId().equals(plan.first)&&(n==0||n==4))saveStage(id,1);else if(c.roomId().equals(plan.last)&&n==1)saveStage(id,2);}LOG.info("DUNGEON_ROUTE_CLEAR room={} eligible={}",c.roomId(),c.eligible().size());}
 static boolean mapped(ServerLevel l){if(plan==null||broken||server==null||server.overworld()!=l)return false;var a=RiftService.get().arena();return a!=null&&a.world().equals(plan.dimension)&&a.radius()==plan.radius&&Math.abs(a.x()-plan.x)<.001&&Math.abs(a.y()-plan.y)<.001&&Math.abs(a.z()-plan.z)<.001&&a.core().equals(plan.altar);}
 static boolean before(){var r=RiftService.get();if(r.active())return false;return switch(r.phase()){case UNCONFIGURED,COLLECTING,READY_FOR_PLAYERS->true;default->false;};}
 static boolean eligible(ServerPlayer p){return p.isAlive()&&!p.isSpectator()&&AuthModule.isAuthenticated(p);}
 static boolean marked(ServerLevel w){return w.getBlockState(plan.altar).is(Blocks.LODESTONE)&&plan.seals.stream().allMatch(q->w.getBlockState(q).is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE));}
 static void removeConfirmed(ServerLevel w){if(w.getBlockState(plan.altar).is(Blocks.LODESTONE))w.removeBlock(plan.altar,false);for(var q:plan.seals)if(w.getBlockState(q).is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE))w.removeBlock(q,false);}
 static void restore(ServerLevel w){int now=w.getServer().getTickCount();boolean warn=now-restoreWarnTick>=200;StringBuilder bad=null;
  var altarState=w.getBlockState(plan.altar);
  if(altarState.isAir()){if(w.getBlockState(plan.altar.below()).isFaceSturdy(w,plan.altar.below(),Direction.UP))w.setBlockAndUpdate(plan.altar,Blocks.LODESTONE.defaultBlockState());}
  else if(!altarState.is(Blocks.LODESTONE)&&warn){bad=new StringBuilder("altar@").append(plan.altar.toShortString()).append('=').append(altarState.getBlock());}
  for(var q:plan.seals){var st=w.getBlockState(q);if(st.isAir()){if(w.getBlockState(q.below()).isFaceSturdy(w,q.below(),Direction.UP))w.setBlockAndUpdate(q,Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE.defaultBlockState());}
   else if(!st.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)&&warn){if(bad==null)bad=new StringBuilder();else bad.append(", ");bad.append("seal@").append(q.toShortString()).append('=').append(st.getBlock());}}
  if(bad!=null){restoreWarnTick=now;LOG.warn("DUNGEON_ROUTE_RESTORE_SKIPPED foreign blocks kept untouched: {}",bad);}}
 static boolean jumpedOnSeal(ServerPlayer p){for(var q:plan.seals){double x=p.getX()-q.getX()-.5,z=p.getZ()-q.getZ()-.5;if(x*x+z*z<=2.25&&Math.abs(p.getY()-q.getY())>=.65)return true;}return false;}
 static boolean onSeal(ServerPlayer p){for(var q:plan.seals){double x=p.getX()-q.getX()-.5,z=p.getZ()-q.getZ()-.5;if(Math.abs(p.getY()-q.getY())<.65&&x*x+z*z<=2.25)return true;}return false;}
 static void tick(MinecraftServer s){if(plan==null||broken)return;var w=s.overworld();HallRun.tick(w);if(!mapped(w)||!before()||!w.hasChunkAt(plan.altar)){held=Set.of();charge=0;return;}
  int tickNow=s.getTickCount();if(quiet>0){quiet--;return;}if(!marked(w)){if(tickNow%20==0)restore(w);held=Set.of();charge=0;return;}if(tickNow%12==0)for(var q:plan.seals)w.sendParticles(ParticleTypes.ENCHANT,q.getX()+.5,q.getY()+.15,q.getZ()+.5,2,.22,.07,.22,.018);
  var a=RiftService.get().arena();var all=w.getPlayers(p->eligible(p)&&a.distanceSqr(p.getX(),p.getZ())<=a.radius()*a.radius());
  if(all.isEmpty()){held=Set.of();charge=0;return;}
  ServerPlayer unpledged=null,outdated=null,offSeal=null;
  for(var p:all){
   if(stages.getOrDefault(p.getUUID(),0)!=3){if(unpledged==null)unpledged=p;}
   else if(!compatible(p)){if(outdated==null)outdated=p;}
   else if(!onSeal(p)){if(offSeal==null)offSeal=p;}
  }
  if(unpledged!=null||outdated!=null||offSeal!=null){
   boolean hadCharge=charge>0;held=Set.of();charge=0;
   if(unpledged!=null){
    for(var p:all){
     if(stages.getOrDefault(p.getUUID(),0)!=3)hint(p,tickNow,"Ты не внёс осколок в ядро — отойди за край арены.");
     else hint(p,tickNow,(hadCharge?"Зарядка сброшена":"Зарядка стоит")+": рядом игрок без осколка ("+unpledged.getGameProfile().name()+").");
    }
   }else if(outdated!=null){
    for(var p:all){
     if(!compatible(p))hint(p,tickNow,"Обнови CopiMine через лаунчер для запуска события.");
     else hint(p,tickNow,"Зарядка стоит: у "+outdated.getGameProfile().name()+" старая версия клиента.");
    }
   }else{
    for(var p:all){
     if(!onSeal(p))hint(p,tickNow,jumpedOnSeal(p)?"Не прыгай на печати — зарядка сброшена.":"Встань на одну из печатей, чтобы зарядить ядро.");
     else if(hadCharge)hint(p,tickNow,"Зарядка сброшена: "+offSeal.getGameProfile().name()+" сошёл или подпрыгнул.");
    }
   }
   return;
  }
  var ids=new TreeSet<UUID>();all.forEach(p->ids.add(p.getUUID()));if(!held.equals(ids)){held=Set.copyOf(ids);charge=0;}charge++;
  if(charge%10==0){
   double filled=charge/20.0;int slots=(int)Math.min(10,Math.ceil(filled));
   for(int step=0;step<slots;step++){
    double angle=step*Math.PI/5+charge*.004;
    double yOff=1.06+.04*Math.sin(angle*2+charge*.08);
    w.sendParticles(ParticleTypes.END_ROD,plan.altar.getX()+.5+1.25*Math.cos(angle),
        plan.altar.getY()+yOff,plan.altar.getZ()+.5+1.25*Math.sin(angle),charge%20==0?2:1,.02,.02,.02,.005);
   }
  }
  if(charge%20==0){
   // Rising chime and inner seal halo mark each uninterrupted second for the whole party.
   float tone=.6f+charge/240f,vol=.4f+charge/500f;
   w.playSound(null,plan.altar,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,vol,tone);
   w.sendParticles(ParticleTypes.REVERSE_PORTAL,plan.altar.getX()+.5,plan.altar.getY()+.95,plan.altar.getZ()+.5,4+charge/20,.28,.22,.28,.02);
   for(var q:plan.seals)w.sendParticles(ParticleTypes.END_ROD,q.getX()+.5,q.getY()+.15,q.getZ()+.5,4,.16,.25,.16,.007);
  }
  if(charge<200)return;
  var r=RiftService.get();
  if(!readyForPledge(r,all.getFirst())){quiet=100;charge=0;held=Set.of();return;}
  removeConfirmed(w);if(r.start(all.getFirst())==1){var admitted=all.stream().map(ServerPlayer::getUUID).toList();boolean ok=saveStages(admitted,4);LOG.info("DUNGEON_ROUTE_STARTED actualMembers={} saved={} heldTicks={} generation={}",ids.size(),ok?admitted.size():0,charge,r.bossGeneration());}else{restore(w);quiet=60;}charge=0;held=Set.of();}
}
