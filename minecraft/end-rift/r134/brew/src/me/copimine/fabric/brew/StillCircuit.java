package me.copimine.fabric.brew;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Immutable graph of functional ports, not a proximity search. The indexed boiler is a single
 * source. A stage is a boundary: wort can only cross it by a paid transformation. */
public final class StillCircuit {
    private final Map<Integer,Map<Integer,Integer>> step;
    private static final int BOILER=0;
    private StillCircuit(Map<Integer,Map<Integer,Integer>> step){this.step=step;}
    public int distance(int from,int to){return step.getOrDefault(from,Map.of()).getOrDefault(to,0);}
    public boolean feeds(int from,int to){return distance(from,to)>0;}
    public boolean rootFeeds(int role){return feeds(BOILER,role);}
    public static boolean bridge(BlockState s){return BrewGraph.isBarrel(s)||BrewGraph.isPowderTray(s)||BrewGraph.isPressBlock(s);}
    public static Map<Integer,BlockPos> stages(BrewGraph.Topology t){
        Map<Integer,BlockPos> stages=new LinkedHashMap<>();
        put(stages,BrewGraph.OUT_BARREL,t.barrelPos());put(stages,BrewGraph.OUT_POWDER,t.powderPos());
        if(BrewGraph.offersHerbs())put(stages,BrewGraph.OUT_RACK,t.rackPos());put(stages,BrewGraph.OUT_PRESS,t.pressPos());
        return stages;
    }
    public static Map<Integer,BlockPos> nodes(BrewGraph.Topology t){var m=stages(t);int i=8;for(var x:t.branches())m.put(i++,x.core());return m;}
    static int node(BrewGraph.Topology t,BlockPos p){int i=8;for(var x:t.branches()){if(x.core().equals(p))return i;i++;}for(var x:stages(t).entrySet())if(x.getValue().equals(p))return x.getKey();return -1;}
    public static StillCircuit trace(Level w,BrewGraph.Topology t,List<ModuleCasings.Skin> skins){
        return trace(w,t,skins,FactoryFittings.gates(w,t,skins));
    }
    public record Edge(BlockPos a,BlockPos b){
        public static Edge of(BlockPos a,BlockPos b){return a.compareTo(b)<=0?new Edge(a,b):new Edge(b,a);}
    }
    static StillCircuit trace(Level w,BrewGraph.Topology t,List<ModuleCasings.Skin> skins,List<FactoryFittings.Gate> gates){
        var stages=nodes(t);Set<BlockPos> source=new HashSet<>(t.vats());source.addAll(t.shell());source.addAll(t.collars());
        var allowed=new ArrayList<>(t.pipes());var closed=new HashSet<Integer>();
        var cuts=new HashSet<Edge>();for(var gate:gates)if(!gate.open()){if(gate.receiver()>=128){cuts.add(Edge.of(gate.pos(),gate.cut()));}else if(gate.receiver()==0){allowed.remove(gate.cut());source.remove(gate.cut());}else {for(var h:skins)if(h.casing().contains(gate.cut()))closed.add(node(t,h.core()));}}
        // Viewing panes are never pipe sockets, even where an unrelated line runs beside a module.
        source.removeIf(p->w.hasChunkAt(p)&&BrewGraph.isSightGlass(w.getBlockState(p)));
        var ports=new ArrayList<ModuleCasings.Skin>();
        for(var sk:skins){
            var sockets=new HashSet<BlockPos>();
            for(var p:sk.casing())if(w.hasChunkAt(p)&&ModuleCasings.metal(w.getBlockState(p)))sockets.add(p);
            ports.add(new ModuleCasings.Skin(sk.core(),sk.kind(),sockets,sk.windows(),sk.hatch()));
        }
        var result=trace(source,allowed,stages,ports,cuts);
        if(!closed.isEmpty()){Map<Integer,Map<Integer,Integer>> m=new HashMap<>();
            for(var e:result.step.entrySet()){var v=new HashMap<>(e.getValue());for(var k:closed)v.remove(k);
                // Closed receiver's input holds, but its already paid output can still go downstream.
                m.put(e.getKey(),Map.copyOf(v));}result=new StillCircuit(Map.copyOf(m));}
        var rack=t.rackPos();
        if(BrewGraph.offersHerbs()&&!closed.contains((int)BrewGraph.OUT_RACK)&&rack!=null&&!result.rootFeeds(BrewGraph.OUT_RACK)) for(var vat:t.vats()){
            int k=rack.getY()-vat.getY();if(k<1||k>3||vat.getX()!=rack.getX()||vat.getZ()!=rack.getZ())continue;
            boolean air=true;for(int y=1;y<k;y++)if(!BrewGraph.isAirPassable(w,vat.above(y))){air=false;break;}
            if(air){var links=new HashMap<>(result.step);var feed=new HashMap<>(links.getOrDefault(BOILER,Map.of()));feed.put((int)BrewGraph.OUT_RACK,k);links.put(BOILER,Map.copyOf(feed));return new StillCircuit(Map.copyOf(links));}
        }return result;
    }
    private static void put(Map<Integer,BlockPos> m,int k,BlockPos p){if(p!=null)m.put(k,p);}
    public static StillCircuit trace(Collection<BlockPos> root,Collection<BlockPos> pipes,Map<Integer,BlockPos> stage){return trace(root,pipes,stage,List.of());}
    static StillCircuit trace(Collection<BlockPos> root,Collection<BlockPos> pipes,Map<Integer,BlockPos> stage,List<ModuleCasings.Skin> skins){
        return trace(root,pipes,stage,skins,Set.of());}
    static StillCircuit trace(Collection<BlockPos> root,Collection<BlockPos> pipes,Map<Integer,BlockPos> stage,List<ModuleCasings.Skin> skins,Set<Edge> cuts){
        Set<BlockPos> tube=new HashSet<>(pipes);tube.removeAll(root);tube.removeAll(stage.values());Map<BlockPos,Integer> byCell=new HashMap<>();
        for(var e:stage.entrySet())byCell.put(e.getValue(),e.getKey());
        Map<Integer,Set<BlockPos>> ext=new HashMap<>();for(var e:stage.entrySet())ext.computeIfAbsent(e.getKey(),k->new HashSet<>()).add(e.getValue());
        for(var sk:skins){Integer endpoint=byCell.get(sk.core());if(endpoint==null)continue;for(var cell:sk.casing()){byCell.put(cell,endpoint);tube.remove(cell);ext.get(endpoint).add(cell);}}
        Map<Integer,Map<Integer,Integer>> links=new LinkedHashMap<>();Map<Integer,Integer> depth=new HashMap<>();depth.put(BOILER,0);
        Set<Integer> ids=new LinkedHashSet<>();ids.add(BOILER);ids.addAll(stage.keySet());
        for(int i:ids){Map<BlockPos,Integer> dist=new HashMap<>();ArrayDeque<BlockPos> q=new ArrayDeque<>();
            for(BlockPos p:i==BOILER?root:ext.get(i)){q.add(p);dist.put(p,0);}
            Map<Integer,Integer> ends=new HashMap<>();
            while(!q.isEmpty()){BlockPos p=q.removeFirst();int n=dist.get(p)+1;
                for(Direction d:Direction.values()){BlockPos a=p.relative(d);if(!cuts.isEmpty()&&cuts.contains(Edge.of(p,a)))continue;Integer kind=byCell.get(a);
                    if(kind!=null&&kind!=i){ends.merge(kind,n,Math::min);continue;}
                    if(tube.contains(a)&&dist.putIfAbsent(a,n)==null)q.add(a);}
            }
            links.put(i,ends);
        }
        // Shortest *process* depth prevents circular piping, backward feed and replicating a batch down two equivalent branches.
        var q=new ArrayDeque<Integer>();q.add(BOILER);
        while(!q.isEmpty()){int i=q.removeFirst();for(int k:links.getOrDefault(i,Map.of()).keySet())if(depth.putIfAbsent(k,depth.get(i)+1)==null)q.add(k);}
        Map<Integer,Map<Integer,Integer>> out=new HashMap<>();
        for(var e:links.entrySet()){Map<Integer,Integer> next=new HashMap<>();for(var v:e.getValue().entrySet())if(depth.containsKey(e.getKey())&&depth.getOrDefault(v.getKey(),-1)>depth.get(e.getKey()))next.put(v.getKey(),v.getValue());out.put(e.getKey(),Map.copyOf(next));}
        return new StillCircuit(Map.copyOf(out));
    }
    /** A hatch is part of the attached boiler (not arbitrary copper on the wall). An explicit chiseled
     * copper face takes priority. Full copper casing is usable even when the vat top is covered. */
    public record Port(BlockPos pos,Direction face){}
    /** A fully buried control drives one external panel of its OWN recognised boiler. A normal open valve remains unchanged. */
    public static Port remoteWheel(Level w,BlockPos v,List<BlockPos> shell,Port service){
        if(v==null||shell.isEmpty()||!w.hasChunkAt(v))return null;
        if(!BrewGraph.isPhysicalValve(w.getBlockState(v)))return null;
        for(var d:Direction.values()){var p=v.relative(d);if(w.hasChunkAt(p)&&w.getBlockState(p).getCollisionShape(w,p).isEmpty())return null;}
        Port best=null;int score=Integer.MAX_VALUE;for(var p:shell){if(p.equals(v)||service!=null&&p.equals(service.pos())||!ModuleCasings.metal(w.getBlockState(p))||p.distManhattan(v)>7)continue;
            for(var d:Direction.Plane.HORIZONTAL){var q=p.relative(d);if(shell.contains(q)||!w.hasChunkAt(q)||!w.getBlockState(q).getCollisionShape(w,q).isEmpty())continue;
                int a=(w.getBlockState(p).is(net.minecraft.world.level.block.Blocks.IRON_BLOCK)?0:2000)+100*Math.abs(p.getY()-v.getY())+10*p.distManhattan(v)+d.get3DDataValue();
                if(a<score||a==score&&best!=null&&p.compareTo(best.pos())<0){score=a;best=new Port(p,d);}}}
        return best;
    }
    public static Port service(Level level,List<BlockPos> vats,List<BlockPos> shell,List<BlockPos> pipes,BlockPos valve){
        if(vats.isEmpty()||shell.isEmpty())return null;
        Set<BlockPos> blocked=new HashSet<>(shell);blocked.addAll(vats);blocked.addAll(pipes);if(valve!=null)blocked.add(valve);
        Port best=null;int rank=Integer.MAX_VALUE;
        double cx=vats.stream().mapToInt(BlockPos::getX).average().orElse(0),cz=vats.stream().mapToInt(BlockPos::getZ).average().orElse(0);
        boolean covered=vats.stream().allMatch(v->level.hasChunkAt(v.above())&&!level.getBlockState(v.above()).getCollisionShape(level,v.above()).isEmpty());
        for(BlockPos p:shell){if(!level.hasChunkAt(p)||p.equals(valve))continue;
            String name=BrewGraph.blockPath(level.getBlockState(p));boolean explicit=name.contains("chiseled_copper");
            if(!explicit&&!covered || !BrewGraph.isCopperMaterial(level.getBlockState(p)) && !name.equals("iron_block"))continue;
            int near=vats.stream().mapToInt(p::distManhattan).min().orElse(100);
            if(near>8)continue;
            for(var d:Direction.Plane.HORIZONTAL){BlockPos out=p.relative(d);if(blocked.contains(out)||!level.hasChunkAt(out)||!level.getBlockState(out).getCollisionShape(level,out).isEmpty())continue;
                int floor=p.getY()-vats.getFirst().getY();boolean outward=(p.getX()-cx)*d.getStepX()+(p.getZ()-cz)*d.getStepZ()>0;
                // Prefer the exterior face of the same socket, not the empty cavity inside a cabinet.
                int score=(explicit?0:10000)+100*near+Math.abs(floor)*20+(outward?0:8)+d.get2DDataValue();
                if(score<rank||score==rank&&best!=null&&p.compareTo(best.pos())<0){best=new Port(p.immutable(),d);rank=score;}}
        }return best;
    }
}
