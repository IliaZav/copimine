package me.copimine.fabric.brew;
import java.util.*;import net.minecraft.core.*;import net.minecraft.world.level.Level;import net.minecraft.world.level.block.state.BlockState;
/** Individually recognised non-branching smoke lines starting at a real bank casing. Up to 18
 * installed wall pieces and two elbows, terminated by a vent grate with free headroom. */
public final class BrewFlues{
 private BrewFlues(){}
 public record Run(List<BlockPos> shaft,BlockPos cap){}
 public static boolean shaft(BlockState s){var id=BrewGraph.blockPath(s);return id.equals("deepslate_brick_wall")||id.equals("polished_blackstone_brick_wall")||id.equals("nether_brick_wall")||id.equals("tuff_brick_wall");}
 private static boolean grate(Level w,BlockPos p) {
    return w.hasChunkAt(p)&&BrewGraph.blockPath(w.getBlockState(p)).endsWith("copper_grate");
 }
 /** A blocked cap still belongs to the chimney. It cannot turn into a condenser or feed a barrel. */
 public record Network(List<Run> open,Set<BlockPos> reserved){}
 public static Network network(Level w,Collection<BlockPos> vats,Collection<BlockPos> shell){
    var starts=new TreeSet<BlockPos>();var occupied=new HashSet<BlockPos>();
    var runs=new ArrayList<Run>();
    var bases=new HashSet<BlockPos>(vats);
    int floor=vats.stream().mapToInt(BlockPos::getY).min().orElse(Integer.MAX_VALUE);
    for(var p:shell)if(p.getY()>=floor&&w.hasChunkAt(p)&&ModuleCasings.metal(w.getBlockState(p)))bases.add(p);
    for(var p:bases){
        var a=p.above();
        if(w.hasChunkAt(a)&&shaft(w.getBlockState(a)))starts.add(a);
    }
    for(var start:starts){
        var path=new ArrayList<BlockPos>();var seen=new HashSet<BlockPos>();
        var p=start;int bends=0;Direction last=Direction.UP;
        while(path.size()<18&&seen.add(p)){
            path.add(p.immutable());
            var cap=p.above();
            Direction next=null;boolean fork=false;
            for(var d:Direction.values()){
                var q=p.relative(d);
                if(seen.contains(q)||!w.hasChunkAt(q)||!shaft(w.getBlockState(q)))continue;
                if(d==Direction.DOWN||next!=null){fork=true;break;}
                next=d;
            }
            if(fork)break;
            if(grate(w,cap)){
                if(next!=null||bases.contains(cap)||!Collections.disjoint(path,occupied))break;
                occupied.addAll(path);occupied.add(cap);
                if(runs.size()<4&&w.hasChunkAt(cap.above())&&w.getBlockState(cap.above()).getCollisionShape(w,cap.above()).isEmpty())
                    runs.add(new Run(List.copyOf(path),cap));
                break;
            }
            if(next==null||next!=last&&++bends>2)break;
            last=next;p=p.relative(next);
        }
    }
    return new Network(List.copyOf(runs),Set.copyOf(occupied));
 }
 public static List<Run> routes(Level w,Collection<BlockPos> vats,Collection<BlockPos> shell){
    return network(w,vats,shell).open();
 }
 public static List<BlockPos> find(Level w,Collection<BlockPos> vats,Collection<BlockPos> shell){return routes(w,vats,shell).stream().map(Run::cap).toList();}
 static BlockPos leak(BrewLabModule.Still s){if(s.wheel!=null){var q=s.wheel.pos().relative(s.wheel.face());if(clear(s.level,q))return q;}
  if(s.mouth!=null){var q=s.mouth.pos().relative(s.mouth.face());if(clear(s.level,q))return q;}
  for(var a:s.topo.vats())for(int dy=1;dy<=5;dy++)if(clear(s.level,a.above(dy)))return a.above(dy);return s.anchor().above();}
 static boolean clear(Level w,BlockPos a){return w.hasChunkAt(a)&&w.getBlockState(a).getCollisionShape(w,a).isEmpty();}
}
