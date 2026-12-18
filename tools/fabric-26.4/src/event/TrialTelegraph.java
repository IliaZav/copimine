package me.copimine.fabric.event;

import net.minecraft.world.phys.Vec3;

/** Trial warnings commit both an action and an aim. No retargeting at contact. */
public record TrialTelegraph(Move move, Vec3 from, Vec3 to, long due) {
    public enum Move {
        WARDEN_THRUST, WARDEN_SWEEP, WARDEN_SONIC,
        QUICK_ARROW, HEAVY_ARROW, ARROW_FAN,
        FANGS, SPEARS, STEP, BEAM
    }

    public static boolean inLine(Vec3 from,Vec3 to,Vec3 body,double width){
        var axis=to.subtract(from);
        if(axis.lengthSqr()<1e-6)return false;
        var rel=body.subtract(from);
        double t=rel.dot(axis)/axis.lengthSqr();
        return t>=0 && t<=1 && rel.subtract(axis.scale(t)).lengthSqr()<=width*width;
    }

    public static boolean inArc(Vec3 from,Vec3 aim,Vec3 body,double radius,double minCos){
        var off=body.subtract(from);
        if(Math.abs(off.y)>1.35 || off.horizontalDistanceSqr()>radius*radius)return false;
        var forward=aim.subtract(from).multiply(1,0,1).normalize();
        return forward.lengthSqr()>.5 && (off.horizontalDistanceSqr()<.01
                || forward.dot(off.multiply(1,0,1).normalize())>=minCos);
    }
}
