package me.copimine.client;
import net.minecraft.world.phys.Vec3;import me.copimine.fabric.finalrift.GuardPose;
public class TraceSockets{ public static void main(String[] args){var pose=PhaseFourMotion.sample(0,0,0,0,0);for(int slot=0;slot<4;slot++){var x=GuardPose.scale(SealAscensionLimbs.points(slot,Vec3.ZERO,0,pose,0,Double.NaN,null,Double.NaN,1),Vec3.ZERO,GuardPose.MASS);System.out.println(slot+" "+LivingGrip.point(x.getFirst())+" "+LivingGrip.point(x.get(Math.min(3,x.size()-1)))+" "+LivingGrip.point(x.getLast()));}}}
