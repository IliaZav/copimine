package me.copimine.fabric.event;
import java.util.*;import java.nio.file.*;import java.io.*;import java.nio.ByteBuffer;import java.nio.channels.FileChannel;import java.nio.charset.StandardCharsets;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.server.MinecraftServer;import net.minecraft.world.level.Level;import net.minecraft.world.level.block.state.BlockState;
/** Only previously paid, occupied *furnace lease* cells whose signed prior is air.
 * The bridge's own shell/roof, preserved map blocks and containers are never borrowed.
 * WAL stores checked indices, not user-supplied block states/coordinates. */
public final class WallFall{
 static final String FILE="transition-wall-fall-v1.wal";
 static final int BEGIN=274,END=474;
 static final class State{
  final FurnaceLease.Plan forge; final ArenaPhaseBridge.Plan bridge;final ServerLevel level;final long generation;
  final ArrayList<FurnaceLease.Cell> order=new ArrayList<>();final Set<BlockPos> owned=new HashSet<>();int at;boolean capture,recoveryPending;
  State(FurnaceLease.Plan f,ArenaPhaseBridge.Plan b,ServerLevel w,long g){forge=f;bridge=b;level=w;generation=g;}
 }
 static State live;
 static void yes(boolean v,String s)throws IOException{if(!v)throw new IOException("furnace wall collapse: "+s);}
 static Path path(FurnaceLease.Plan p){return p.dir().resolve(FILE);}
 static byte[] ascii(String s){return s.getBytes(StandardCharsets.US_ASCII);}
 static int sector(BlockPos p,ArenaConfig a){double dx=p.getX()+.5-a.x(),dz=p.getZ()+.5-a.z();return Math.floorMod((int)Math.floor((Math.atan2(dz,dx)+Math.PI/8)/(Math.PI/4)),8);}
 static boolean eligible(FurnaceLease.Cell c,Set<BlockPos> bridge,ArenaConfig a){BlockPos p=c.pos();
  return c.prior().isAir()&&!c.hot().isAir()&&p.getY()>=Math.floor(a.y())+3&&Math.max(Math.abs(p.getX()+.5-a.x()),Math.abs(p.getZ()+.5-a.z()))>=a.radius()-5&&!bridge.contains(p);
 }
 static State make(FurnaceLease.Plan f,ServerLevel w,long g,BitSet bits,boolean recovering)throws IOException{
  yes(f!=null&&w!=null&&g>0&&f.arena().world().equals(w.dimension().identifier().toString()),"world/plan");
  var b=ArenaPhaseBridge.load(f.dir().getParent().resolve("arena-phase-bridge"),f.arena());yes(b!=null,"missing signed bridge");
  var forbidden=new HashSet<BlockPos>();for(var cell:b.cells())forbidden.add(cell.pos());forbidden.addAll(b.gates());
  var s=new State(f,b,w,g);yes(f.rows().size()<=100000&&bits.length()<=f.rows().size(),"size");
  for(int i=0;i<f.rows().size();i++){var c=f.rows().get(i);if(recovering&&!bits.get(i))continue;
   boolean valid=eligible(c,forbidden,f.arena());
   if(recovering)yes(valid,"WAL names ineligible cell");if(!valid)continue;
   var pos=c.pos();if(!recovering){
    yes(w.hasChunkAt(pos),"unloaded signed cell before capture");
    if(!w.getBlockState(pos).equals(c.hot()))continue;
    yes(w.getBlockEntity(pos)==null,"block entity before capture");bits.set(i);
   }
   s.order.add(c);s.owned.add(pos);
  }
  s.order.sort(Comparator.comparingInt((FurnaceLease.Cell c)->sector(c.pos(),f.arena()))
   .thenComparingInt(c->-c.pos().getY()).thenComparingInt(c->c.pos().getX()).thenComparingInt(c->c.pos().getZ()));
  return s;
 }
 static String payload(State s,BitSet bits){return "1\n"+s.generation+"\n"+s.forge.arena().world()+"\n"+s.forge.hash()+"\n"+s.bridge.maskSha()+"\n"+s.bridge.outerSha()+"\n"+Base64.getEncoder().encodeToString(bits.toByteArray())+"\n";}
 static void dirSync(Path d)throws IOException{if(java.io.File.separatorChar!='\\')try(FileChannel ch=FileChannel.open(d,StandardOpenOption.READ)){ch.force(true);}}
 static void persist(State s,BitSet bits)throws IOException{
  var wal=path(s.forge);yes(!Files.exists(wal,LinkOption.NOFOLLOW_LINKS),"WAL already exists");String p=payload(s,bits);byte[] bytes=ascii(p+ArenaPhaseBridge.sha(ascii(p))+"\n");
  var tmp=Files.createTempFile(wal.getParent(),".wall-fall-",".tmp");
  try{try(var ch=FileChannel.open(tmp,StandardOpenOption.WRITE)){var buf=ByteBuffer.wrap(bytes);while(buf.hasRemaining())ch.write(buf);ch.force(true);}
   Files.move(tmp,wal,StandardCopyOption.ATOMIC_MOVE);dirSync(wal.getParent());
  }finally{Files.deleteIfExists(tmp);}
 }
 public static void capture(ServerLevel w,long g,FurnaceLease.Plan f)throws IOException{
  if(f==null||!FurnaceLease.leased)return;yes(live==null&&FurnaceLease.generation==g,"active generation mismatch");
  var bits=new BitSet();var s=make(f,w,g,bits,false);if(s.order.isEmpty())return;
  persist(s,bits);s.capture=true;live=s;
  System.out.println("R121_WALL_FALL_CAPTURE cells="+s.order.size()+" generation="+g);
 }
 public static boolean replacement(ServerLevel w,BlockPos p,BlockState prior,int flags){
  var s=live;if(s!=null&&s.capture&&s.level==w&&s.owned.contains(p)&&prior.isAir())return true; // committed to side WAL, restoration owned by that CAS path
  return w.setBlock(p,prior,flags);
 }
 public static void seal(){if(live!=null)live.capture=false;}
 public static boolean owns(boolean nativeOwner,Level level,BlockPos p){var s=live;return nativeOwner||s!=null&&s.level==level&&s.owned.contains(p);}
 static void remove(State s,int target,boolean cold)throws IOException{
  // Validate this entire batch before clearing its first block. The ordinary live path never loads new chunks.
  for(int i=s.at;i<target;i++){var c=s.order.get(i);var p=c.pos();
   if(cold&&!s.level.hasChunkAt(p))s.level.getChunk(p.getX()>>4,p.getZ()>>4);
   yes(s.level.hasChunkAt(p),"missing chunk "+p.toShortString());
   var a=s.level.getBlockState(p);yes(s.level.getBlockEntity(p)==null&&(a.equals(c.prior())||a.equals(c.hot())),"foreign block "+p.toShortString());
  }
  while(s.at<target){var c=s.order.get(s.at);var p=c.pos();if(!s.level.getBlockState(p).equals(c.prior())){
   yes(s.level.setBlock(p,c.prior(),FurnaceLease.FLAGS)&&s.level.getBlockState(p).equals(c.prior()),"failed CAS "+p.toShortString());
   }s.at++;}
 }
 static void finish(State s)throws IOException{
  s.level.getChunkSource().save(true);yes(Files.deleteIfExists(path(s.forge)),"WAL not found at commit");dirSync(s.forge.dir());live=null;
  System.out.println("R121_WALL_FALL_COMPLETE cells="+s.at+" generation="+s.generation);
 }
 public static void beat(ServerLevel w,int age)throws IOException{
  var s=live;if(s==null)return;yes(w==s.level&&RiftService.get().state().generation==s.generation,"wrong active generation");
  int wanted=(int)(((long)s.order.size()*Math.clamp(age-BEGIN,0,END-BEGIN))/(END-BEGIN));if(wanted<=s.at)return;
  int old=s.at;remove(s,wanted,false);if(s.at==s.order.size()||old*8/s.order.size()!=s.at*8/s.order.size())
    System.out.println("R121_WALL_FALL_PROGRESS authoredAge="+age+" removed="+s.at+" total="+s.order.size());
  if(s.at==s.order.size())finish(s);
 }
 public static void restore(RiftService r,ServerLevel w)throws IOException{
  var s=live;if(s==null)return;yes(w==s.level,"restore dimension");s.capture=false;remove(s,s.order.size(),true);finish(s);
 }
 public static void recover(RiftService r,MinecraftServer server)throws IOException{
  Path d=FurnaceLease.dir(r),wal=d.resolve(FILE);
  if(live!=null&&live.level.getServer()==server){var pending=live;if(pending.recoveryPending){remove(pending,pending.order.size(),true);finish(pending);}return;}live=null;
  if(!Files.exists(wal,LinkOption.NOFOLLOW_LINKS))return;yes(Files.isRegularFile(wal,LinkOption.NOFOLLOW_LINKS)&&Files.size(wal)<50000,"invalid WAL");
  String[] rows=new String(ArenaPhaseBridge.read(wal,50000),StandardCharsets.US_ASCII).split("\n",-1);
  yes(rows.length==9&&rows[0].equals("1")&&rows[8].isEmpty(),"WAL shape");String data=String.join("\n",Arrays.copyOf(rows,7))+"\n";
  yes(rows[7].equals(ArenaPhaseBridge.sha(ascii(data))),"WAL checksum");long g=Long.parseLong(rows[1]);var f=FurnaceLease.load(d,r.arena());
  yes(f!=null&&rows[2].equals(f.arena().world())&&rows[3].equals(f.hash())&&r.state()!=null&&r.state().generation==g,"WAL source or generation changed");
  ServerLevel w=null;for(var candidate:server.getAllLevels())if(candidate.dimension().identifier().toString().equals(rows[2]))w=candidate;
  var bits=BitSet.valueOf(Base64.getDecoder().decode(rows[6]));var s=make(f,w,g,bits,true);
  yes(rows[4].equals(s.bridge.maskSha())&&rows[5].equals(s.bridge.outerSha())&&payload(s,bits).equals(data),"WAL map binding");s.recoveryPending=true;live=s;
  remove(s,s.order.size(),true);finish(s);
 }
 private WallFall(){}
}
