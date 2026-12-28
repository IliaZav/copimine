package me.copimine.fabric.brew;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** A directed shortest-path tree rooted in the heated vats, independent of packet order. */
public record StillFlow(List<Edge> edges, BlockPos spout){
    public record Edge(BlockPos a,BlockPos b,int depth,boolean carries){}
    public static StillFlow trace(BrewWire.StillFrame frame){
        var roots=new ArrayList<>(frame.vats());
        roots.addAll(frame.shell());
        return trace(roots,frame.pipes(),frame.receivers().stream().map(BrewWire.Receiver::pos).toList());
    }
    public static StillFlow trace(BrewWire.StillFrame f,List<ModuleCasings.Skin> skins){
        var roots=new ArrayList<>(f.vats());roots.addAll(f.shell());var all=new HashSet<>(f.pipes());
        var outlets=f.receivers().stream().map(BrewWire.Receiver::pos).toList();all.addAll(outlets);
        for(var s:skins)all.addAll(s.casing());return trace(roots,List.copyOf(all),outlets);
    }
    public static StillFlow trace(List<BlockPos> vats,List<BlockPos> pipes,List<BlockPos> outlets){
        var nodes=new HashSet<>(pipes);
        Map<BlockPos,BlockPos> parent=new HashMap<>();
        Map<BlockPos,Integer> depth=new LinkedHashMap<>();
        var q=new ArrayDeque<BlockPos>();
        for(var v:vats){depth.put(v,0);q.add(v);}
        var ends=new LinkedHashMap<BlockPos,BlockPos>();
        while(!q.isEmpty()){
            var p=q.remove();
            if(nodes.contains(p))for(var outlet:outlets)if(p.distManhattan(outlet)<=1)ends.putIfAbsent(outlet,p);
            for(var d:Direction.values()){
                var n=p.relative(d);
                if(!nodes.contains(n)||depth.containsKey(n))continue;
                depth.put(n,depth.get(p)+1);parent.put(n,p);q.add(n);
            }
        }
        var active=new HashSet<BlockPos>();
        for(var end:ends.values())for(var p=end;p!=null;p=parent.get(p))active.add(p);
        var edges=new ArrayList<Edge>();
        for(var p:depth.keySet())for(var d:Direction.values()){
            var n=p.relative(d);
            if(!nodes.contains(n)||!depth.containsKey(n)||depth.get(n)<=depth.get(p))continue;
            boolean main=p.equals(parent.get(n))&&(outlets.isEmpty()||active.contains(n));
            edges.add(new Edge(p,n,depth.get(p),main));
        }
        ends.forEach((outlet,end)->{if(!end.equals(outlet))edges.add(new Edge(end,outlet,depth.get(end),true));});
        return new StillFlow(List.copyOf(edges),outlets.isEmpty()?null:ends.get(outlets.getFirst()));
    }
}
