package me.copimine.fabric.event;

import java.io.IOException;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Suspended buttresses. Only event-owned air replacements can fracture. */
final class SealVault {
    record Rib(BlockPos base,List<BlockPos> blocks){}
    private final List<Rib> ribs=new ArrayList<>();
    private int broken;
    void install(ServerLevel world,ArenaConfig arena,BlockJournal journal,double ceiling)throws IOException{
        int height=Math.min(11,(int)ceiling-6);
        for(int i=0;i<16;i++){
            // Break opposite pairs, then bisect the remaining arcs.
            double angle=Integer.reverse(i)>>>28;
            angle*=Math.PI/8;
            double x=Math.cos(angle),z=Math.sin(angle),radius=arena.radius()*.89;
            var base=BlockPos.containing(arena.x()+x*radius,arena.y()+5,arena.z()+z*radius);
            var cells=new ArrayList<BlockPos>();
            for(int y=height;y>=0;y--){
                double r=radius-Math.max(0,y-height*.45)*.8;
                int width=y==0||y==height?0:1;
                for(int j=-width;j<=width;j++){
                    var q=BlockPos.containing(arena.x()+x*r-z*j,arena.y()+5+y,arena.z()+z*r+x*j);
                    if(!world.hasChunkAt(q)||world.isOutsideBuildHeight(q)
                        ||!world.getWorldBorder().isWithinBounds(q)||!world.getEntities(null,new AABB(q)).isEmpty())continue;
                    var material=j!=0?Blocks.POLISHED_BLACKSTONE_BRICKS:y%4==0?Blocks.AMETHYST_BLOCK:Blocks.CRYING_OBSIDIAN;
                    if(journal.place(world,q,material.defaultBlockState()))cells.add(q);
                }
            }
            ribs.add(new Rib(base,cells));
        }
        journal.save();
    }
    void breakTo(ServerLevel world,BlockJournal journal,int count,RiftService fx){
        while(broken<Math.min(count,ribs.size())){
            var rib=ribs.get(broken++);
            for(var pos:rib.blocks)journal.peel(world,pos);
            if(fx!=null&&!rib.blocks.isEmpty()){
                var q=rib.base;
                fx.bossEffect(me.copimine.fabric.Protocol.Fx.DEBRIS,q.getX()+.5,q.getY(),q.getZ()+.5,
                    2,0,0,0xCEACFF,26,"vault");
                fx.bossSound(q.getX(),q.getY(),q.getZ(),net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,1.3f,.62f);
            }
        }
    }
    int blocks(){return ribs.stream().skip(broken).mapToInt(r->r.blocks.size()).sum();}
}
