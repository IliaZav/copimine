package me.copimine.fabric.brew;
import java.util.*;import net.minecraft.core.*;import net.minecraft.world.level.Level;import net.minecraft.world.level.block.state.BlockState;
/** Individually recognised non-branching smoke lines starting at a real bank casing. Up to 18
 * installed wall pieces and two elbows, terminated by a vent grate with free headroom. */
public final class BrewFlues{
 private BrewFlues(){}
 public record Run(List<BlockPos> shaft,BlockPos cap){}
 public static boolean shaft(BlockState s){var id=BrewGraph.blockPath(s);return id.equals("deepslate_brick_wall")||id.equals("polished_blackstone_brick_wall")||id.equals("nether_brick_wall")||id.equals("tuff_brick_wall");}
 static boolean cap(Level w,BlockPos p){return w.hasChunkAt(p.above())&&BrewGraph.blockPath(w.getBlockState(p)).endsWith("copper_grate")&&w.getBlockState(p.above()).getCollisionShape(w,p.above()).isEmpty();}
 public static List<Run> routes(Level w,Collection<BlockPos> vats,Collection<BlockPos> shell){TreeMap<BlockPos,Run> done=new TreeMap<>();Set<BlockPos> starts=new HashSet<>();Set<BlockPos> cover=new HashSet<>(shell);
  for(var v:vats)for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){var base=v.offset(dx,0,dz);for(int y=1;y<=4;y++){var p=base.above(y);if(!w.hasChunkAt(p))break;if(shaft(w.getBlockState(p))){starts.add(p);break;}if(!cover.contains(p))break;}}
  for(var first:starts){ArrayList<BlockPos> path=new ArrayList<>(18);Set<BlockPos> seen=new HashSet<>();seen.add(first.below());BlockPos p=first;Direction last=Direction.UP;int elbows=0;
   while(path.size()<18&&seen.add(p)){path.add(p.immutable());var above=p.above();if(w.hasChunkAt(above)&&cap(w,above)){var r=new Run(List.copyOf(path),above.immutable());done.merge(above,r,(a,b)->a.shaft.size()>=b.shaft.size()?a:b);break;}
    Direction next=null;boolean amb=false;for(var d:Direction.values()){if(d==Direction.DOWN)continue;var q=p.relative(d);if(seen.contains(q)||!w.hasChunkAt(q)||!shaft(w.getBlockState(q)))continue;if(next!=null){amb=true;break;}next=d;}
    if(amb||next==null)break;if(next!=last&&++elbows>2)break;last=next;p=p.relative(next);}}
  return done.values().stream().limit(4).toList();}
 public static List<BlockPos> find(Level w,Collection<BlockPos> vats,Collection<BlockPos> shell){return routes(w,vats,shell).stream().map(Run::cap).toList();}
 static BlockPos leak(BrewLabModule.Still s){if(s.wheel!=null){var q=s.wheel.pos().relative(s.wheel.face());if(clear(s.level,q))return q;}
  if(s.mouth!=null){var q=s.mouth.pos().relative(s.mouth.face());if(clear(s.level,q))return q;}
  for(var a:s.topo.vats())for(int dy=1;dy<=5;dy++)if(clear(s.level,a.above(dy)))return a.above(dy);return s.anchor().above();}
 static boolean clear(Level w,BlockPos a){return w.hasChunkAt(a)&&w.getBlockState(a).getCollisionShape(w,a).isEmpty();}
}
