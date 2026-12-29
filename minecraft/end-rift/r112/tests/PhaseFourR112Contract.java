package me.copimine.client;

import java.util.*;
import me.copimine.fabric.SealTentacleStrikePose.Joint;
import me.copimine.fabric.event.AbyssalSpecials;
import me.copimine.fabric.event.ArenaFrame;
import me.copimine.fabric.event.SealClock;
import net.minecraft.world.phys.Vec3;

/** Dedicated JVM Phase IV R112 visual/geometry/math contract check (no Minecraft window or OpenGL). */
public final class PhaseFourR112Contract {
    static void ok(boolean c, String msg) { if (!c) throw new AssertionError("P4_R112_CONTRACT_FAIL: " + msg); }

    public static void main(String[] args) {
        Vec3 heading = new Vec3(1.0, 2.3, 0.0);

        // 1. Deterministic 1:1 Celestial Storm impact zones (waves 1=6, 2=8, 3=11 incl. center zenith)
        var w1 = AbyssalSpecials.stormImpacts(Vec3.ZERO, 58.0, heading, 1);
        var w2 = AbyssalSpecials.stormImpacts(Vec3.ZERO, 58.0, heading, 2);
        var w3 = AbyssalSpecials.stormImpacts(Vec3.ZERO, 58.0, heading, 3);
        ok(w1.size() == 6 && w2.size() == 8 && w3.size() == 11, "storm wave counts " + w1.size() + "/" + w2.size() + "/" + w3.size());
        ok(w3.getLast().distanceTo(Vec3.ZERO) < 1e-6, "wave 3 final meteor at center zenith");
        ok(AbyssalSpecials.inStormImpact(w1.getFirst().add(2.0, 0, 2.0), w1.getFirst()), "storm hit inside radius");
        ok(!AbyssalSpecials.inStormImpact(w1.getFirst().add(8.0, 0, 0), w1.getFirst()), "storm safe outside radius");

        // 2. Celestial Storm mesh + rails budget & finite vertex bounds across all 158 ticks
        int maxStormQuads = 0, maxStormRails = 0;
        for (int i = 0; i <= AbyssalSpecials.STORM_END * 2; i++) {
            double age = i * 0.5;
            int[] count = {0};
            SealSceneMesh.Sink sink = (a, b, c, d, mat, tint, glow) -> {
                for (var pt : List.of(a, b, c, d)) ok(Double.isFinite(pt.lengthSqr()) && pt.lengthSqr() < 12000, "storm bad vertex " + pt);
                count[0]++;
            };
            AbyssalSpecialRenderer.celestialStorm(sink, Vec3.ZERO, 58.0, heading, age);
            maxStormQuads = Math.max(maxStormQuads, count[0]);
            var rails = AbyssalSpecialRenderer.stormRails(Vec3.ZERO, 58.0, heading, age);
            maxStormRails = Math.max(maxStormRails, rails.size());
            if (age == AbyssalSpecials.STORM_W1_STRIKE || age == AbyssalSpecials.STORM_W2_STRIKE || age == AbyssalSpecials.STORM_W3_STRIKE) {
                ok(count[0] > 300, "storm missing peak geometry at age=" + age + " quads=" + count[0]);
                ok(!rails.isEmpty(), "storm missing crater rails at age=" + age);
            }
        }
        ok(maxStormQuads < 5800, "storm quad budget exceeded: " + maxStormQuads);
        ok(AbyssalSpecialRenderer.stormRails(Vec3.ZERO, 58.0, heading, AbyssalSpecials.STORM_END).isEmpty(), "storm rails expire cleanly");

        // 3. PhaseFourSpectacle cinematic across all 572 ticks + combat (normal, enraged, 4-player grab)
        int maxCinQuads = 0, maxCombatQuads = 0;
        var cinFrame = new ArenaFrame(1, 200, "minecraft:overworld", 5, 3, 16, 310, 572, 310, 0, 0, Vec3.ZERO, 58.0, List.of(), -1, 0);
        for (int t = 0; t <= 572; t += 2) {
            int[] count = {0};
            SealSceneMesh.Sink sink = (a, b, c, d, mat, tint, glow) -> {
                for (var pt : List.of(a, b, c, d)) ok(Double.isFinite(pt.lengthSqr()) && pt.lengthSqr() < 12000, "cin bad vertex " + pt);
                count[0]++;
            };
            PhaseFourSpectacle.cinematic(sink, cinFrame, new Vec3(0, 8.0, 0), 7.5, t, t, 1.0);
            maxCinQuads = Math.max(maxCinQuads, count[0]);
            if (t == 60 || t == 250 || t == 310 || t == 540) ok(count[0] > 60, "missing cinematic beat at t=" + t + " quads=" + count[0]);
        }
        ok(maxCinQuads < 2500, "cinematic quad budget exceeded: " + maxCinQuads);

        List<ArenaFrame.Grip> grips = List.of(
            new ArenaFrame.Grip(0, 11, 21, new Vec3(14, 0, 0), 1, 10),
            new ArenaFrame.Grip(1, 12, 22, new Vec3(-14, 0, 0), 1, 10),
            new ArenaFrame.Grip(2, 13, 23, new Vec3(0, 0, 14), 4, 8),
            new ArenaFrame.Grip(3, 14, 24, new Vec3(0, 0, -14), 0, 6)
        );
        var grabFrame = new ArenaFrame(1, 400, "minecraft:overworld", 5, 3, 0, 0, 0, 0, 5, 200, Vec3.ZERO, 58.0, List.of(), -1, 0, SealClock.IDLE, grips);
        int[] combatCnt = {0};
        PhaseFourSpectacle.combat((a, b, c, d, mat, tint, glow) -> {
            for (var pt : List.of(a, b, c, d)) ok(Double.isFinite(pt.lengthSqr()) && pt.lengthSqr() < 12000, "combat bad vertex " + pt);
            combatCnt[0]++;
        }, grabFrame, Vec3.ZERO, 7.5, true, 0.5, 400.0, 1.0);
        maxCombatQuads = combatCnt[0];
        ok(maxCombatQuads > 200 && maxCombatQuads < 2000, "combat quads out of range: " + maxCombatQuads);

        // 4. ArenaFrame family == 9 + LivingGrip family == 9 stance pin check
        var stormFrame = new ArenaFrame(1, 500, "minecraft:overworld", 5, 3, 0, 0, 0, 0, 9, 350, Vec3.ZERO, 58.0, List.of(), -1, 0,
            new SealClock(44, 44, 100, 14, heading), List.of());
        ok(AbyssalSpecialRenderer.active(stormFrame), "storm frame recognized as active");
        for (int slot = 0; slot < 4; slot++) {
            var chain = new ArrayList<Joint>();
            for (int i = 0; i < 32; i++) chain.add(new Joint(slot, 4 + i * .1, i * .2, .2));
            var s = LivingGrip.spellStance(chain, slot, 9, 0.5, 60);
            ok(s.getFirst().equals(chain.getFirst()) && s.size() == chain.size(), "family 9 socket pinned");
            for (var j : s) ok(Double.isFinite(LivingGrip.point(j).length()), "family 9 NaN");
        }

        System.out.println("PHASE_FOUR_R112_CONTRACT PASS stormWaves=6/8/11 maxStormQuads=" + maxStormQuads
            + " maxStormRails=" + maxStormRails + " maxCinQuads=" + maxCinQuads + " combatQuads=" + maxCombatQuads + " clientLaunched=false");
    }
}
