package me.copimine.fabric.event;

import java.io.IOException;
import me.copimine.fabric.WaveFiveFogFrame.Refuge;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Reject a candidate before path/seat assignment if its deck includes an unsigned cell.
 * Revalidation and the surface lease retain their independent, strict checks. */
final class RefugeFloor {
    static Refuge eligible(Refuge spot, ServerLevel world, ArenaConfig arena) {
        if(spot==null)return null;
        final SurfacePlan plan;
        try { plan=OwnedSurfaces.get(RiftService.get(),arena); }
        catch(IOException invalid){return null;}
        if(plan==null||plan.floor.isEmpty())return spot;
        if(spot.floor16()%16!=0)return null;
        for(int x=0;x<spot.side();x++)for(int z=0;z<spot.side();z++){
            var pos=new BlockPos(spot.x()+x,spot.floor16()/16-1,spot.z()+z);
            var expected=plan.floor.get(pos);
            if(expected==null||!world.hasChunkAt(pos)||!expected.equals(world.getBlockState(pos)))return null;
        }
        return spot;
    }
}
