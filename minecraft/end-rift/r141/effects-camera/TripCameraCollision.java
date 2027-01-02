package me.copimine.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.CollisionGetter;
import java.util.function.Predicate;
import net.minecraft.world.phys.AABB;

/** Native voxel collision and loaded-chunk clearance; never queries or moves the player on the server. */
public final class TripCameraCollision {
    private TripCameraCollision(){}
    public static boolean clear(Level level,Entity actor,double x,double y,double z){
        return level!=null&&clear(level,level::hasChunkAt,actor,x,y,z);
    }
    /** Same exact native collision query, isolated from the game window for the geometry fixture. */
    static boolean clear(CollisionGetter blocks,Predicate<BlockPos> loaded,Entity actor,double x,double y,double z){
        double h=.26,v=.18;
        return blocks!=null&&loaded!=null&&Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)&&
            loaded.test(BlockPos.containing(x-h,y,z-h))&&loaded.test(BlockPos.containing(x-h,y,z+h))&&
            loaded.test(BlockPos.containing(x+h,y,z-h))&&loaded.test(BlockPos.containing(x+h,y,z+h))&&
            blocks.noBlockCollision(actor,new AABB(x-h,y-v,z-h,x+h,y+v,z+h));
    }
}
