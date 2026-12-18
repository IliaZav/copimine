package me.copimine.fabric.event;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.world.phys.Vec3;

/** Locked geometry for forms III and IV. Planning never follows a target after the tell. */
final class LateGuardianGeometry {
    static final double VENT_RADIUS=2.15, VENT_HEIGHT=4.8;
    static final int FISSURE_SECOND=14, FISSURE_WARNING=28;
    record Vent(Vec3 base,int delay) {}

    static List<Vent> fissure(Vec3 target,double facing,ArenaConfig arena,DoubleBinaryOperator floor){
        var tangent=new Vec3(Math.cos(facing),0,Math.sin(facing));
        var side=new Vec3(-tangent.z,0,tangent.x);
        var cells=new ArrayList<Vent>(7);
        // A fork around the locked player, not an arbitrary ring around the room.
        // Leave the two exits along the main axis free; second pulse follows the
        // arms of the fork and never changes lanes to chase a dodge.
        add(cells,target,0,arena,floor);
        for(double sign:new double[]{-1,1}){
            add(cells,target.add(side.scale(4.5*sign)).add(tangent.scale(-.55)),0,arena,floor);
            add(cells,target.add(side.scale(5.35*sign)).add(tangent.scale(-4.3)),FISSURE_SECOND,arena,floor);
            add(cells,target.add(side.scale(5.35*sign)).add(tangent.scale(4.3)),FISSURE_SECOND,arena,floor);
        }
        return List.copyOf(cells);
    }

    private static void add(List<Vent> cells,Vec3 center,int delay,ArenaConfig arena,DoubleBinaryOperator floor){
        if(arena.distanceSqr(center.x,center.z)>Math.pow(arena.radius()-VENT_RADIUS-.35,2))return;
        double y=floor.applyAsDouble(center.x,center.z);
        if(Double.isFinite(y))cells.add(new Vent(new Vec3(center.x,y,center.z),delay));
    }

    static boolean insideVent(Vec3 point,Vec3 base){
        var d=point.subtract(base);
        return d.horizontalDistanceSqr()<=VENT_RADIUS*VENT_RADIUS && d.y>=-.2 && d.y<VENT_HEIGHT;
    }

    /** Intersect the actual round arena wall, not a guessed diameter from the boss. */
    static Vec3 arenaEnd(Vec3 origin,Vec3 direction,ArenaConfig arena,double maxRange){
        double x=origin.x-arena.x(),z=origin.z-arena.z();
        double a=direction.horizontalDistanceSqr();
        double c=x*x+z*z-(double)arena.radius()*arena.radius();
        if(c>.01)return origin;
        if(a<1e-8)return origin.add(direction.scale(maxRange));
        double b=x*direction.x+z*direction.z;
        double exit=(-b+Math.sqrt(Math.max(0,b*b-a*c)))/a;
        return origin.add(direction.scale(Math.clamp(exit,0,maxRange)));
    }
}
