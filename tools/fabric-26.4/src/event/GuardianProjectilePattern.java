package me.copimine.fabric.event;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Fixed velocities captured by the same frame that announces a Guardian shot. */
final class GuardianProjectilePattern {
    static final int TIME_TO_LIVE=160;
    private static final double STEP=.225;

    private GuardianProjectilePattern(){}

    static List<Vec3> lock(GuardianDirector.Skill skill,Vec3 source,Vec3 target){
        var direction=target.subtract(source);
        if(direction.lengthSqr()<1e-8)return List.of();
        if(skill==GuardianDirector.Skill.CHEST)return List.of(direction.normalize().scale(.55));
        if(skill!=GuardianDirector.Skill.FAN || direction.horizontalDistanceSqr()<1e-8)return List.of();
        var forward=direction.normalize().scale(.44);
        var result=new ArrayList<Vec3>(7);
        for(int i=-3;i<=3;i++)result.add(forward.yRot((float)(i*STEP)));
        return List.copyOf(result);
    }

    static Vec3 edge(Vec3 from,Vec3 velocity,Vec3 center,double limit){
        if(velocity.horizontalDistanceSqr()<1e-8)return from.add(velocity.scale(TIME_TO_LIVE));
        double x=from.x-center.x,z=from.z-center.z;
        double a=velocity.horizontalDistanceSqr(),b=x*velocity.x+z*velocity.z;
        double discriminant=b*b-a*(x*x+z*z-limit*limit);
        if(discriminant<=0)return from;
        double ticks=(-b+Math.sqrt(discriminant))/a;
        return from.add(velocity.scale(Math.clamp(ticks,0,TIME_TO_LIVE)));
    }
}
