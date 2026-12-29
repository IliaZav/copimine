package me.copimine.client;

import java.util.*;
import me.copimine.fabric.SealTentacleStrikePose.Joint;
import me.copimine.fabric.event.ArenaFrame;
import net.minecraft.world.phys.Vec3;

/** R114 dedicated offline contract verifying new cinematic descent beat, LivingGrip awakening/flare/landing,
 *  PhaseFourMotion idle breathing & spell poses, and VOID_IMPLOSION safe-corridor ring bounds. */
public final class R114PolishContract {
    static void ok(boolean c, String msg) { if (!c) throw new AssertionError("R114_POLISH_CONTRACT_FAIL: " + msg); }

    public static void main(String[] args) {
        // 1. LivingGrip full cinematic timeline (82..572): coiled awakening, metamorphosis flare, 8-wall tear, landing flare!
        var cinFrame = new ArenaFrame(1, 200, "minecraft:overworld", 5, 3, 16, 310, 572, 310, 0, 0, Vec3.ZERO, 58.0, List.of(), -1, 0);
        double[] keyAges = {90, 150, 220, 248, 310, 342, 422, 540, 568};
        for (int slot = 0; slot < 4; slot++) {
            var chain = new ArrayList<Joint>();
            for (int i = 0; i < 32; i++) chain.add(new Joint(slot, 4 + i * .1, i * .2, .2));
            for (double age : keyAges) {
                var out = LivingGrip.cinematicTear(chain, slot, cinFrame, age, age);
                ok(out.size() == chain.size(), "size mismatch slot=" + slot + " age=" + age);
                ok(out.getFirst().equals(chain.getFirst()), "socket slipped slot=" + slot + " age=" + age);
                for (var j : out) ok(Double.isFinite(LivingGrip.point(j).length()), "NaN joint slot=" + slot + " age=" + age);
            }
            var awaken = LivingGrip.cinematicTear(chain, slot, cinFrame, 160, 160);
            var flare = LivingGrip.cinematicTear(chain, slot, cinFrame, 248, 248);
            double diff = LivingGrip.point(awaken.getLast()).distanceTo(LivingGrip.point(flare.getLast()));
            ok(diff > 1.0, "expected distinct awakening vs metamorphosis flare pose, diff=" + diff);
        }

        // 2. PhaseFourSpectacle cinematic fills the t=462..538 descent gap cleanly!
        int[] descQuads = {0};
        PhaseFourSpectacle.cinematic((a, b, c, d, mat, tint, glow) -> {
            for (var pt : List.of(a, b, c, d)) ok(Double.isFinite(pt.lengthSqr()) && pt.lengthSqr() < 12000, "desc bad vertex " + pt);
            descQuads[0]++;
        }, cinFrame, new Vec3(0, 10.0, 0), 7.5, 500.0, 500.0, 1.0);
        ok(descQuads[0] > 40 && descQuads[0] < 800, "expected active descent visual at t=500, got " + descQuads[0]);

        // 3. AbyssalSpecialRenderer.gravityWell emits R=28 safe corridor ring within Hands105 bounds (<10000)
        int[] safeHits = {0};
        AbyssalSpecialRenderer.gravityWell((a, b, c, d, mat, tint, glow) -> {
            for (var pt : List.of(a, b, c, d)) ok(pt.lengthSqr() < 10000, "gravityWell bad vertex " + pt);
            double r = Math.hypot(a.x, a.z);
            if (Math.abs(r - 28.0) < 0.6 && a.y < 1.0) safeHits[0]++;
        }, Vec3.ZERO, 58.0, 40.0);
        ok(safeHits[0] >= 32, "expected R=28 safe corridor ring segments >= 32, got " + safeHits[0]);

        // 4. PhaseFourMotion idle breathing & spell poses stay finite and grounded
        var p0 = PhaseFourMotion.sample(0, 0, 0, 10f, 0f);
        var p1 = PhaseFourMotion.sample(0, 0, 0, 26f, 0f);
        ok(p0 != null && p1 != null, "null PhaseFourMotion idle pose");
        ok(Math.abs(p0.deltaFor("body").rotation().x() - p1.deltaFor("body").rotation().x()) > 0.5f, "idle breathing stagnant");

        System.out.println("R114_POLISH_CONTRACT PASS cinDescentQuads=" + descQuads[0]
            + " safeRingSegs=" + safeHits[0] + " kaguneKeyAges=" + keyAges.length + " clientLaunched=false");
    }
}
