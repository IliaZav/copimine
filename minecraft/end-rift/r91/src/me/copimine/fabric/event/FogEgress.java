package me.copimine.fabric.event;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.level.block.Blocks;
import me.copimine.fabric.*;

/** Short, bounded escape for the same Wave V actor after a shelter expands. */
public final class FogEgress {
    static final int[][] DIR={{1,0},{0,1},{-1,0},{0,-1}};
    static final int[] HEIGHTS={0,1,-1};
    private record Node(Vec3 feet,int depth){}
    static boolean loaded(ServerLevel w,AABB box){
        for(int x=(int)Math.floor(box.minX)>>4;x<=((int)Math.floor(box.maxX)>>4);x++)
            for(int z=(int)Math.floor(box.minZ)>>4;z<=((int)Math.floor(box.maxZ)>>4);z++)
                if(!w.hasChunkAt(new BlockPos(x<<4,0,z<<4)))return false;
        return true;
    }
    private static double floor(ServerLevel w,BlockPos cell){
        if(!w.hasChunkAt(cell)||!w.getWorldBorder().isWithinBounds(cell))return Double.NaN;
        var below=cell.below();
        var state=w.getBlockState(below);
        if(!state.getFluidState().isEmpty()||state.is(Blocks.MAGMA_BLOCK)||state.is(Blocks.CAMPFIRE)
           ||state.is(Blocks.SOUL_CAMPFIRE))return Double.NaN;
        var shape=state.getCollisionShape(w,below);
        return shape.isEmpty()?Double.NaN:below.getY()+shape.max(Direction.Axis.Y);
    }
    private static boolean clear(ServerLevel w,Entity mob,AABB box){
        return loaded(w,box)&&w.getWorldBorder().isWithinBounds(BlockPos.containing(box.minX,box.minY,box.minZ))
            &&w.getWorldBorder().isWithinBounds(BlockPos.containing(box.maxX,box.maxY,box.maxZ))
            &&!w.containsAnyLiquid(box)&&w.noBlockCollision(mob,box);
    }
    // A knock-up is not a step. Only seed the walk from the first supporting floor
    // directly below the actor, with its entire vertical swept volume unobstructed.
    static Vec3 landing(ServerLevel w,Entity mob,Vec3 feet,AABB shape){
        var start=BlockPos.containing(feet);
        for(int i=0;i<=2;i++){
            double y=floor(w,start.below(i));
            if(!Double.isFinite(y))continue;
            double drop=feet.y-y;
            if(drop<.001||drop>2.5)return feet;
            var swept=shape.expandTowards(0,-drop,0).deflate(.001);
            if(!clear(w,mob,swept))return feet;
            var at=shape.move(0,-drop,0);
            if(w.noBlockCollision(mob,at.deflate(.002).move(0,-.015,0)))return feet;
            return new Vec3(feet.x,y,feet.z);
        }
        return feet;
    }
    public static Vec3 exit(ServerLevel w,ArenaConfig a,List<WaveFiveFogFrame.Refuge> refuges,Mob mob){
        var direct=WaveFiveShelterTerrain.mobExit(w,a,refuges,mob);
        if(direct!=null)return direct;
        var r=RiftService.get();
        if(!r.waveFiveRunning()||w!=r.bossWorld()||!(mob instanceof RiftMobs.Riftling e)
            ||e.role()!=5||e.generation()!=r.bossGeneration())return null;
        var origin=mob.position();
        if(!Double.isFinite(origin.lengthSqr())||!w.hasChunkAt(BlockPos.containing(origin)))return null;
        var shape=mob.getBoundingBox();
        var q=new ArrayDeque<Node>();
        var seen=new HashSet<BlockPos>();
        var feet=landing(w,mob,origin,shape);
        if(!WaveFiveShelterTerrain.inHazard(w,a,feet))feet=origin;
        q.add(new Node(feet,0));seen.add(BlockPos.containing(feet));
        int visits=0;
        while(!q.isEmpty()&&visits++<180){
            var node=q.removeFirst();var p=node.feet();
            var box=shape.move(p.subtract(origin));
            if(node.depth()>0&&!WaveFiveShelterTerrain.mobOverlaps(refuges,box.inflate(.035,0,.035))
               &&w.getEntities(mob,box.inflate(.075,0,.075),x->x instanceof LivingEntity&&x.isAlive()).isEmpty()){
                System.out.println("W5_CURVED_EGRESS steps="+node.depth()+" checked="+visits+" sameEntity=true drop="+(origin.y-feet.y));
                return p;
            }
            if(node.depth()>=9)continue;
            var c=BlockPos.containing(p);
            for(int[] dir:DIR){
                double x=c.getX()+dir[0]+.5,z=c.getZ()+dir[1]+.5;
                if(a.distanceSqr(x,z)>Math.pow(a.radius()-1,2)||Math.hypot(x-origin.x,z-origin.z)>10)continue;
                for(int dy:HEIGHTS){
                    var cell=c.offset(dir[0],dy,dir[1]);
                    if(seen.contains(cell))continue;
                    double y=floor(w,cell);
                    if(!Double.isFinite(y)||Math.abs(y-p.y)>1.05)continue;
                    var n=new Vec3(x,y,z);
                    var b=shape.move(n.subtract(origin)).deflate(.001);
                    if(!clear(w,mob,b)||!WaveFiveShelterTerrain.inHazard(w,a,n))continue;
                    double crest=Math.max(p.y,n.y);
                    if(!clear(w,mob,box.expandTowards(0,crest-p.y,0).deflate(.001))
                      ||!clear(w,mob,b.expandTowards(0,crest-y,0)))continue;
                    boolean open=true;
                    for(int step=1;step<=5;step++){
                        double t=step*.2;
                        var at=new Vec3(p.x+(x-p.x)*t,crest,p.z+(z-p.z)*t);
                        if(!clear(w,mob,shape.move(at.subtract(origin)).deflate(.004))){open=false;break;}
                    }
                    if(!open)continue;
                    seen.add(cell);q.add(new Node(n,node.depth()+1));break;
                }
            }
        }
        System.out.println("W5_CURVED_EGRESS_UNAVAILABLE feet="+origin+" visited="+visits);
        return null;
    }
}
