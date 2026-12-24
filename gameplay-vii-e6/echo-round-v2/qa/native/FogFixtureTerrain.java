package me.copimine.fabric.test;

import java.util.List;
import me.copimine.fabric.WaveFiveFogFrame.Refuge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Checks sent geometry against the actual loaded collision world, never the fog controller predicate. */
final class FogFixtureTerrain {
    private FogFixtureTerrain() {}
    static Vec3 center(Refuge r) { return new Vec3(r.x()+r.side()/2.0, r.floor16()/16.0, r.z()+r.side()/2.0); }
    static AABB bounds(Refuge r) {
        return new AABB(r.x(),r.floor16()/16.0,r.z(),r.x()+r.side(),r.ceiling16()/16.0,r.z()+r.side());
    }
    static void validate(ServerLevel world, List<Refuge> rooms) {
        for(int i=0;i<rooms.size();i++){
            var r=rooms.get(i);
            check(r.side()>=1&&r.side()<=3&&r.ceiling16()-r.floor16()>=28,"invalid volume: "+r);
            for(int j=0;j<i;j++)check(!bounds(rooms.get(j)).intersects(bounds(r)),"overlapping refuges");
            double y=r.floor16()/16.0;
            for(int x=r.x();x<r.x()+r.side();x++)for(int z=r.z();z<r.z()+r.side();z++){
                var foot=new Vec3(x+.5,y,z+.5);
                check(Math.abs(top(world,foot)-y)<.071&&free(world,foot),"unloaded, obstructed or flying refuge floor: "+r+" at "+foot);
            }
        }
    }
    static double supportedArenaY(ServerLevel world,double x,double z,double reportedHeight){
        // A fresh heightmap can still expose its build-floor sentinel before a
        // new fixture chunk is loaded. Accept only real, dry collision support.
        for(int dy:new int[]{0,4,-4,8,-8,12,16}){
            double y=top(world,new Vec3(x,reportedHeight+dy,z));
            if(Double.isFinite(y)&&free(world,new Vec3(x,y,z)))return y;
        }
        return Double.NaN;
    }
    static double top(ServerLevel world,Vec3 at) {
        if(!world.hasChunkAt(BlockPos.containing(at)))return Double.NaN;
        var hit=world.clip(new ClipContext(at.add(0,1.3,0),at.add(0,-2.5,0),ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,CollisionContext.empty()));
        return hit.getType()==HitResult.Type.BLOCK&&hit.getDirection()==Direction.UP?hit.getLocation().y:Double.NaN;
    }
    static boolean free(ServerLevel world,Vec3 at) {
        var box=new AABB(at.x-.29,at.y+.008,at.z-.29,at.x+.29,at.y+1.79,at.z+.29);
        return world.hasChunkAt(BlockPos.containing(at))&&world.noCollision(null,box)&&!world.containsAnyLiquid(box);
    }
    static boolean outside(List<Refuge> rooms,Vec3 at) {
        return rooms.stream().noneMatch(r->bounds(r).inflate(.20,0,.20).contains(at));
    }
    static Vec3 availableOutside(ServerLevel world,List<Refuge> rooms,Vec3 anchor) {
        for(int radius:new int[]{15,18,12,22,10,26})
            for(int i=0;i<24;i++){
                double phase=i*Math.PI/12;
                var at=anchor.add(Math.sin(phase)*radius,0,Math.cos(phase)*radius);
                var feet=new Vec3(at.x,top(world,at),at.z);
                if(Double.isFinite(feet.y)&&outside(rooms,feet)&&free(world,feet))return feet;
            }
        throw new AssertionError("no loaded true ground outside W5 refuges");
    }
    static Vec3 outsideOnWalk(ServerLevel world,List<Refuge> rooms,Vec3 in) {
        for(int i=0;i<8;i++){
            double angle=i*Math.PI/4;
            var at=in.add(Math.cos(angle)*2.65,0,Math.sin(angle)*2.65);
            boolean valid=true;
            for(int j=1;j<=16;j++){
                var point=in.lerp(at,j/16.0);
                double y=top(world,point);
                if(!Double.isFinite(y)||Math.abs(y-in.y)>.05||!free(world,point)){valid=false;break;}
            }
            if(valid&&outside(rooms,at))return at;
        }
        throw new AssertionError("no walkable ground curve in or out of real refuge "+in);
    }
    static void park(ServerPlayer p,Vec3 at) {
        p.snapTo(at.x,at.y,at.z,0,0);
        p.setDeltaMovement(Vec3.ZERO);
        p.connection.resetPosition();
        p.connection.handleMovePlayer(new ServerboundMovePlayerPacket.StatusOnly(true,false));
    }
    static void step(ServerPlayer p,Vec3 dest) {
        var diff=dest.subtract(p.position());
        Vec3 next=diff.length()<=.17?dest:p.position().add(diff.normalize().scale(.17));
        check(!p.hasDisconnected()&&Double.isFinite(next.x+next.y+next.z),"synthetic walker tried invalid coordinates");
        p.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(next.x,next.y,next.z,true,false));
        // Vanilla 26.4 allows one position update per CLIENT tick; a native
        // server/listener tick alone does not clear this separate receipt.
        ServerboundClientTickEndPacket.INSTANCE.handle(p.connection);
    }
    static void check(boolean valid,String message) { if(!valid)throw new AssertionError(message); }
}
