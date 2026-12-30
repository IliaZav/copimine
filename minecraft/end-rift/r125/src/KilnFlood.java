package me.copimine.fabric.event;
import net.minecraft.core.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;import java.util.*;
/** Two connected fronts from actual clipped landing positions. Existing refuge cells, the core and structures stay dry. */
final class KilnFlood{
 static InfernoGeometry.Plan plan;static List<Set<Integer>> seen=List.of(new HashSet<>(),new HashSet<>());
 static List<Map<Integer,Double>> cost=List.of(new HashMap<>(),new HashMap<>());
 static List<PriorityQueue<Integer>> front=List.of(new PriorityQueue<>(Comparator.<Integer>comparingDouble(i->cost.get(0).getOrDefault(i,0.)).thenComparingInt(i->i)),new PriorityQueue<>(Comparator.<Integer>comparingDouble(i->cost.get(1).getOrDefault(i,0.)).thenComparingInt(i->i)));
 static long hash(long k){k=(k^(k>>>30))*0xbf58476d1ce4e5b9L;k=(k^(k>>>27))*0x94d049bb133111ebL;return k^(k>>>31);}
 static double r(long k){return (hash(k)>>>11)*0x1.0p-53;}
 static long seed(int x,int z){return ((long)x*0x9E3779B97F4A7C15L)^((long)z*0xC2B2AE3D27D4EB4FL)^(ForgeChains.serial*9817L);}
 // Correlated, deterministic frontier jitter keeps a connected stream without the BFS row sweep.
 static double resistance(int i){var g=plan.grid();double x=g.cx(i),z=g.cz(i);return .42+.43*r(seed(g.x(i),g.z(i)))+.58*(.5+.5*Math.sin(x*.45+Math.cos(z*.27)*1.9+ForgeChains.serial))+.31*(.5+.5*Math.cos(z*.38+x*.18));}
 // A spatially jittered one-to-three-block-radius island; no alternating rows and no new dangerous cells outside the native flood.
 static boolean island(BlockPos p){int bx=Math.floorDiv(p.getX(),6),bz=Math.floorDiv(p.getZ(),6);for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){long k=seed(bx+dx,bz+dz);if(r(k+13)<.18)continue;double x=(bx+dx)*6+1+4*r(k+7),z=(bz+dz)*6+1+4*r(k+11),rad=1.05+.47*r(k+17);double sx=p.getX()+.5-x,sz=p.getZ()+.5-z;double angle=Math.atan2(sz,sx);if(Math.hypot(sx,sz)<rad*(.82+.20*Math.sin(angle*3+r(k+19)*Math.PI*2)))return true;}return false;}

 static final Set<BlockPos> covered=new HashSet<>();static long begin,last,deadline;static int target,legal,lastMark;static final int[] DX={1,0,-1,0},DZ={0,1,0,-1};
 static void clear(){plan=null;for(var q:front)q.clear();for(var s:seen)s.clear();for(var s:cost)s.clear();covered.clear();begin=last=deadline=-1;target=legal=lastMark=0;}
 static BlockPos cell(int i){if(i<0||!plan.legal().get(i)||plan.safe().get(i)||plan.grid().underCore(i))return null;var g=plan.grid();int f=g.floor()[i];if(f==Integer.MIN_VALUE||f%16!=0)return null;return new BlockPos(g.x(i),f/16,g.z(i));}
 static boolean ready(ServerLevel w,int i){var p=cell(i);if(p==null||!w.hasChunkAt(p)||FurnaceLease.owned(w,p))return false;
 if(!w.getBlockState(p).isAir()&&!CalderaLakes.claimed(w,p))return false;return w.getBlockState(p.below()).isFaceSturdy(w,p.below(),Direction.UP);}
 static void deposit(int side,Vec3 at){var w=ForgeChains.world;if(side<0||side>1||w==null||CalderaDuel.plan==null||!LongKiln.live(side))return;if(plan==null){plan=CalderaDuel.plan;begin=w.getGameTime();deadline=(side==0?65:0)+LongKiln.from[side]+LongKiln.STREAM;legal=plan.legal().cardinality();target=(legal+1)/2;CalderaDuel.LOG.info("KILN_FLOOD_START serial={} walkable={} half={} refuge={}",ForgeChains.serial,legal,target,plan.safe().cardinality());}
 // Only actually placed cells under the jet or the thrown cluster's true landing contribute. Crossing a dry path in midair is legitimate for a physical projectile; surface propagation never crosses the path.
 var g=plan.grid();int added=0;for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++){int i=g.at(at.x+dx,at.z+dz);if(!ready(w,i))continue;var p=cell(i);if(Math.abs(p.getY()-at.y)>1.3||!CalderaLakes.claimed(w,p))continue;if(seen.get(side).add(i)){cost.get(side).put(i,Math.hypot(g.cx(i)-at.x,g.cz(i)-at.z)*.65);front.get(side).add(i);added++;}}
 CalderaDuel.LOG.info("KILN_FLOOD_SEED side={} wet={} at={}",side,added,at);}
 static void advance(){var w=ForgeChains.world;if(plan==null||w==null||!LongKiln.active())return;long now=w.getGameTime();if(last>=0&&now-last<10)return;last=now;
 long until=deadline;long finish=Math.max(begin+1,until-30);double frac=Math.clamp((double)(now-begin)/(finish-begin),0,1);int want=Math.min(target,(int)Math.ceil(target*frac));if(covered.size()>=want)return;
 var batch=new LinkedHashMap<BlockPos,Character>();int spins=0;while(covered.size()+batch.size()<want&&spins++<600&&(front.get(0).size()+front.get(1).size()>0)){int side=spins%2;if(front.get(side).isEmpty())side=1-side;int i=front.get(side).remove();if(!ready(w,i))continue;var p=cell(i);var g=plan.grid();
 int off=Math.floorMod(ForgeChains.serial+side,4);for(int k=0;k<4;k++){int dir=(off+k)%4;int j=g.at(g.x(i)+DX[dir],g.z(i)+DZ[dir]);if(j>=0&&!seen.get(side).contains(j)&&ready(w,j)&&Math.abs(g.floor()[j]-g.floor()[i])<=16){seen.get(side).add(j);cost.get(side).put(j,cost.get(side).getOrDefault(i,0.)+resistance(j));front.get(side).add(j);}}
 if(covered.contains(p)||batch.containsKey(p))continue;if(CalderaLakes.claimed(w,p)){CalderaLakes.owned.merge(p,until,Math::max);covered.add(p);continue;}batch.put(p,island(p)?'M':'L');}
 CalderaLakes.grow(w,batch,until);for(var p:batch.keySet())if(CalderaLakes.claimed(w,p)){covered.add(p);if(batch.get(p)=='M'){
 w.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,net.minecraft.world.level.block.Blocks.MAGMA_BLOCK.defaultBlockState()),p.getX()+.5,p.getY()+.8,p.getZ()+.5,5,.25,.16,.25,.05);
 w.sendParticles(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME,p.getX()+.5,p.getY()+.8,p.getZ()+.5,3,.18,.12,.18,.025);
 }}
 int mark=target==0?0:4*covered.size()/target;if(mark>lastMark){lastMark=mark;CalderaDuel.LOG.info("KILN_FLOOD_COVER serial={} fraction={} cells={} walkable={} originalProtected={}",ForgeChains.serial,mark,covered.size(),legal,plan.safe().cardinality());}}
}
