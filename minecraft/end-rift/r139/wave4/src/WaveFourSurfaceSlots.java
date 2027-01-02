package me.copimine.fabric.event;

import java.io.IOException;
import java.util.*;
import net.minecraft.server.level.ServerLevel;

/** Only listed socket IDs can write blocks. Extra towers are normal server actors with the
 * same visible obelisk mesh and projectile port; never synthesize or expand a world-edit mask. */
final class WaveFourSurfaceSlots {
    private WaveFourSurfaceSlots(){}
    static List<WaveFourObeliskTerrain.Site> sites(SurfacePlan p,int count,ServerLevel world,ArenaConfig arena,long seed)throws IOException{
        var fixed=p.sites(Math.min(count,p.sockets.size()));
        if(fixed.size()>=count)return fixed;
        var out=new ArrayList<>(fixed);
        double sep=Math.clamp(arena.radius()*.23,5.25,9);
        for(int pass=0;pass<12 && out.size()<count;pass++){
            var candidates=WaveFourObeliskTerrain.layout(world,arena,count,seed+pass*0x9E3779B97F4A7C15L);
            for(var c:candidates){if(out.stream().anyMatch(x->Math.hypot(x.base().x-c.base().x,x.base().z-c.base().z)<sep))continue;
                out.add(c);if(out.size()==count)break;}
        }
        if(out.size()!=count)throw new IOException("No safe, non-overlapping entity-only tower site");
        return List.copyOf(out);
    }
}
