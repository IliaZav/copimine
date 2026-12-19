package me.copimine.fabric.event;

import java.util.List;
import me.copimine.fabric.SealTentacleStrikeFrame;
import me.copimine.fabric.SealTentacleStrikePose;
import me.copimine.fabric.SealTentacleStrikePose.Box;
import me.copimine.fabric.SealTentacleStrikePose.Sweep;
import me.copimine.fabric.RiftMobs;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

final class SealTentacleStrikeTerrain {
    static final double DECK_STEP=.45;
    private static final double BASE_GAP=.035, MAX_SAMPLE_SPACING=.36;
    private static final int MAX_FOOT_SAMPLES=80;

    static boolean sameDeck(double y,double deck) {
        return Double.isFinite(y)&&Math.abs(y-deck)<=DECK_STEP;
    }

    /** Loaded-only, including a one-cell margin for neighbor-aware collision queries. */
    static boolean loaded(ServerLevel w,Box v) {
        if(w.isOutsideBuildHeight(BlockPos.containing(v.minX(),v.minY(),v.minZ()))||
           w.isOutsideBuildHeight(BlockPos.containing(v.maxX(),v.maxY(),v.maxZ()))||
           !w.getWorldBorder().isWithinBounds(aabb(v))) return false;
        int x0=Math.floorDiv((int)Math.floor(v.minX())-1,16), z0=Math.floorDiv((int)Math.floor(v.minZ())-1,16);
        int x1=Math.floorDiv((int)Math.floor(v.maxX())+1,16), z1=Math.floorDiv((int)Math.floor(v.maxZ())+1,16);
        if(x1-x0>3||z1-z0>3)return false;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)
            if(!w.hasChunkAt(new BlockPos(x*16,(int)Math.floor(v.minY()),z*16)))return false;
        return true;
    }

    /** Uses Minecraft's actual block shapes, not outline/material or just the sweep box. */
    static boolean clear(ServerLevel w,RiftMobs.Guardian boss,List<Sweep> sweeps) {
        if(sweeps.isEmpty())return true;
        var volume=sweeps.getFirst().bounds();
        for(int i=1;i<sweeps.size();i++)volume=volume.union(sweeps.get(i).bounds());
        if(!loaded(w,volume))return false;
        // Only one chunk/voxel scan for the complete motion segment. Individual sweeps
        // still narrow-phase against the real VoxelShape AABBs (and cheaply prune each).
        for(var shape:w.getBlockCollisions(boss,aabb(volume))) {
            for(var b:shape.toAabbs()) {
                Box obstacle=box(b);
                for(var sweep:sweeps)if(sweep.hits(obstacle))return false;
            }
        }
        return true;
    }

    /** Whole length stays over one real deck, with at least one continuously open escape side. */
    static boolean validFootprint(RiftService service,ServerLevel world,SealTentacleStrikeFrame f) {
        var path=SealTentacleStrikePose.grounded(f);
        double ux=-Math.sin(f.yaw()),uz=Math.cos(f.yaw());
        boolean left=true,right=true;
        var arena=service.bossArena();
        double edge=arena.radius()-.65;
        int sampled=0;
        for(int i=1;i<path.size();i++) {
            var a=path.get(i-1);var b=path.get(i);
            int segments=Math.max(1,(int)Math.ceil(Math.hypot(b.x()-a.x(),b.z()-a.z())/MAX_SAMPLE_SPACING));
            for(int step=i==1?0:1;step<=segments;step++) {
                if(++sampled>MAX_FOOT_SAMPLES)return false;
                double t=step/(double)segments;
                double x=a.x()+(b.x()-a.x())*t,z=a.z()+(b.z()-a.z())*t,r=a.radius()+(b.radius()-a.radius())*t;
                if(arena.distanceSqr(x,z)>edge*edge) return false;
                for(double m:new double[]{-r,0,r}) {
                    double footprintX=x+ux*m,footprintZ=z+uz*m;
                    if(arena.distanceSqr(footprintX,footprintZ)>edge*edge||
                        !openFoot(service,world,footprintX,f.y(),footprintZ))return false;
                }
                double avoid=r+1.15;
                if(left&&(arena.distanceSqr(x+ux*avoid,z+uz*avoid)>edge*edge||
                    !openFoot(service,world,x+ux*avoid,f.y(),z+uz*avoid)))left=false;
                if(right&&(arena.distanceSqr(x-ux*avoid,z-uz*avoid)>edge*edge||
                    !openFoot(service,world,x-ux*avoid,f.y(),z-uz*avoid)))right=false;
                if(!left&&!right) return false;
            }
        }
        return true;
    }

    private static boolean openFoot(RiftService service,ServerLevel w,double x,double deck,double z) {
        Box b=new Box(x-.31,deck+BASE_GAP,z-.31,x+.31,deck+1.94,z+.31);
        if(!loaded(w,b)||!sameDeck(service.bossHazardFloor(x,z,deck),deck))return false;
        var space=aabb(b);
        return !w.containsAnyLiquid(space)&&!w.getBlockCollisions(null,space).iterator().hasNext();
    }

    static Box box(AABB a) { return new Box(a.minX,a.minY,a.minZ,a.maxX,a.maxY,a.maxZ); }
    static AABB aabb(Box b) { return new AABB(b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ()); }
}
