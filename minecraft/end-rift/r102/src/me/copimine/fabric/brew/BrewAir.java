package me.copimine.fabric.brew;

import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;

/** Sparse four-block air cells. Only loaded regions are sampled, no entities or world blocks are placed. */
public final class BrewAir {
 public static final int CELL=4,MAX_CELLS=384,MAX_MARKS=320,MAX_SOURCES=32;
 static final double EPS=.007;
 record Face(long pos,byte side){}
 record Film(int block,int amount){}
 record Edge(long from,byte dir){}
 record Gate(long until,boolean open){}
 static final class State{
  Map<Long,Double> cells=new HashMap<>();
  final LinkedHashMap<Face,Film> films=new LinkedHashMap<>();
  final Map<Edge,Gate> links=new HashMap<>();
  final Map<UUID,Long> symptoms=new HashMap<>(),cleanCooldown=new HashMap<>();
  final Map<UUID,Integer> fingerprints=new HashMap<>();
 }
 private static final Map<ServerLevel,State> worlds=new IdentityHashMap<>();
 private static final Direction[] DIRECTIONS=Direction.values();
 private static boolean dirty,registered; private static MinecraftServer active;
 static State state(ServerLevel w){return worlds.computeIfAbsent(w,k->new State());}
 static long cell(BlockPos p){return BlockPos.asLong(Math.floorDiv(p.getX(),4),Math.floorDiv(p.getY(),4),Math.floorDiv(p.getZ(),4));}
 static BlockPos center(long c){BlockPos p=BlockPos.of(c);return new BlockPos(p.getX()*4+2,p.getY()*4+2,p.getZ()*4+2);}
 static long neighbor(long k,Direction d){return BlockPos.of(k).relative(d).asLong();}
 public static double concentration(ServerLevel w,BlockPos p){State s=worlds.get(w);if(s==null)return 0;return s.cells.getOrDefault(cell(p),0.0);}
 public static double workRate(ServerLevel w,BlockPos p){return 1-.45*smooth(concentration(w,p)/.80);}
 public static double cropRejection(ServerLevel w,BlockPos p){return .62*smooth((concentration(w,p)-.09)/.70);}
 public static boolean skipCrop(ServerLevel w,BlockPos p,RandomSource random){double chance=cropRejection(w,p);return chance>0&&random.nextFloat()<chance;}
 static double smooth(double x){x=Math.clamp(x,0.,1.);return x*x*(3-2*x);}
 static boolean clear(ServerLevel w,BlockPos p){return w.hasChunkAt(p)&&w.getBlockState(p).getCollisionShape(w,p).isEmpty();}
 /** Cache links for 2 real server seconds to bound the number of loaded-block collision queries. */
 static boolean pass(State s,ServerLevel w,long k,Direction d,long now){Edge edge=new Edge(k,(byte)d.get3DDataValue());Gate g=s.links.get(edge);if(g!=null&&now<g.until)return g.open;
  BlockPos start=center(k);int sx=d.getStepX(),sy=d.getStepY(),sz=d.getStepZ();boolean yes=false;
  for(int u=-1;u<=1&&!yes;u+=2)for(int v=-1;v<=1&&!yes;v+=2){int ox,oy,oz;
   // For Y the cross cut is X/Z; for X it is Y/Z; for Z it is X/Y.
   if(sy!=0){ox=u;oy=0;oz=v;}else if(sx!=0){ox=0;oy=u;oz=v;}else{ox=u;oy=v;oz=0;}
   boolean ok=true;for(int j=0;j<=4&&ok;j++)ok=clear(w,start.offset(ox+sx*j,oy+sy*j,oz+sz*j));yes=ok;}
  s.links.put(edge,new Gate(now+40,yes));s.links.put(new Edge(neighbor(k,d),(byte)d.getOpposite().get3DDataValue()),new Gate(now+40,yes));return yes;
 }
 static void open(MinecraftServer server){if(server==active)return;worlds.clear();dirty=false;active=server;load(server);}
 public static void register(){if(registered)return;registered=true;ServerLifecycleEvents.SERVER_STARTED.register(BrewAir::open);ServerLifecycleEvents.SERVER_STOPPING.register(BrewAir::save);ServerLifecycleEvents.SERVER_STOPPED.register(server->{if(active==server){active=null;worlds.clear();dirty=false;}});}
 static boolean burning(BrewLabModule.Still t){return t.fuelTicks>0 && BrewLabModule.lit(t);}
 static boolean emitting(BrewLabModule.Still t){return t.commissioned&&(burning(t)||t.steamRate()>.03f);}
 static void add(Map<Long,Double> dst,long c,double n){if(n>0)dst.merge(c,n,Double::sum);}
 /** One-second authoritative step. Two rooms separated by a sealed block face do not exchange mass across it. */
 public static void step(BrewLabModule lab,MinecraftServer server){open(server);long now=server.getTickCount();if(now%20!=0)return;
  var byLevel=new IdentityHashMap<ServerLevel,List<BrewLabModule.Still>>();for(var t:lab.activeStillsSnapshot()){if(t!=null&&t.level!=null&&emitting(t)&&t.level.hasChunkAt(t.anchor()))byLevel.computeIfAbsent(t.level,q->new ArrayList<>()).add(t);}
  for(var w:server.getAllLevels()){State s=worlds.get(w);var sources=byLevel.getOrDefault(w,List.of());if(s==null&&sources.isEmpty())continue;if(s==null)s=state(w);
   if(s.cells.isEmpty()&&s.films.isEmpty()&&sources.isEmpty())continue;
   if(s.links.size()>4000||now%200==0)s.links.entrySet().removeIf(x->x.getValue().until<now);
   Map<Long,Double> next=new HashMap<>();
   for(var en:s.cells.entrySet()){long k=en.getKey();double v=en.getValue();BlockPos pos=center(k);
    if(!w.hasChunkAt(pos)){add(next,k,v*.91);continue;}
    boolean outside=w.canSeeSky(pos)&&BrewRoomManager.isOpenToSky(w,pos);double remaining=v*(outside?.84:.935),flux=remaining*.055;
    for(var d:DIRECTIONS){long to=neighbor(k,d);if(!pass(s,w,k,d,now))continue;double share=flux*(d==Direction.UP?1.50:d==Direction.DOWN?.70:1.);remaining-=share;add(next,to,share);}
    add(next,k,remaining);}
   int budget=Math.min(MAX_SOURCES,sources.size()),base=sources.size()>MAX_SOURCES?(int)Math.floorMod(now/20*MAX_SOURCES,sources.size()):0;for(int slot=0;slot<budget;slot++){var t=sources.get((base+slot)%sources.size());BlockPos at=t.anchor();var room=lab.roomManager().roomForAnchor(at);
    float vent=room==null?0:room.ventFactor,hot=Math.clamp(t.temperature,0f,1.35f),steam=Math.min(1.7f,t.steamRate());
    double emission=Math.min(.57,(.055+.16*hot+.13*steam+.045*Math.sqrt(Math.max(1,t.topo.vatCount())))*(burning(t)?1.0:.54));
    double filtered=t.topo.hasWaterScrubber()?.31:1.,flue=t.topo.hasOutdoorExhaust()?.40:1.;
    emission*=filtered*flue*(1-.46*Math.clamp(vent,0f,1f));
    BlockPos mouth=BrewFlues.leak(t);var flues=t.flues;
    if(flues.isEmpty()){add(next,cell(mouth),emission);add(next,cell(mouth.above()),emission*.24);}
    else{boolean exterior=flues.stream().anyMatch(cap->BrewRoomManager.isOpenToSky(w,cap.above()));add(next,cell(mouth),emission*(exterior?.09:.20));
         for(var cap:flues){var lip=cap.above();boolean out=BrewRoomManager.isOpenToSky(w,lip);double discharge=(out?.21:1.55)*emission/flues.size();add(next,cell(lip),discharge);add(next,cell(lip.above()),discharge*.28);
              if(!out){double reserve=concentration(w,lip);if(reserve>.04){int deposit=2+(int)Math.round(8*Math.min(1.,reserve));for(var side:Direction.Plane.HORIZONTAL){
               var wall=cap.relative(side);if(w.getBlockState(wall).isSolidRender())mark(s,w,wall,side.getOpposite(),deposit);
               var p=cap;for(int back=1;back<=4;back++){p=p.below();if(w.getBlockState(p).isSolidRender()&&clear(w,p.relative(side)))mark(s,w,p,side,deposit);}}
               for(int j=1;j<=7;j++){var ceil=lip.above(j);if(w.getBlockState(ceil).isSolidRender()){mark(s,w,ceil,Direction.DOWN,deposit);for(var side:Direction.Plane.HORIZONTAL)mark(s,w,ceil.relative(side),Direction.DOWN,Math.max(1,deposit/2));break;}}}}}}
    if(flues.isEmpty()||!flues.stream().allMatch(cap->BrewRoomManager.isOpenToSky(w,cap.above()))){double nearLip=concentration(w,mouth);if(nearLip>.04&&t.mouth!=null){
        var wall=t.mouth.pos();for(var p:new BlockPos[]{wall,wall.above(),wall.below(),wall.east(),wall.west(),wall.north(),wall.south()})mark(s,w,p,t.mouth.face(),2+(int)(nearLip*6));}}

    if(t.topo.hasOutdoorExhaust()&&room!=null&&!room.exhausts.isEmpty())for(int i=0;i<Math.min(3,room.exhausts.size());i++)if(room.exhaustTypes.get(i)==BrewGraph.EXHAUST_OUTDOOR){var ep=room.exhausts.get(i).above();if(w.hasChunkAt(ep))add(next,cell(ep),emission*.36);}
    double near=s.cells.getOrDefault(cell(mouth),0.)+emission*.5;if(near>.12)deposit(s,w,t,Math.min(1.,near),now);
   }
   next.entrySet().removeIf(x->x.getValue()<EPS);next.replaceAll((k,v)->Math.min(1.,v));
   if(next.size()>MAX_CELLS){var sorted=next.entrySet().stream().sorted(Map.Entry.<Long,Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).limit(MAX_CELLS).toList();next=new HashMap<>();for(var e:sorted)next.put(e.getKey(),e.getValue());}
   if(!s.cells.equals(next))dirty=true;s.cells=next;
   if(now%80==0)s.films.entrySet().removeIf(e->{BlockPos p=BlockPos.of(e.getKey().pos);if(!w.hasChunkAt(p))return false;boolean stale=BuiltInRegistries.BLOCK.getId(w.getBlockState(p).getBlock())!=e.getValue().block;if(stale)dirty=true;return stale;});
   for(ServerPlayer p:w.players())updatePlayer(s,w,p,now);if(now%400==0){Set<UUID> connected=new HashSet<>();for(var p:w.players())connected.add(p.getUUID());s.symptoms.keySet().retainAll(connected);s.cleanCooldown.keySet().retainAll(connected);s.fingerprints.keySet().retainAll(connected);}
  }if(now%400==0)save(server);
 }
 static void mark(State s,ServerLevel w,BlockPos pos,Direction face,int increment){if(!w.hasChunkAt(pos)||!clear(w,pos.relative(face)))return;BlockState bs=w.getBlockState(pos);if(!bs.isSolidRender())return;
  Face k=new Face(pos.asLong(),(byte)face.get3DDataValue());Film old=s.films.get(k);int kind=BuiltInRegistries.BLOCK.getId(bs.getBlock());if(old==null&&s.films.size()>=MAX_MARKS)return;
  int original=old==null||old.block!=kind?0:old.amount;int n=Math.min(100,original+increment);if(n==original)return;s.films.put(k,new Film(kind,n));dirty=true;}
 static void deposit(State s,ServerLevel w,BrewLabModule.Still t,double value,long now){int growth=Math.max(2,(int)Math.round(7*value));BlockPos at=t.anchor();
  // Prefer existing full faces on the casing and actual surrounding blocks. No block writes, never replace authored material.
  var shell=t.topo.shell();if(!shell.isEmpty()){int i=(int)Math.floorMod(now/20+at.asLong(),shell.size());BlockPos q=shell.get(i);for(Direction f:DIRECTIONS)if(f!=Direction.DOWN)mark(s,w,q,f,growth+1);}
  int r=1+(int)Math.floorMod(now/20+at.asLong(),5);int rot=(int)Math.floorMod(now/20+at.getX(),4);Direction outward=dir4(rot);BlockPos foot=at.relative(outward,r);
  for(int dy=2;dy>=-3;dy--){BlockPos q=foot.offset(0,dy,0);if(!w.hasChunkAt(q))break;if(w.getBlockState(q).isSolidRender()&&clear(w,q.above())){mark(s,w,q,Direction.UP,growth);break;}}
  for(int y=1;y<=4;y++){BlockPos ray=at.above(y);for(int n=1;n<=6;n++){BlockPos q=ray.relative(outward,n);if(!w.hasChunkAt(q))break;if(w.getBlockState(q).isSolidRender()){mark(s,w,q,outward.getOpposite(),growth+1);break;}}}
  for(int h=2;h<=8;h++){BlockPos q=at.above(h);if(!w.hasChunkAt(q))break;if(w.getBlockState(q).isSolidRender()){mark(s,w,q,Direction.DOWN,growth);break;}}
 }
 static Direction dir4(int n){return switch(n){case 0->Direction.NORTH;case 1->Direction.EAST;case 2->Direction.SOUTH;default->Direction.WEST;};}
 public static int filmAt(ServerLevel w,BlockPos p,Direction d){State s=worlds.get(w);Film f=s==null?null:s.films.get(new Face(p.asLong(),(byte)d.get3DDataValue()));return f==null?0:f.amount;}
 public static boolean clean(ServerPlayer p,ServerLevel w,BlockHitResult h,InteractionHand hand){
  if(!p.getItemInHand(hand).is(Items.BRUSH)||p.isSpectator()||!p.mayBuild()||!w.mayInteract(p,h.getBlockPos())||!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return false;
  BlockPos q=h.getBlockPos();if(p.distanceToSqr(Vec3.atCenterOf(q))>25||!w.hasChunkAt(q))return false;
  Vec3 at=Vec3.atCenterOf(q).add(h.getDirection().getStepX()*.491,h.getDirection().getStepY()*.491,h.getDirection().getStepZ()*.491);
  var aim=w.clip(new ClipContext(p.getEyePosition(),at,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));if(aim.getType()!=HitResult.Type.BLOCK||!aim.getBlockPos().equals(q)||aim.getDirection()!=h.getDirection())return false;
  State s=worlds.get(w);if(s==null)return false;Face f=new Face(q.asLong(),(byte)h.getDirection().get3DDataValue());Film v=s.films.get(f);if(v==null)return false;
  if(BuiltInRegistries.BLOCK.getId(w.getBlockState(q).getBlock())!=v.block){s.films.remove(f);dirty=true;return false;}
  long now=w.getGameTime();if(now<s.cleanCooldown.getOrDefault(p.getUUID(),0L))return true;s.cleanCooldown.put(p.getUUID(),now+10L);
  int n=Math.max(0,v.amount-25);if(n==0)s.films.remove(f);else s.films.put(f,new Film(v.block,n));dirty=true;
  w.playSound(null,q,SoundEvents.BRUSH_GENERIC,SoundSource.BLOCKS,.58f,1f);var hit=h.getLocation();w.sendParticles(ParticleTypes.ASH,hit.x,hit.y,hit.z,5,.08,.08,.08,.012);if(n==0)p.getItemInHand(hand).hurtAndBreak(1,p,hand);return true;}
 public static void replaced(ServerLevel w,BlockPos pos,BlockState old,BlockState next){if(old==null||old.getBlock()==next.getBlock())return;State s=worlds.get(w);if(s==null||s.films.isEmpty())return;for(var d:DIRECTIONS)if(s.films.remove(new Face(pos.asLong(),(byte)d.get3DDataValue()))!=null)dirty=true;}
 static final int[][] PUFF_PROBES={{0,0,0},{-1,1,-1},{1,1,1},{-1,0,1},{1,0,-1},{0,1,0},{0,-1,0},{-2,0,0}};
 static boolean visible(ServerLevel w,ServerPlayer p,Vec3 q){return w.clip(new ClipContext(p.getEyePosition(),q,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS;}
 static void updatePlayer(State s,ServerLevel w,ServerPlayer p,long now){double raw=concentration(w,p.blockPosition()),x=raw*(BrewPalette.isMaskItem(p.getItemBySlot(EquipmentSlot.HEAD))?.25:1);
  if(!p.isCreative()&&!p.isSpectator()&&p.isAlive()&&x>.28&&now>=s.symptoms.getOrDefault(p.getUUID(),0L)&&me.copimine.fabric.auth.AuthModule.isAuthenticated(p)){
   if(w.getRandom().nextDouble()<(.07+.32*x)){var e=switch(w.getRandom().nextInt(x>.63?3:2)){case 0->MobEffects.WEAKNESS;case 1->MobEffects.SLOWNESS;default->MobEffects.NAUSEA;};
    p.addEffect(new MobEffectInstance(e,40+(int)(40*x),0,true,false,true));s.symptoms.put(p.getUUID(),now+480L+w.getRandom().nextInt(481));}}
  if(now%40!=0||!ServerPlayNetworking.canSend(p,BrewAirFrame.ID))return;
  List<BrewAirFrame.Mark> marks=new ArrayList<>();List<BrewAirFrame.Puff> puffs=new ArrayList<>();Vec3 eye=p.getEyePosition();var pp=p.blockPosition();
  int casts=0;for(var e:s.films.entrySet()){if(marks.size()>=BrewAirFrame.MARKS||casts>=86)break;var k=e.getKey();BlockPos q=BlockPos.of(k.pos);if(!w.hasChunkAt(q)||q.distSqr(pp)>17*17)continue;
   var d=Direction.from3DDataValue(k.side);Vec3 front=Vec3.atCenterOf(q).add(d.getStepX()*.526,d.getStepY()*.526,d.getStepZ()*.526);
   if(eye.subtract(front).dot(new Vec3(d.getStepX(),d.getStepY(),d.getStepZ()))<=0)continue;casts++;if(!visible(w,p,front))continue;Film f=e.getValue();marks.add(new BrewAirFrame.Mark(k.pos,k.side,(byte)Math.clamp((f.amount+13)/14,1,7),f.block));}
  // Quantized cells can be half shell and half open room. Never drop a real cloud just because
  // its mathematical centre falls inside copper (nor draw a cloud on the other side of a wall).
  int rays=0;var cells=s.cells.entrySet().stream().filter(e->e.getValue()>=.028)
    .sorted(Comparator.comparingDouble(e->center(e.getKey()).distSqr(pp))).toList();
  for(var e:cells){if(puffs.size()>=BrewAirFrame.PUFFS||rays>=72)break;BlockPos c=center(e.getKey());if(c.distSqr(pp)>14*14)break;
   for(var ofs:PUFF_PROBES){var q=c.offset(ofs[0],ofs[1],ofs[2]);if(!clear(w,q))continue;if(++rays>72)break;
    if(visible(w,p,Vec3.atCenterOf(q))){puffs.add(new BrewAirFrame.Puff(q.asLong(),(byte)Math.round(100*e.getValue())));break;}}
  }
  int concentration=(int)Math.round(100*raw);var frame=new BrewAirFrame(w.dimension().identifier().toString(),concentration,List.copyOf(marks),List.copyOf(puffs));
  if(concentration==0&&marks.isEmpty()&&puffs.isEmpty()&&!s.fingerprints.containsKey(p.getUUID()))return;
  int hash=frame.hashCode();Integer previous=s.fingerprints.put(p.getUUID(),hash);if(now%120==0||!Objects.equals(previous,hash))ServerPlayNetworking.send(p,frame);
 }
 static Path ledger(MinecraftServer s){return s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-workshop-air-v1.tsv");}
 static void save(MinecraftServer srv){if(!dirty)return;Path p=ledger(srv);StringBuilder b=new StringBuilder("CM_AIR_V1\n");for(var e:worlds.entrySet()){String dim=e.getKey().dimension().identifier().toString();var s=e.getValue();for(var c:s.cells.entrySet())b.append("A\t").append(dim).append('\t').append(c.getKey()).append('\t').append(Math.round(c.getValue()*10000)).append('\n');
  for(var m:s.films.entrySet()){var v=m.getValue();var block=BuiltInRegistries.BLOCK.byId(v.block);var name=BuiltInRegistries.BLOCK.getKey(block);b.append("F\t").append(dim).append('\t').append(m.getKey().pos).append('\t').append(m.getKey().side).append('\t').append(name).append('\t').append(v.amount).append('\n');}}
  try{Files.createDirectories(p.getParent());Path t=p.resolveSibling(p.getFileName()+".tmp");Files.writeString(t,b,StandardCharsets.UTF_8);try{Files.move(t,p,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException ex){Files.move(t,p,StandardCopyOption.REPLACE_EXISTING);}dirty=false;}catch(Exception ex){System.err.println("[CopiMine] unable to save workshop air: "+ex.getClass().getSimpleName());}}
 static void load(MinecraftServer srv){Path p=ledger(srv);if(!Files.isRegularFile(p))return;Map<String,ServerLevel> levels=new HashMap<>();for(var w:srv.getAllLevels())levels.put(w.dimension().identifier().toString(),w);
  try{if(Files.size(p)>1_000_000L)return;for(String line:Files.readAllLines(p,StandardCharsets.UTF_8)){String[] a=line.split("\\t");if(a.length<4||!levels.containsKey(a[1]))continue;try{State s=state(levels.get(a[1]));long k=Long.parseLong(a[2]);
    if(a[0].equals("A")&&s.cells.size()<MAX_CELLS){int v=Integer.parseInt(a[3]);if(v>0&&v<=10000)s.cells.put(k,v/10000.);}
    if(a[0].equals("F")&&a.length==6&&s.films.size()<MAX_MARKS){byte d=Byte.parseByte(a[3]);int amount=Integer.parseInt(a[5]);var name=net.minecraft.resources.Identifier.tryParse(a[4]);if(name!=null&&BuiltInRegistries.BLOCK.containsKey(name)&&d>=0&&d<=5&&amount>0&&amount<=100)s.films.put(new Face(k,d),new Film(BuiltInRegistries.BLOCK.getId(BuiltInRegistries.BLOCK.getValue(name)),amount));}
   }catch(NumberFormatException ignored){}}}catch(Exception ex){System.err.println("[CopiMine] unable to load workshop air: "+ex.getClass().getSimpleName());}}
}
