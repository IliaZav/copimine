package me.copimine.client;

import me.copimine.fabric.event.ArenaFrame;
import net.minecraft.world.phys.Vec3;
import static me.copimine.client.AstralVault.*;

/** Only gameplay-dependent cues belong between the camera and the arena in phase IV. */
public final class SealClarity {
    private SealClarity() {}

    // Do not turn the local first-person head back on during a camera hand-off.
    public static boolean detached(boolean vanilla, Vec3 eye, Vec3 shot) {
        return vanilla || eye.distanceToSqr(shot) >= 1.25 * 1.25;
    }

    /** No persistent runes around a vulnerable actor: the tether is drawn only for a real server grip. */
    static void combat(SealSceneMesh.Sink s, ArenaFrame f, Vec3 pos, double h, boolean enraged,
                       double dt, double time, double fade) {
        if (s == null || f == null || f.phase() != 3 || f.engaged() <= 0 ||
            f.family() != 5 || f.grips().isEmpty() || fade <= .01) return;
        for (var grip : f.grips()) {
            var tip=grip.anchor().add(0, 1.15, 0);
            var src=pos.add(0, h*.62, 0);
            boolean held=grip.stage()==1 || grip.stage()==3, thrown=grip.stage()==4;
            int color=rgba(thrown ? 0xdec89b : held ? 0xce8fbe : 0xb69bc9, .74*fade);
            Vec3 prev=src;
            for (int k=1;k<=5;k++) {
                double u=k/5.;
                Vec3 end=src.lerp(tip,u).add(0,Math.sin(Math.PI*u)*(.62+.08*Math.sin(time*.13+grip.slot())),0);
                line(s,prev,end,.046,.036,color); prev=end;
            }
            // Small target loop at the anchor, no second loop around the boss, no arena-wide trajectory.
            for (int k=0;k<12;k++) {
                double a=k*Math.PI/6, b=(k+1)*Math.PI/6;
                double r=held?.76:1.04;
                line(s,tip.add(Math.cos(a)*r,-.72,Math.sin(a)*r),
                       tip.add(Math.cos(b)*r,-.72,Math.sin(b)*r),.043,.043,color);
            }
        }
    }
}
