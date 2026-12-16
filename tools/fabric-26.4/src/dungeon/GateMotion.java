package me.copimine.fabric.dungeon;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.AABB;
import me.copimine.dungeon.domain.*;
import me.copimine.fabric.dungeon.DungeonLayout.Area;

/** Reconcile one horizontal layer per step, in either direction. */
final class GateMotion {
    private final List<BlockPos> positions;
    private final AABB span;
    private final int low,high;
    private int row;
    private final boolean close;
    GateMotion(Area area) {
        var box=area.box();
        low=box.minY(); high=box.maxY();
        close=area.enabled();
        row=close?high:low;
        span=new AABB(box.minX(),low,box.minZ(),box.maxX()+1,high+1,box.maxZ()+1);
        positions=PhysicalGatePolicy.doorMask(box).stream().map(p->new BlockPos(p[0],p[1],p[2])).toList();
    }
    boolean loaded(ServerLevel world) {
        return world.hasChunkAt(positions.getFirst()) && world.hasChunkAt(positions.getLast()) &&
                positions.stream().allMatch(world::hasChunkAt);
    }
    boolean empty(ServerLevel world) {
        return loaded(world)&&positions.stream().allMatch(p->world.getBlockState(p).isAir());
    }
    boolean safe(ServerLevel world) {
        if(!loaded(world))return false;
        if(!close)return true;
        if(!world.getEntities((Entity)null,span.inflate(.04),e->e.isAlive()&&!e.isSpectator()).isEmpty())return false;
        for(var p:positions) {
            var state=world.getBlockState(p);
            if(!state.isAir()&&state.getBlock()!=RuneGate.PANEL)return false;
        }
        return true;
    }
    boolean step(ServerLevel world) {
        if(!safe(world))return false;
        while(row>=low && row<=high) {
            boolean moved=false;
            for(var p:positions) {
                if(p.getY()!=row)continue;
                var state=world.getBlockState(p);
                if(close?!state.isAir():state.getBlock()!=RuneGate.PANEL)continue;
                var next=close?RuneGate.PANEL:Blocks.AIR;
                if(!world.setBlock(p,next.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE))return false;
                moved=true;
            }
            row+=close?-1:1;
            if(moved) {
                float fraction=(row-low)/(float)Math.max(1,high-low+1);
                world.playSound(null,BlockPos.containing(span.getCenter()),SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.BLOCKS,.8f,.55f+Math.clamp(fraction,0f,1f));
                break;
            }
        }
        return row<low||row>high;
    }
}
