package me.copimine.client;

import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.ArenaFrame;
import me.copimine.fabric.SealSceneTimeline;
import me.copimine.client.SealSceneMesh.Sink;
import static me.copimine.client.AstralVault.*;

/** Rigid lamellae rotate on paired shoulder pins. No billboard or camera dependency. */
final class GuardianRegalia {
    static double beat(int id,double t,int impact){
        return switch(id){
            case 27 -> 340;
            case 28 -> t<102.5?96:t<115.5?109:122;
            case 29 -> 64;
            case 30 -> t<90.5?58:123;
            default -> impact;
        };
    }
    static void emit(Sink sink,ArenaFrame f,Vec3 feet,double yaw,double h,double dt,double alpha){
        // Kept only for old renderer bindings. This visual layer is not part of the encounter.
    }

    /** Return stroke after each ceiling discharge. Fragments stay outside the inner combat lanes. */
    static void keystones(Sink s,Vec3 roof,double radius,double height,double age,double fade){
        // Kept only for old renderer bindings. This visual layer is not part of the encounter.
    }
}
