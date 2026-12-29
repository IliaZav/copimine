package me.copimine.fabric.brew;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/** Terminal-aware plumbing for the assembled model. Only exposed metal is a housing port. */
public record PlantConnections(List<BlockPos> shell,Map<BlockPos,Integer> masks,
        Map<BlockPos,Direction> windows,Map<BlockPos,List<BlockPos>> routes,Set<BlockPos> couplers) {
    public static PlantConnections map(Level w,BrewWire.StillFrame f,List<ModuleCasings.Skin> skins,
                                       List<FactoryFittings.Gate> gates) {
        // Old frames cap the jacket at 48. Reconstruct larger validated cabinets from loaded blocks.
        var hull=ModuleCasings.envelope(w,f.vats());
        var shell=hull.isEmpty()?f.shell():hull.stream().sorted().toList();
        var roots=new HashSet<>(f.vats());var windows=new LinkedHashMap<BlockPos,Direction>();
        var panes=new TreeSet<>(f.glass());var wall=new HashSet<>(shell);
        for(var p:shell)if(w.hasChunkAt(p)){
            if(BrewGraph.isSightGlass(w.getBlockState(p)))panes.add(p);else roots.add(p);
        }
        for(var vat:f.vats())for(var d:Direction.values()){
            var n=vat.relative(d);
            if(w.hasChunkAt(n)&&BrewGraph.isSightGlass(w.getBlockState(n)))panes.add(n);
        }
        for(var p:panes){
            var v=f.vats().stream().min(Comparator.comparingInt(p::distManhattan)).orElse(f.anchor());
            if(!wall.contains(p)&&p.distManhattan(v)!=1)continue;
            var delta=p.subtract(v);
            var d=Direction.getApproximateNearest(delta.getX(),delta.getY(),delta.getZ());
            if(!wall.contains(p.relative(d)))windows.put(p,d);
        }
        var ends=new HashMap<BlockPos,BlockPos>();
        for(var r:f.receivers())ends.put(r.pos(),r.pos());
        for(var skin:skins)for(var p:skin.casing())
            if(w.hasChunkAt(p)&&ModuleCasings.metal(w.getBlockState(p)))ends.put(p,skin.core());
        var pipes=new HashSet<>(f.pipes());
        var masks=new HashMap<BlockPos,Integer>();var couplers=new HashSet<BlockPos>();
        for(var p:pipes){
            int mask=0;
            for(var d:Direction.values()){
                var n=p.relative(d);
                if(pipes.contains(n)||ends.containsKey(n)||roots.contains(n))mask|=1<<d.ordinal();
                if(ends.containsKey(n)||roots.contains(n))couplers.add(p);
            }
            masks.put(p,mask);
        }
        var cuts=new HashSet<StillCircuit.Edge>();
        for(var gate:gates)if(!gate.open()){
            if(gate.receiver()>=128)cuts.add(StillCircuit.Edge.of(gate.pos(),gate.cut()));
            else if(gate.receiver()==0){roots.remove(gate.cut());pipes.remove(gate.cut());}
            else {var core=ends.get(gate.cut());if(core!=null)ends.values().removeIf(core::equals);}
        }
        var queue=new ArrayDeque<>(new TreeSet<>(roots));var parent=new HashMap<BlockPos,BlockPos>();
        var routes=new HashMap<BlockPos,List<BlockPos>>();
        while(!queue.isEmpty()){
            var p=queue.remove();
            for(var d:Direction.values()){
                var n=p.relative(d);
                if(!cuts.isEmpty()&&cuts.contains(StillCircuit.Edge.of(p,n)))continue;
                var core=ends.get(n);
                if(core!=null){
                    if(!routes.containsKey(core)&&pipes.contains(p)){
                        var route=new ArrayList<BlockPos>();
                        for(var q=p;q!=null&&pipes.contains(q);q=parent.get(q))route.add(q);
                        Collections.reverse(route);routes.put(core,List.copyOf(route));
                    }
                }else if(!roots.contains(n)&&pipes.contains(n)&&parent.putIfAbsent(n,p)==null)queue.add(n);
            }
        }
        return new PlantConnections(shell,Map.copyOf(masks),Map.copyOf(windows),Map.copyOf(routes),Set.copyOf(couplers));
    }
}
