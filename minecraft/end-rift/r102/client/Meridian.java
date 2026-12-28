package me.copimine.client;

import net.minecraft.world.phys.Vec3;
import me.copimine.client.SealSceneMesh.Sink;
import static me.copimine.client.AstralVault.*;

/** Eight counterweighted arms span the vault. The middle stays open for the real attack lanes. */
final class Meridian {
    static double response(int family,double a,double t,int n){
        return switch(family){
            case 1 -> Math.pow(.5+.5*Math.cos(a-t*.061),4);
            case 2 -> .5+.5*Math.sin(t*.109);
            case 3 -> .5+.5*Math.sin(t*.081-(n%2)*Math.PI);
            case 4 -> .5+.5*Math.cos(3*a+t*.084);
            case 5 -> Math.pow(Math.cos(a+t*.018),6);
            case 6 -> Math.pow(Math.sin(a),8);
            default -> 0;
        };
    }
    static void emit(Sink s,Vec3 c,double r,double h,double clock,double reveal,double alpha,int family,double power){
        // Kept only for old renderer bindings. This visual layer is not part of the encounter.
    }
}
