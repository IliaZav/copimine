package me.copimine.fabric;

import net.minecraft.world.phys.Vec3;

/** Same time and path for local presentation and server collision. */
public record SiegeBallistics(Vec3 origin, Vec3 target, boolean cannon) {
    public int duration(){return cannon?32:48;}
    public Vec3 at(double ticks){
        double t=Math.clamp(ticks/duration(),0,1);
        return origin.lerp(target,t).add(0,(cannon?12:32)*t*(1-t),0);
    }
}
