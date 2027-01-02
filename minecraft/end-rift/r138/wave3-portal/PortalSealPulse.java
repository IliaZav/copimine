package me.copimine.fabric.event;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.TrailParticleOption;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;

/** Cosmetic only. Called after the real hold has selected its current live sessions. */
final class PortalSealPulse {
    static final int COLD = 0xBC96EE, HOT = 0xEFE2FF;
    static final int FLIGHT = 7;

    static void emit(ServerLevel level, Vec3 base, List<ServerPlayer> seats,
                     List<ServerPlayer> audience, Map<UUID,ServerPlayer> viewers,
                     long tick, int oldPct, int pct) {
        boolean broke = oldPct > 0 && oldPct > pct;
        // Native flight is short; a broken channel cannot leave a sustained inward flow.
        boolean stream = !seats.isEmpty() && (tick % 4 == 0 || (oldPct > pct));
        if (!broke && !stream) return;
        Vec3 heart = base.add(0, 2.38, 0);
        for (ServerPlayer viewer : audience) {
            if (viewers.get(viewer.getUUID()) != viewer || viewer.level() != level || viewer.isSpectator()
                    || !viewer.isAlive() || viewer.connection == null || viewer.hasDisconnected()
                    || viewer.position().distanceToSqr(heart) > 32*32) continue;
            if (broke) {
                // Stored charge vents outward only once, on an observed server progress loss.
                int rays = oldPct >= 8 ? 4 : 2;
                for (int ray = 0; ray < rays; ray++) {
                    double angle = (ray + .25) * 2 * Math.PI/rays;
                    double reach = .55 + .85 * oldPct/100.;
                    Vec3 tip = heart.add(Math.cos(angle)*reach, (ray%2==0?.34:-.20)*reach, Math.sin(angle)*reach);
                    var vent = new TrailParticleOption(tip, 0xA889B4, FLIGHT);
                    level.sendParticles(viewer,vent,false,false,heart.x,heart.y,heart.z,1,0,0,0,0);
                }
            }
            if (!stream) continue;
            for (ServerPlayer seat : seats) {
                double yaw = Math.toRadians(seat.getYRot());
                double hand = seat.getMainArm() == HumanoidArm.RIGHT ? -.31 : .31;
                Vec3 from = new Vec3(seat.getX()+Math.cos(yaw)*hand-Math.sin(yaw)*.22,
                        seat.getEyeY()-.42, seat.getZ()+Math.sin(yaw)*hand+Math.cos(yaw)*.22);
                var mote = new TrailParticleOption(heart, pct >= 75 ? HOT : COLD, FLIGHT);
                level.sendParticles(viewer, mote, false, false, from.x, from.y, from.z, 2, .035,.035,.035,0);
            }
        }
    }
    private PortalSealPulse() {}
}