package me.copimine.fabric.event;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.security.MessageDigest;
import java.util.*;
import java.lang.reflect.*;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.RiftMobs;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.LivingEntity;

/** Opt-in exact-author phase bridge. No discovery, no inferred walls, no modification of arena.properties.
 * Digest pins the operator's explicit mask and existing outer plans. Only exact previously signed
 * full solid cells may be removed; a durable receipt precedes every removal. */
public final class ArenaPhaseBridge {
 static final String CONFIG="phase-bridge.properties",MASK="phase-bridge-mask.tsv",RECEIPT="phase-bridge-receipt.tsv",KEY="phaseBridgeStage";
 static final int MAX=20000, BYTES=2_000_000, FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;
 static final System.Logger LOG=System.getLogger("CopiMine/PhaseBridge");
 record Cell(int section,BlockPos pos,BlockState before,String name) {}
 record Plan(ArenaConfig inner,ArenaConfig outer,String maskSha,String outerSha,List<Cell> cells,List<BlockPos> gates,AbyssPlan abyss) {}
 record Receipt(long generation,int stage,String sha,String outerSha){}
 private static ArenaPhaseBridge active;
 private final Plan plan;private final long generation;private final Path dir;private ArenaLease outerLease;private boolean ready,prepared,expanded,shutdown,resuming;private int cursor; private boolean sceneVerified,coldReconciled;
 private ArenaPhaseBridge(Plan p,long g,Path dir){plan=p;generation=g;this.dir=dir;}
 private static final Field ARENA=field("arena"),SCENE=field("sealScene"),PHASE=field("phase"),DAMAGE=field("damagedCheckpoint");
 private static final Method RECOVERY=method("recovery",String.class),SAVE=method("save");
 private static Field field(String n){try{var f=RiftService.class.getDeclaredField(n);f.setAccessible(true);return f;}catch(Exception e){throw new ExceptionInInitializerError(e);}}
 private static Method method(String n,Class<?>... args){try{var m=RiftService.class.getDeclaredMethod(n,args);m.setAccessible(true);return m;}catch(Exception e){throw new ExceptionInInitializerError(e);}}
 private static void set(Field f,RiftService r,Object v){try{f.set(r,v);}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
 private static boolean save(RiftService r){try{return (boolean)SAVE.invoke(r);}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
 private static void fail(RiftService r,String msg,Exception error){LOG.log(System.Logger.Level.ERROR,"PHASE_BRIDGE_REFUSED "+msg+": "+error.getMessage());try{RECOVERY.invoke(r,"Переход арены остановлен: "+msg+". Подписанный журнал сохранён.");}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
 static void ok(boolean b,String m)throws IOException{if(!b)throw new IOException(m);}
 static String sha(byte[] b)throws IOException{try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(Exception e){throw new IOException(e);}}
 static byte[] read(Path p,int size)throws IOException{ok(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&Files.size(p)<=size,"missing/oversize file "+p.getFileName());return Files.readAllBytes(p);}
 static Properties props(Path p)throws IOException{var v=new Properties();v.load(new ByteArrayInputStream(read(p,8192)));return v;}
 static int integer(Properties p,String k)throws IOException{try{return Integer.parseInt(p.getProperty(k));}catch(Exception e){throw new IOException(k,e);}}
 static double num(Properties p,String k)throws IOException{try{double v=Double.parseDouble(p.getProperty(k));ok(Double.isFinite(v),k);return v;}catch(Exception e){throw new IOException(k,e);}}
 static String digest(Properties p,String k)throws IOException{String v=p.getProperty(k,"");ok(v.matches("[0-9a-f]{64}"),k);return v;}
 static BlockState parse(String s)throws IOException{try{return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK,s,false).blockState();}catch(Exception e){throw new IOException("invalid exact block state",e);}}
 static boolean material(BlockState s){return !s.isAir()&&!s.hasBlockEntity()&&s.getFluidState().isEmpty()&&(s.is(Blocks.SEA_LANTERN)||s.is(Blocks.BLACKSTONE)||s.is(Blocks.POLISHED_BLACKSTONE)||s.is(Blocks.POLISHED_BLACKSTONE_BRICKS)||s.is(Blocks.CHISELED_POLISHED_BLACKSTONE)||s.is(Blocks.DEEPSLATE_TILES)||s.is(Blocks.DEEPSLATE_BRICKS)||s.is(Blocks.STONE_BRICKS)||s.is(Blocks.STONE)||s.is(Blocks.OBSIDIAN)||s.is(Blocks.END_STONE_BRICKS)||s.is(Blocks.CRACKED_DEEPSLATE_TILES)||s.is(Blocks.CRACKED_DEEPSLATE_BRICKS));}
 private static boolean same(ArenaConfig a,ArenaConfig b){return a!=null&&b!=null&&a.equals(b);}
 static Plan load(Path dir,ArenaConfig inner)throws IOException{
  var config=dir.resolve(CONFIG);if(!Files.exists(config,LinkOption.NOFOLLOW_LINKS))return null;var p=props(config);String enabled=p.getProperty("enabled","false");if(enabled.equals("false"))return null;ok(enabled.equals("true")&&"1".equals(p.getProperty("schema")),"bridge schema");
  ok(inner!=null&&inner.world().equals(p.getProperty("dimension"))&&inner.x()==num(p,"arenaX")&&inner.y()==num(p,"arenaY")&&inner.z()==num(p,"arenaZ")&&inner.radius()==integer(p,"innerRadius"),"registered inner identity mismatch");
  int radius=integer(p,"outerRadius"),roof=integer(p,"innerRoofY");ok(inner.radius()>=20&&inner.radius()<=48&&radius>=inner.radius()*1.7&&radius<=inner.radius()*2.5&&radius<=96&&roof>=inner.y()+9&&roof<=inner.y()+60,"invalid nested geometry");
  var outer=new ArenaConfig(inner.world(),inner.x(),inner.y(),inner.z(),radius,inner.coreX(),inner.coreY(),inner.coreZ());
  byte[] rows=read(dir.resolve(MASK),BYTES);String sig=sha(rows);ok(sig.equals(digest(p,"maskSha256")),"bridge mask digest mismatch");
  Path iv=dir.getParent().resolve("iv-abyss");var identity=new ByteArrayOutputStream();for(String n:List.of("iv-abyss.properties","iv-abyss-mask.tsv","iv-vault.properties","iv-vault-mask.tsv","iv-victory-gate.properties","iv-victory-gate.tsv")){identity.writeBytes(read(iv.resolve(n),BYTES));identity.write(0);}
  String outerSha=sha(identity.toByteArray());ok(outerSha.equals(digest(p,"outerPlansSha256")),"outer plans digest mismatch");var abyss=AbyssPlan.load(iv);ok(abyss!=null&&abyss.dimension.equals(inner.world())&&abyss.centerX==inner.x()&&abyss.centerZ==inner.z()&&abyss.deckY+1==inner.y()&&abyss.radius==radius,"outer abyss identity mismatch");
  var gateCfg=props(iv.resolve("iv-victory-gate.properties"));ok("true".equals(gateCfg.getProperty("enabled"))&&inner.world().equals(gateCfg.getProperty("dimension"))&&num(gateCfg,"arenaX")==inner.x()&&num(gateCfg,"arenaZ")==inner.z()&&num(gateCfg,"arenaY")==inner.y()&&integer(gateCfg,"arenaRadius")==radius,"outer gate identity mismatch");byte[] gateRows=read(iv.resolve("iv-victory-gate.tsv"),16384);ok(sha(gateRows).equals(digest(gateCfg,"maskSha256")),"gate mask digest mismatch");
  var gates=new LinkedHashSet<BlockPos>();for(var line:new String(gateRows,StandardCharsets.US_ASCII).split("\n")){if(line.isBlank()||line.startsWith("#"))continue;var q=line.split("\t");ok(q.length==4&&q[3].equals("minecraft:iron_block"),"gate row");var b=new BlockPos(Integer.parseInt(q[0]),Integer.parseInt(q[1]),Integer.parseInt(q[2]));ok(gates.add(b)&&gates.size()<=128,"gate duplicate");}ok(!gates.isEmpty(),"no victory gate");
  var protectedCells=new HashSet<>(gates);var vaultCfg=props(iv.resolve("iv-vault.properties"));byte[] vaultRows=read(iv.resolve("iv-vault-mask.tsv"),600000);ok("true".equals(vaultCfg.getProperty("enabled"))&&inner.world().equals(vaultCfg.getProperty("dimension"))&&num(vaultCfg,"arenaX")==inner.x()&&num(vaultCfg,"arenaZ")==inner.z()&&integer(vaultCfg,"deckY")==abyss.deckY&&integer(vaultCfg,"arenaRadius")==radius&&sha(vaultRows).equals(digest(vaultCfg,"maskSha256")),"outer vault identity/signature");
  for(var line:new String(vaultRows,StandardCharsets.US_ASCII).split("\n")){if(line.isBlank()||line.startsWith("#"))continue;var q=line.split("\t");ok(q.length==4,"vault row");protectedCells.add(new BlockPos(Integer.parseInt(q[1]),Integer.parseInt(q[2]),Integer.parseInt(q[3])));}
  var cells=new ArrayList<Cell>();var seen=new HashSet<BlockPos>();int[] count=new int[8];
  for(var line:new String(rows,StandardCharsets.US_ASCII).split("\n")){if(line.isBlank()||line.startsWith("#"))continue;var q=line.split("\t",-1);ok(q.length==6,"bridge row");int sec=Integer.parseInt(q[0]);var b=new BlockPos(Integer.parseInt(q[1]),Integer.parseInt(q[2]),Integer.parseInt(q[3]));double dx=Math.abs(b.getX()+.5-inner.x()),dz=Math.abs(b.getZ()+.5-inner.z());boolean shell=q[4].equals("shell"),approach=q[4].equals("approach");ok(sec>=1&&sec<=8&&seen.add(b)&&cells.size()<MAX&&!protectedCells.contains(b)&&b.getY()>=inner.y()&&b.getY()<=roof&&(shell&&Math.max(dx,dz)<=inner.radius()+4&&(Math.max(dx,dz)>=inner.radius()-2||b.getY()>=roof-1)||approach&&Math.hypot(dx,dz)<=radius+8&&Math.max(dx,dz)>=inner.radius()-2),"unsigned/out-of-bounds or protected cell "+b);var state=parse(q[5]);ok(material(state),"unsupported cut material "+q[5]);ok(!abyss.sites.containsKey(AbyssPlan.key(b.getX(),b.getZ())),"moat column overlap "+b);cells.add(new Cell(sec,b,state,q[5]));count[sec-1]++;}
  ok(cells.size()>=8&&Arrays.stream(count).allMatch(n->n>0&&n<=2500),"section count invalid");cells.sort(Comparator.comparingInt(Cell::section).thenComparing((Cell c)->-c.pos.getY()).thenComparingLong(c->c.pos.asLong()));
  return new Plan(inner,outer,sig,outerSha,List.copyOf(cells),List.copyOf(gates),abyss);
 }
 private static Path configDir(RiftService r){return r.dir().resolve("arena-phase-bridge");}
 private static Receipt receipt(Path dir)throws IOException{var f=dir.resolve(RECEIPT);if(!Files.exists(f,LinkOption.NOFOLLOW_LINKS))return null;String[] q=new String(read(f,256),StandardCharsets.US_ASCII).strip().split("\t");ok(q.length==4&&q[2].matches("[0-9a-f]{64}")&&q[3].matches("[0-9a-f]{64}"),"invalid bridge receipt");int stage=Integer.parseInt(q[1]);ok(stage>=1&&stage<=3,"receipt stage");return new Receipt(Long.parseLong(q[0]),stage,q[2],q[3]);}
 private void writeReceipt(int stage)throws IOException{Path file=dir.resolve(RECEIPT),tmp=Files.createTempFile(dir,"bridge-",".tmp");try{Files.writeString(tmp,generation+"\t"+stage+"\t"+plan.maskSha+"\t"+plan.outerSha+"\n",StandardCharsets.US_ASCII);try(var c=FileChannel.open(tmp,StandardOpenOption.WRITE)){c.force(true);}Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}}
 private void validateReceipt(Receipt r)throws IOException{ok(r!=null&&r.generation==generation&&r.sha.equals(plan.maskSha)&&r.outerSha.equals(plan.outerSha),"stale or different bridge receipt");ok(sha(read(dir.resolve("phase-bridge-original-mask.tsv"),BYTES)).equals(plan.maskSha),"original cut snapshot drift");}
 private void poll(ServerLevel w){if(outerLease==null)outerLease=new ArenaLease(w,plan.outer);ready=outerLease.poll();}
 private void close(){if(outerLease!=null)outerLease.close();outerLease=null;ready=false;}
 private void checkWorld(ServerLevel w)throws IOException{ok(w!=null&&plan.outer.world().equals(w.dimension().identifier().toString()),"wrong arena dimension");}
 private void validatePhysical(ServerLevel w,boolean allowAir,boolean gateOpen)throws IOException{checkWorld(w);for(var c:plan.cells){ok(w.hasChunkAt(c.pos),"cut chunk unloaded");var b=w.getBlockState(c.pos);ok((b.equals(c.before)&&b.isCollisionShapeFullBlock(w,c.pos))||allowAir&&b.isAir(),"signed block drift "+c.pos);}
  for(var p:plan.gates)ok(w.hasChunkAt(p)&&(w.getBlockState(p).is(Blocks.IRON_BLOCK)||gateOpen&&w.getBlockState(p).isAir()),"protected victory gate drift "+p);
  for(var site:plan.abyss.sites.values())ok(plan.abyss.open(w,site),"signed open abyss drift "+site.column());
  for(var x:plan.abyss.landings){var q=new BlockPos(x.x(),plan.abyss.deckY,x.z());ok(w.hasChunkAt(q)&&w.getBlockState(q).equals(x.floor()),"signed safe deck drift "+q);}
 }
 private void prepare(ServerLevel w)throws IOException{ok(ready,"outer arena lease incomplete");validatePhysical(w,false,false);ok(receipt(dir)==null,"prior attempt has unreconciled journal");var snapshot=dir.resolve("phase-bridge-original-mask.tsv");byte[] exact=read(dir.resolve(MASK),BYTES);ok(sha(exact).equals(plan.maskSha),"mask changed during preload");Path tmp=Files.createTempFile(dir,"bridge-mask-",".tmp");try{Files.write(tmp,exact);try(var c=FileChannel.open(tmp,StandardOpenOption.WRITE)){c.force(true);}Files.move(tmp,snapshot,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp);}writeReceipt(1);prepared=true;cursor=0;sceneVerified=false;coldReconciled=false;LOG.log(System.Logger.Level.INFO,"PHASE_BRIDGE_PREPARED generation="+generation+" inner="+plan.inner.radius()+" outer="+plan.outer.radius()+" exactCells="+plan.cells.size());}
 private void remove(ServerLevel w,int target,int budget,boolean replay)throws IOException{checkWorld(w);int start=cursor;while(cursor<plan.cells.size()&&budget-->0){var c=plan.cells.get(cursor);if(c.section>target)break;var b=w.getBlockState(c.pos);ok(w.hasChunkAt(c.pos)&&(b.equals(c.before)||replay&&b.isAir()),"cut state drift "+c.pos);if(!b.isAir())ok(w.setBlock(c.pos,Blocks.AIR.defaultBlockState(),FLAGS,0)&&w.getBlockState(c.pos).isAir(),"cut write rejected "+c.pos);if(!replay)RiftEffects.fracture(w,c.pos,c.before,cursor);cursor++;}if(cursor>start&&(cursor==plan.cells.size()||plan.cells.get(cursor).section!=plan.cells.get(start).section))LOG.log(System.Logger.Level.INFO,"PHASE_BRIDGE_CUT completedThrough="+plan.cells.get(cursor-1).section+" removed="+cursor+"/"+plan.cells.size());}
 private void restore(ServerLevel w)throws IOException{checkWorld(w);validatePhysical(w,true,true);var area=new AABB(plan.inner.x()-plan.outer.radius()-9,plan.inner.y(),plan.inner.z()-plan.outer.radius()-9,plan.inner.x()+plan.outer.radius()+9,plan.inner.y()+72,plan.inner.z()+plan.outer.radius()+9);var bodies=w.getEntitiesOfClass(LivingEntity.class,area,e->e.isAlive());for(var c:plan.cells)if(w.getBlockState(c.pos).isAir()){var a=new AABB(c.pos);ok(bodies.stream().noneMatch(e->e.getBoundingBox().intersects(a)),"rollback occupied cell "+c.pos);}for(var c:plan.cells)if(w.getBlockState(c.pos).isAir())ok(w.setBlock(c.pos,c.before,FLAGS,0)&&w.getBlockState(c.pos).equals(c.before),"restore rejected "+c.pos);Files.deleteIfExists(dir.resolve(RECEIPT));Files.deleteIfExists(dir.resolve("phase-bridge-original-mask.tsv"));prepared=expanded=false;cursor=0;LOG.log(System.Logger.Level.INFO,"PHASE_BRIDGE_RESTORED cells="+plan.cells.size()+" generation="+generation);}
 private boolean allAir(ServerLevel w){return cursor==plan.cells.size()&&plan.cells.stream().allMatch(c->w.hasChunkAt(c.pos)&&w.getBlockState(c.pos).isAir());}
 // Called before normal tickBoss. No changes whatsoever without plan/receipt.
 static boolean beforeTick(RiftService r,ServerLevel w){var st=r.state();if(st==null||!st.official)return true;try{var dir=configDir(r);if(active==null){var p=load(dir,r.bossArena());if(p==null){ok(receipt(dir)==null&&!st.cooldowns.containsKey(KEY),"missing signed bridge for checkpoint");return true;}active=new ArenaPhaseBridge(p,st.generation,dir);}
  ok(active.generation==st.generation,"bridge belongs to another event");if(!active.ready)active.poll(w);ok(!active.outerLease.expired(),"outer chunk lease timed out");return true;
 }catch(Exception e){fail(r,"подготовка внешней арены",e);return false;}}
 static boolean begin(SealSceneDirector scene,ServerLevel w,ArenaConfig a,RiftMobs.Guardian g,long gen,List<ServerPlayer> players){var r=RiftService.get();try{var b=active;if(b!=null){ok(b.generation==gen&&same(a,b.plan.inner)&&r.state().official,"wrong natural scene identity");b.prepare(w);RiftEffects.recall(w,g,a);r.state().cooldowns.put(KEY,1L);ok(save(r),"scene checkpoint not saved");}return scene.begin(w,a,g,gen,players);}catch(Exception e){fail(r,"проверка границы и разрушаемых секций",e);return false;}}
 static SealSceneDirector.Result advance(SealSceneDirector scene,List<ServerPlayer> players,SealArenaPresentation p,SealVault v,ServerLevel w,RiftMobs.Guardian g){var r=RiftService.get();var b=active;try{if(b!=null&&b.prepared&&!b.expanded){int want=SealCollapseSchedule.targetRibs(scene.age()+1);b.remove(w,want,192,false);if(scene.age()>=520&&!b.sceneVerified){ok(b.allAir(w),"signed collapse incomplete at landing");b.validatePhysical(w,true,false);b.sceneVerified=true;}}
  var result=RoundStageHooks.advance(scene,players,p,v,w,g);if(b!=null&&b.prepared&&!b.expanded&&result!=SealSceneDirector.Result.ACTIVE&&result!=SealSceneDirector.Result.LANDED)return SealSceneDirector.Result.OBSTRUCTED;if(result==SealSceneDirector.Result.LANDED&&b!=null&&b.prepared&&!b.expanded){ok(b.allAir(w),"handoff without exact cut");b.validatePhysical(w,true,false);b.writeReceipt(2);b.expanded=true;set(ARENA,r,b.plan.outer);r.state().cooldowns.put(KEY,2L);ok(save(r),"outer checkpoint not saved");if(g!=null&&g.isAlive()){g.resetFallDistance();RiftEffects.landing(w,g.position());}LOG.log(System.Logger.Level.INFO,"PHASE_BRIDGE_HANDOFF generation="+b.generation+" radius="+b.plan.outer.radius()+" admitted="+players.size()+" cut="+b.cursor);}
  return result;
 }catch(Exception e){fail(r,"подтверждение обрушения",e);return SealSceneDirector.Result.OBSTRUCTED;}}
 static void onAttach(RiftService r,MinecraftServer s){if(active!=null)active.close();active=null;try{var dir=configDir(r);var rec=receipt(dir);if(rec==null){ok(r.state()==null||!r.state().cooldowns.containsKey(KEY),"checkpoint missing signed bridge receipt");return;}var st=r.state();ok(st!=null&&st.generation==rec.generation,"orphaned bridge receipt");var p=load(dir,r.bossArena());ok(p!=null,"original signed bridge required for recovery");var b=new ArenaPhaseBridge(p,st.generation,dir);b.validateReceipt(rec);active=b;b.prepared=true;b.expanded=rec.stage>=2;if(b.expanded){set(ARENA,r,p.outer);st.cooldowns.put(KEY,2L);}else st.cooldowns.put(KEY,1L);LOG.log(System.Logger.Level.INFO,"PHASE_BRIDGE_COLD_ATTACH stage="+rec.stage+" generation="+st.generation);}
 catch(Exception e){set(DAMAGE,r,true);set(PHASE,r,EventPhase.RECOVERY_REQUIRED);LOG.log(System.Logger.Level.ERROR,"PHASE_BRIDGE_COLD_REFUSED "+e.getMessage());}}
 static boolean beforeResume(RiftService r){var b=active;if(b==null||!b.prepared)return true;try{var w=r.bossWorld();if(!b.ready)b.poll(w);if(!b.ready){ok(!b.outerLease.expired(),"outer recovery chunks timed out");return false;}b.resuming=true;if(b.coldReconciled)return true;var rec=receipt(b.dir);b.validateReceipt(rec);b.validatePhysical(w,true,rec.stage==3);if(rec.stage>=2){b.cursor=0;while(b.cursor<b.plan.cells.size())b.remove(w,8,512,true);ok(b.allAir(w),"cold outer cut incomplete");b.expanded=true;set(ARENA,r,b.plan.outer);r.state().cooldowns.put(KEY,2L);}else{b.restore(w);r.state().bossPhase=2;r.state().cooldowns.remove(KEY);set(ARENA,r,b.plan.inner);LOG.log(System.Logger.Level.INFO,"PHASE_BRIDGE_COLD_REPLAY from phase III exact HP="+r.state().bossHealth);}b.coldReconciled=true;return true;}catch(Exception e){fail(r,"восстановление подписанной арены",e);return false;}}
 static void endResume(RiftService r){if(active!=null)active.resuming=false;}
 static boolean canNewAttempt(RiftService r){if(!Files.exists(configDir(r).resolve(RECEIPT),LinkOption.NOFOLLOW_LINKS))return true;LOG.log(System.Logger.Level.WARNING,"PHASE_BRIDGE_REFUSED new arena/attempt while signed cut remains; stop/recover first");return false;}
 static void onShutdown(RiftService r){if(active!=null)active.shutdown=true;}
 static void onRelease(RiftService r){if(active!=null){active.close();if(!active.prepared)active=null;}}
 static boolean afterRestore(RiftService r,ServerLevel w){var b=active;try{if(b==null){ok(receipt(configDir(r))==null,"unloaded signed bridge journal");return true;}if(!b.prepared)return true;if(b.shutdown||b.resuming&&b.expanded)return true;if(r.phase()==EventPhase.VICTORY_PROCESSING&&b.expanded&&r.state()!=null&&r.state().defeated){b.writeReceipt(3);LOG.log(System.Logger.Level.INFO,"PHASE_BRIDGE_VICTORY retains signed ruined chamber and outer gate");return true;}
  b.restore(w);set(ARENA,r,b.plan.inner);if(r.state()!=null)r.state().cooldowns.remove(KEY);return true;
 }catch(Exception e){fail(r,"откат подписанных блоков",e);return false;}}
}
