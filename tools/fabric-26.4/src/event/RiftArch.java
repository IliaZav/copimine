package me.copimine.fabric.event;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.LivingEntity;
import me.copimine.fabric.platform.PlatformBlocks;

/** A vaulted opening. The centre is walkable and has no dimension change behaviour. */
final class RiftArch {
    private record Cell(BlockPos pos,Block block,int peel){}
    private final List<Cell> cells=new ArrayList<>();
    private int closing;
    final BlockPos base;
    RiftArch(BlockPos base,boolean alongX){
        this.base=base;
        for(int y=0;y<=9;y++){
            int side=y<6?4:Math.max(0,10-y);
            for(int i=-side;i<=side;i++){
                var pos=base.offset(alongX?i:0,y,alongX?0:i);
                boolean rim=Math.abs(i)==side || y==9;
                Block block=rim?(y==0||y==6||y==9?Blocks.CRYING_OBSIDIAN:Blocks.OBSIDIAN)
                        :(alongX?PlatformBlocks.RIFT_NS:PlatformBlocks.RIFT_EW);
                cells.add(new Cell(pos,block,rim?15+9-y:Math.abs(y-4)*2+3-Math.abs(i)));
                if(rim && (y==0 || y==5 || (y==9&&i==0)))for(int d:new int[]{-1,1})
                    cells.add(new Cell(pos.offset(alongX?0:d,0,alongX?d:0),
                        y==0?Blocks.POLISHED_BLACKSTONE_BRICKS:Blocks.AMETHYST_BLOCK,24-y));
            }
        }
    }
    boolean fits(ServerLevel w){
        for(var c:cells){
            var p=c.pos;
            if(!w.hasChunkAt(p)||!w.getWorldBorder().isWithinBounds(p)||w.isOutsideBuildHeight(p)
                ||!w.getBlockState(p).is(Blocks.AIR))return false;
            if(c.peel>=15 && !w.getEntities((net.minecraft.world.entity.Entity)null,new AABB(p),e->e instanceof LivingEntity).isEmpty())return false;
            if(p.getY()==base.getY() && c.peel>=15 && w.getBlockState(p.below()).getCollisionShape(w,p.below()).isEmpty())return false;
        }
        return true;
    }
    void install(ServerLevel world,BlockJournal journal)throws java.io.IOException{
        for(var c:cells)if(!journal.place(world,c.pos,c.block.defaultBlockState()))
            throw new java.io.IOException("Blocked arch");
        journal.save();
    }
    boolean close(ServerLevel world,BlockJournal journal){
        if(closing%2==0)for(var c:cells)if(c.peel==closing/2){
            journal.peel(world,c.pos);
            world.sendParticles(ParticleTypes.REVERSE_PORTAL,c.pos.getX()+.5,c.pos.getY()+.5,c.pos.getZ()+.5,2,.22,.25,.22,.03);
        }
        return ++closing>=50;
    }
}
