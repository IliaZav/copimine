package me.copimine.client;

import java.util.*;
import java.util.function.DoublePredicate;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Native 26.4 block-collision and actual voxel shapes, without starting a server, graphics or sound. */
public final class TripNativeCollisionTrial {
    record Grid(Map<BlockPos,BlockState> map,WorldBorder border) implements CollisionGetter {
        Grid(){this(new HashMap<>(),new WorldBorder());}
        public WorldBorder getWorldBorder(){return border;}
        public BlockGetter getChunkForCollisions(int x,int z){return this;}
        public List<VoxelShape> getEntityCollisions(Entity e,AABB a){return List.of();}
        public BlockEntity getBlockEntity(BlockPos p){return null;}
        public BlockState getBlockState(BlockPos p){return map.getOrDefault(p,Blocks.AIR.defaultBlockState());}
        public FluidState getFluidState(BlockPos p){return getBlockState(p).getFluidState();}
        public int getMinY(){return -64;}
        public int getHeight(){return 384;}
    }
    static int checks=0;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static DoublePredicate at(Grid grid,double x,double y,double z){return d->TripCameraCollision.clear(grid,p->true,null,x,y+d,z);}
    public static void main(String[] args){
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        var grid=new Grid();
        final double x=.5,y=1.62,z=.5;
        ok(TripCameraRig.safeOffset(1.7,at(grid,x,y,z))==1.7,"open native geometry");
        // The actual lower half of a vanilla slab is a ceiling.
        grid.map().put(new BlockPos(0,3,0),Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.BOTTOM));
        double ceiling=TripCameraRig.safeOffset(1.8,at(grid,x,y,z));
        ok(ceiling>1.196&&ceiling<=1.2,"bottom slab ceiling collision "+ceiling);
        ok(at(grid,x,y,z).test(ceiling)&&!at(grid,x,y,z).test(ceiling+.003),"slab boundary exact");
        grid.map().clear();
        grid.map().put(new BlockPos(0,0,0),Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
        double floor=TripCameraRig.safeOffset(-1.3,at(grid,x,y,z));
        ok(floor>=-.44&&floor<-.437,"top slab floor collision "+floor);
        ok(at(grid,x,y,z).test(floor)&&!at(grid,x,y,z).test(floor-.003),"floor boundary");
        grid.map().clear();
        grid.map().put(new BlockPos(1,2,0),Blocks.STONE.defaultBlockState());
        double beside=TripCameraRig.safeOffset(1.8,at(grid,.81,y,z));
        ok(beside>.197&&beside<=.20,"horizontal near-plane hits wall "+beside);
        ok(TripCameraRig.safeOffset(1.8,at(grid,.5,y,z))==1.8,"wall does not touch interior camera");
        grid.map().clear();
        ok(!TripCameraCollision.clear(grid,p->p.getX()<16,null,15.85,1.62,.5),"unloaded border peek");
        ok(TripCameraCollision.clear(grid,p->p.getX()<16,null,15.5,1.62,.5),"loaded chunk false negative");
        // Sweep every collision-sampled point on real solid/slab shapes. No tunneled vertical offset.
        for(int i=0;i<60;i++){
            int h=2+i%4;grid.map().clear();
            grid.map().put(new BlockPos(0,h,0),i%2==0?Blocks.STONE.defaultBlockState():Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
            var clear=at(grid,x,y,z);double got=TripCameraRig.safeOffset(2.85,clear);
            ok(clear.test(got),"camera inside block");
            for(int j=0;j<=30;j++)ok(clear.test(got*j/30.),"noncontinuous native shape");
        }
        Bootstrap.realStdoutPrintln(String.format(Locale.ROOT,"TRIP_NATIVE_VOXELS_PASS checks=%d slabCeiling=%.4f slabFloor=%.4f wallMargin=%.4f unloadedCornerDenied=true sweptNativeVoxels=true",checks,ceiling,floor,beside));
    }
}
