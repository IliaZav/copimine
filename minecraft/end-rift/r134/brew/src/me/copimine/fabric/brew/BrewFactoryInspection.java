package me.copimine.fabric.brew;

import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/** Bounded, read-only discovery for a deliberate commissioning/engineering click.
 * Never creates simulation state or scans on the passive server tick. */
final class BrewFactoryInspection {
    private BrewFactoryInspection() {}

    static boolean owns(BrewGraph.Topology t, BlockPos p) {
        return t != null && t.containsStructureBlock(p);
    }

    static BrewGraph.Topology locate(Level world, BlockPos clicked) {
        if (!world.hasChunkAt(clicked)) return null;
        var state=world.getBlockState(clicked);
        if (BrewGraph.isCauldron(state)) return BrewGraph.scan(world,clicked);
        if (!BrewLabModule.component(state)) return null;

        var seen=new HashSet<BlockPos>();
        BlockPos first=BrewGraph.findNearbyCauldronSeed(world,clicked);
        if(first!=null){
            var t=BrewGraph.scan(world,first);
            if(owns(t,clicked))return t;
            if(t!=null)seen.addAll(t.vats());
        }
        // The older seed BFS is only four cells high and 40 connected blocks.
        // A physically recognized cabinet permits a higher, more distant exterior hatch.
        // Search only when a builder deliberately clicks a supported casing/port, and accept
        // a real topology containing that exact world cell; no proximity-only attachment.
        if(!BrewGraph.isStrongShell(state)&&!ModuleCasings.metal(state))return null;
        BrewGraph.Topology result=null;
        int scanned=0;
        for(int dist=1;dist<=8;dist++)for(int x=-Math.min(dist,8);x<=Math.min(dist,8);x++)
          for(int y=-Math.min(dist,5);y<=Math.min(dist,2);y++)
            for(int z=-Math.min(dist,8);z<=Math.min(dist,8);z++){
                if(Math.abs(x)+Math.abs(y)+Math.abs(z)!=dist)continue;
                var cell=clicked.offset(x,y,z);
                if(seen.contains(cell)||!world.hasChunkAt(cell)||!BrewGraph.isCauldron(world.getBlockState(cell)))continue;
                if(++scanned>8)return null; // pathological adjacent banks are ambiguous
                var t=BrewGraph.scan(world,cell);
                if(t==null)continue;
                seen.addAll(t.vats());
                if(!owns(t,clicked))continue;
                if(result!=null&&!result.anchor().equals(t.anchor()))return null;
                result=t;
            }
        return result;
    }

    static StillCircuit.Port service(Level w,BrewGraph.Topology t){
        return StillCircuit.service(w,t.vats(),t.shell(),t.pipes(),t.valvePos());
    }

    static BlockPos startPoint(Level w,BrewGraph.Topology t){
        var service=service(w,t);
        if(service!=null)return service.pos();
        for(var v:t.vats()){
            var above=v.above();
            if(w.hasChunkAt(above)&&w.getBlockState(above).getCollisionShape(w,above).isEmpty())return v;
        }
        return null;
    }

    static String coords(BlockPos p){return p.getX()+" "+p.getY()+" "+p.getZ();}

    static String issue(Level w,BrewGraph.Topology t){
        String size=BrewGraph.limitReason(w,t);
        if(size!=null)return size;
        if(t.heatBeds().isEmpty())return "1. Нет жара: поставь магму или горящий костёр/печь под котёл.";
        if(t.waterLevelMax()<=0)return "2. Нет воды: наполни котёл ведром.";
        if(startPoint(w,t)==null)return "3. Нет доступного люка: открой верх котла или поставь точёную медь на наружной стенке. Для корпуса с зазором нужен также стеклянный блок.";
        return null;
    }

    static String activationHint(Level w,BrewGraph.Topology t){
        String issue=issue(w,t);
        if(issue!=null)return issue;
        var service=service(w,t);
        var target=startPoint(w,t);
        return "3. Запуск: Shift+ПКМ железным слитком по "+(service!=null?"люку ":"котлу ")+coords(target)+
            (service!=null?" (грань "+side(service.face())+")":"")+".";
    }

    private static String side(Direction d){return switch(d){
        case NORTH->"север";case SOUTH->"юг";case EAST->"восток";case WEST->"запад";case UP->"верх";case DOWN->"низ";
    };}
}
