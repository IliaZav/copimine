package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.WaveThreePortalFrame;
import net.minecraft.world.phys.Vec3;
import me.copimine.client.WaveThreePortalMesh.Face;
import me.copimine.client.WaveThreePortalMesh.Floor;

/** Engraved crescent pair following the real aperture, not a HUD or a local timer. */
final class PortalSealMesh {
    static List<Face> sample(int stage, int ix, long seed, double age, int pct, int flags,
                             double release, boolean far, Floor floor, Vec3 giant, int side) {
        List<Face> stock = WaveThreeRitualMesh.sample(stage,ix,seed,age,pct,flags,release,far,floor,giant,side);
        if (stock.isEmpty() || (flags & WaveThreePortalFrame.SUSPEND_VIEW) != 0) return stock;
        boolean latched = (stage == WaveThreePortalFrame.SEALED_GUARD || stage == WaveThreePortalFrame.ACTIVE) && pct == 100;
        boolean held = stage == WaveThreePortalFrame.ACTIVE && (flags & WaveThreePortalFrame.HAS_HOLDER) != 0;
        if (!held && !latched) return stock;
        var out = new ArrayList<Face>(stock.size() + 40);
        out.addAll(stock);
        // Two engraved bands climb from the sill and meet at the crown. With progress
        // they also draw in tightly against the membrane. The guarded seal stays latched.
        double t = Math.clamp(pct,0,100) / 100.0;
        double sweep = t;
        int n = far ? 6 : 12;
        double z = (side < 0 ? -1 : 1) * .43;
        for (int hand : new int[]{-1,1}) {
            for (int i=0; i<n && i/(double)n<sweep; i++) {
                // Separate actual inlays by an open joint. Current socket grows only to the server's value.
                double gap = .19/n;
                double a = Math.PI*i/n + gap, b = Math.min(Math.PI*sweep,Math.PI*(i+1.0)/n-gap);
                if (b<=a+.00001) continue;
                int color = latched ? 0xFFB098CF : (i+1.0)/n >= sweep ? 0xFFF7E6FF : 0xFFD8B6FA;
                band(out,a,b,t,z,hand,color);
            }
        }
        // Permanent latch only after the real server capture, never on a client countdown.
        if (latched) WaveThreeRitualMesh.diamond(out,new Vec3(0,3.54,z),.115,0xFFDBC6F4);
        return out;
    }
    private static Vec3 point(double a, double offset, double t, double z, int hand) {
        double x = (1.14-.65*t+offset)*Math.sin(a), y = 2.26-(1.28+offset)*Math.cos(a);
        return new Vec3(hand*x,y,z);
    }
    private static void band(List<Face> out,double a,double b,double t,double z,int hand,int color) {
        Vec3 oa=point(a,.047,t,z,hand), ob=point(b,.047,t,z,hand);
        Vec3 ia=point(a,-.047,t,z,hand), ib=point(b,-.047,t,z,hand);
        if (hand*Math.signum(z)>0) out.add(WaveThreeRitualMesh.face(oa,ob,ib,ia,color));
        else out.add(WaveThreeRitualMesh.face(ia,ib,ob,oa,color));
    }
    private PortalSealMesh() {}
}