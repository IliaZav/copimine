package me.copimine.fabric.brew;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Client and server agree on the exact topology. Only perimeter sides are emitted. */
public final class SimpleBrewShape {
    public static final List<Direction> HORIZONTAL=List.of(Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST);
    private SimpleBrewShape(){}
    public record Side(BlockPos cell,Direction direction){}
    public static boolean valid(List<BlockPos> cells){
        if(cells.isEmpty()||cells.size()>25)return false;
        var left=new HashSet<>(cells);if(left.size()!=cells.size())return false;
        var a=cells.getFirst();for(var p:cells)if(p.getY()!=a.getY()||Math.abs((long)p.getX()-a.getX())>25||Math.abs((long)p.getZ()-a.getZ())>25)return false;
        var queue=new ArrayDeque<BlockPos>();queue.add(a);left.remove(a);
        while(!queue.isEmpty()){var p=queue.remove();for(var d:HORIZONTAL){var next=p.relative(d);if(left.remove(next))queue.add(next);}}
        return left.isEmpty();
    }
    public static List<Side> perimeter(List<BlockPos> cells){
        if(!valid(cells))return List.of();var set=new HashSet<>(cells);var out=new ArrayList<Side>();
        for(var p:cells)for(var d:HORIZONTAL)if(!set.contains(p.relative(d)))out.add(new Side(p,d));
        return List.copyOf(out);
    }
}
