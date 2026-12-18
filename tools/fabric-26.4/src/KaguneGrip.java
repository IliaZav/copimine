package me.copimine.fabric;

import net.minecraft.world.phys.Vec3;

/** Same moving hold point for server restraint and the client tip. */
public final class KaguneGrip {
    private KaguneGrip(){}
    public static Vec3 hook(Vec3 outward,double t){
        double u=Math.clamp(t,0,1);
        double ease=u*u*(3-2*u);
        double curl=Math.sin(Math.PI*u);
        return new Vec3(outward.x*.85*ease-outward.z*.9*curl,
                .16+2.35*ease,outward.z*.85*ease+outward.x*.9*curl);
    }
}
