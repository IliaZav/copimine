package me.copimine.fabric.event;
import java.nio.file.*;import java.util.*;import java.lang.reflect.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.minecraft.core.BlockPos;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.monster.Creeper;import net.minecraft.world.level.*;import net.minecraft.world.level.block.Blocks;import net.minecraft.world.phys.Vec3;
/** Disposable paired A/B test. Uses the real entity fuse and block/explosion pipeline, never substitutes a damage value. No install or command in the game. */
public final class NativeSignedBlastTrial implements DedicatedServerModInitializer {
 public static final BlockPos A=new BlockPos(2035,72,2014), B=new BlockPos(2036,72,2014), LOOSE=new BlockPos(2037,72,2015);
 public static ServerExplosion seen;public static boolean aCandidate,bCandidate,hasA,hasB,looseCandidate;
 static boolean active;int stage;int fuseStart;float hp;String who;PersonalWaveReviewServer h=new PersonalWaveReviewServer();PersonalWaveReviewServer.Peer q;Creeper mob;ArenaPhaseBridge.Plan plan;
 static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{int t=s.getTickCount();if(t<40||stage==4)return;try{
  expect("127.0.0.1".equals(s.getLocalIp())&&Files.exists(Path.of("private-signed-creeper-comparison.marker")),"private native fixture only");var w=s.overworld();var r=RiftService.get();
  if(stage==0){for(int cx=(A.getX()>>4)-1;cx<=(A.getX()>>4)+1;cx++)for(int cz=(A.getZ()>>4)-1;cz<=(A.getZ()>>4)+1;cz++)w.setChunkForced(cx,cz,true);active=Files.exists(Path.of("active-signed-event.marker"));if(!active)expect(!r.active(),"not ordinary");
   plan=ArenaPhaseBridge.load(r.dir().resolve("arena-phase-bridge"),r.arena());for(int x=122;x<=132;x++)for(int z=123;z<=132;z++)w.getChunk(x,z);
   expect(plan!=null&&plan.cells().stream().map(c->c.pos()).toList().containsAll(List.of(A,B))&&plan.cells().stream().noneMatch(c->c.pos().equals(LOOSE)),"target registration");
   expect(w.getBlockState(A).is(Blocks.SEA_LANTERN)&&w.getBlockState(B).is(Blocks.SEA_LANTERN)&&w.getBlockState(LOOSE).isAir(),"original geometry required");
   h.w=w;q=h.connect(s,active?"BlastRosterTest":"BlastControlTest",new Vec3(2048.5,72.01,2048.5));q.p.setGameMode(GameType.SURVIVAL);
   if(active){int n=r.boss(q.p,1);expect(n==1&&r.state().roster.contains(q.p.getUUID()),"actual native training start failed "+n);}
   stage=1;return;}
  h.drain(q);q.p.doTick();
  if(stage==1){if(active&&r.phase()!=me.copimine.endevent.domain.EventPhase.BOSS_ACTIVE)return;
   var pos=new Vec3(2035.5,72.01,2019.05);q.p.connection.teleport(pos.x,pos.y,pos.z,180f,0f);
   expect(w.getBlockState(LOOSE).isAir(),"control cell no longer empty");
   w.setBlockAndUpdate(LOOSE,net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("white_wool")).defaultBlockState());hp=q.p.getHealth();expect(hp>5,"invalid test player");
   mob=(Creeper)net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("creeper")).create(w,net.minecraft.world.entity.EntitySpawnReason.EVENT);expect(mob!=null,"creeper unavailable");mob.snapTo(2036.,72.01,2015.22,0f,0f);mob.setNoAi(true);mob.setPersistenceRequired();expect(w.addFreshEntity(mob)&&w.getEntity(mob.getUUID())==mob,"not live registered creeper");who=mob.getUUID().toString();mob.ignite();fuseStart=t;stage=2;return;}
  if(stage==2){if(mob.isAlive()){expect(t-fuseStart<90,"no native explosion");return;}float after=q.p.getHealth();System.out.println("R104_CREEPER_END active="+active+" fuse="+(t-fuseStart)+" why="+mob.getRemovalReason()+" mobAt="+mob.position()+" playerAt="+q.p.position()+" hpAfter="+after+" initial="+hp+" difficulty="+w.getDifficulty()+" registered="+(w.getEntity(mob.getUUID())==mob)+" wool="+w.getBlockState(LOOSE));expect(seen!=null&&seen.getDirectSourceEntity()==mob,"native block interaction not observed");expect(aCandidate&&bCandidate&&looseCandidate,"missing natural blast candidates a="+aCandidate+" b="+bCandidate+" control="+looseCandidate);expect(w.getBlockState(LOOSE).isAir(),"ordinary control survived");expect(after<hp,"no independent entity hit observed "+hp+" -> "+after);
   expect(w.getBlockState(A).is(Blocks.SEA_LANTERN)==active && w.getBlockState(B).is(Blocks.SEA_LANTERN)==active&&hasA==!active&&hasB==!active,"relative control difference not observed");
   var safe=plan.abyss().landings.getFirst();var floor=new BlockPos(safe.x(),plan.abyss().deckY,safe.z());var filtered=SignedCreeperImpact.blocks(seen,List.of(floor,LOOSE));expect(filtered.contains(floor)!=active&&filtered.contains(LOOSE),"safe support membership");
   if(active){var c=ArenaPhaseBridge.class.getDeclaredConstructor(ArenaPhaseBridge.Plan.class,long.class,Path.class);c.setAccessible(true);var br=c.newInstance(plan,r.state().generation,r.dir().resolve("arena-phase-bridge"));var verify=ArenaPhaseBridge.class.getDeclaredMethod("validatePhysical",ServerLevel.class,boolean.class,boolean.class);verify.setAccessible(true);verify.invoke(br,w,false,false);expect(plan.cells().stream().allMatch(v->w.getBlockState(v.pos()).equals(v.before())),"pending signature changed");}
   System.out.println("R104_CREEPER_PAIR_PASS active="+active+" identified="+who+" naturalFuseTicks="+(t-fuseStart)+" originalCandidates=2/2 preserved="+(active?"2/2":"0/2")+" unsignedWoolDestroyed=true participantHP="+hp+"->"+after+" supportFilter="+(active?"protected":"ordinary")+" allSignedPreflight="+(active?"PASS":"not-applicable"));stage=4;s.halt(false);
  }
 }catch(Throwable e){stage=4;System.out.println("R104_CREEPER_PAIR_FAIL "+e);e.printStackTrace();s.halt(false);}});}
}
