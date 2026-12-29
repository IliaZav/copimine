package me.copimine.client.brew;

import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.state.BlockState;
import me.copimine.fabric.brew.BrewWire;

/** Published, immutable mask for terrain workers. No world blocks, hit boxes, drops or redstone are modified. */
public final class FactorySkin {
    private record Part(Set<Long> pipes, Long valve) {}
    private record Snapshot(ClientLevel level, Set<Long> rods, Set<Long> valves) {}
    private static volatile Snapshot visible = new Snapshot(null, Set.of(), Set.of());
    // Mutated exclusively on the client thread which receives validated still frames.
    private static final Map<BlockPos,Part> owned = new HashMap<>();
    static final Map<BlockPos,me.copimine.fabric.brew.FactoryFittings.Frame> panels=new HashMap<>();
    private static final Map<BlockPos,Set<Long>> flueRuns=new HashMap<>();private static volatile Set<Long> flueMask=Set.of();
    static void chimneys(ClientLevel level,BlockPos root,List<me.copimine.fabric.brew.BrewFlues.Run> runs){Set<Long> next=new HashSet<>();for(var r:runs){for(var p:r.shaft())next.add(p.asLong());next.add(r.cap().asLong());}
     var before=flueRuns.get(root);if(before==null&&next.isEmpty()||next.equals(before))return;if(next.isEmpty())flueRuns.remove(root);else flueRuns.put(root,Set.copyOf(next));
     var all=new HashSet<Long>();for(var v:flueRuns.values())all.addAll(v);var dirty=new HashSet<Long>();changed(dirty,flueMask,all);flueMask=Set.copyOf(all);
     if(level!=null)for(var d:dirty){var sec=SectionPos.of(d);level.setSectionDirtyWithNeighbors(sec.x(),sec.y(),sec.z());}}
    private static volatile Set<Integer> clocks=Set.of();private static volatile Set<Long> gateMask=Set.of();
    public static boolean gauge(int entity){return clocks.contains(entity);}
    static void fittings(ClientLevel level,me.copimine.fabric.brew.FactoryFittings.Frame f){if(f.gates().isEmpty()&&f.meters().isEmpty())panels.remove(f.anchor());else panels.put(f.anchor(),f);
        var view=BrewSteamState.STILLS.get(f.anchor());
        if(level!=null&&view!=null&&!view.gates.equals(f.gates()))view.geometry(level,view.frame,level.getGameTime());
        Set<Integer> ids=new HashSet<>();Set<Long> next=new HashSet<>();for(var part:panels.values()){for(var m:part.meters())ids.add(m.entity());for(var g:part.gates())if(g.receiver()<128)next.add(g.pos().asLong());}
        var before=gateMask;clocks=Set.copyOf(ids);gateMask=Set.copyOf(next);if(level!=null){Set<Long> dirty=new HashSet<>();changed(dirty,before,next);for(long k:dirty){var sec=SectionPos.of(k);level.setSectionDirtyWithNeighbors(sec.x(),sec.y(),sec.z());}}}
    private FactorySkin() {}
    static void update(ClientLevel level, BrewWire.StillFrame frame) {
        if (level != visible.level()) { owned.clear(); visible=new Snapshot(level,Set.of(),Set.of()); }
        if (frame.remove()) { remove(level,frame.anchor());return; }
        Set<Long> connected=new HashSet<>(); for (var p:frame.pipes()) connected.add(p.asLong());
        Part part=new Part(Set.copyOf(connected),frame.hasPhysicalValve() && frame.valvePos()!=null?frame.valvePos().asLong():null);
        if (!part.equals(owned.put(frame.anchor().immutable(),part))) publish(level);
    }
    static void remove(ClientLevel level,BlockPos anchor){chimneys(level,anchor,List.of());
        if(panels.containsKey(anchor))fittings(level,new me.copimine.fabric.brew.FactoryFittings.Frame(anchor,List.of(),List.of()));
        if(owned.remove(anchor)!=null)publish(level);}
    static void clear(){var level=visible.level();
        var dirty=new HashSet<Long>();changed(dirty,flueMask,Set.of());changed(dirty,gateMask,Set.of());
        flueRuns.clear();flueMask=Set.of();panels.clear();clocks=Set.of();gateMask=Set.of();
        if(level!=null)for(var d:dirty){var sec=SectionPos.of(d);level.setSectionDirtyWithNeighbors(sec.x(),sec.y(),sec.z());}
        if (level!=null) {owned.clear();publish(level);}visible=new Snapshot(null,Set.of(),Set.of()); }
    private static void publish(ClientLevel level) {
        Set<Long> rods=new HashSet<>(),valves=new HashSet<>(); for(Part part:owned.values()){rods.addAll(part.pipes());if(part.valve()!=null)valves.add(part.valve());}
        var old=visible;visible=new Snapshot(level,Set.copyOf(rods),Set.copyOf(valves));
        Set<Long> dirty=new HashSet<>();changed(dirty,old.rods(),rods);changed(dirty,old.valves(),valves);
        for (long k:dirty) {var s=SectionPos.of(k);level.setSectionDirtyWithNeighbors(s.x(),s.y(),s.z());}
    }
    private static void changed(Set<Long> out,Set<Long> a,Set<Long> b){for(long v:a)if(!b.contains(v))out.add(SectionPos.asLong(BlockPos.of(v)));for(long v:b)if(!a.contains(v))out.add(SectionPos.asLong(BlockPos.of(v)));}
    public static boolean hide(ClientLevel level,BlockPos pos,BlockState state){
        if(visible.level()==level&&flueMask.contains(pos.asLong())&&(me.copimine.fabric.brew.BrewFlues.shaft(state)||me.copimine.fabric.brew.BrewGraph.blockPath(state).endsWith("copper_grate")))return true;
        var block=state.getBlock();boolean rod=block instanceof LightningRodBlock;
        if(!rod && !(block instanceof LeverBlock))return false;
        var s=visible;return s.level()==level && (rod?s.rods().contains(pos.asLong()):(s.valves().contains(pos.asLong())||gateMask.contains(pos.asLong())));
    }
}
