package me.copimine.client;

import java.util.*;
import me.copimine.client.ChameleonGuardianGeometry.*;
import me.copimine.fabric.KilnMotion;

/** 720 real ticks (36s) of intentional acting, in the same authored skeleton. Actual pressure release is at tick 340. */
final class PhaseThreeMotion {
    private static final String[] JOINTS = {
        "body", "head", "right_hand", "right_hand_low", "left_hand", "left_hand_low",
        "right_leg", "right_leg_low", "left_leg", "left_leg_low"
    };

    private record Key(float t, float[] r) {}

    private static float[] key(float... x) {
        if (x.length != 30) throw new IllegalArgumentException("joint count");
        return x;
    }

    private static final float[] ZERO = new float[30];
    private static final Key[] ACT = {
        new Key(0, ZERO),
        new Key(55, key(12, 5, -4, -11, -4, 0, -32, 18, -8, -56, 0, 0, -15, -16, 11, -25, 0, 0, -8, 0, 0, 15, 0, 0, -6, 0, 0, 10, 0, 0)),
        new Key(118, key(24, 0, 0, -20, 0, 0, -54, 29, -18, -68, 0, 0, -53, -29, 18, -68, 0, 0, -17, 0, 0, 33, 0, 0, -17, 0, 0, 33, 0, 0)),
        new Key(180, key(9, -8, 0, 4, 6, 0, -70, 25, -25, -46, 0, 0, -62, -19, 25, -44, 0, 0, -10, 0, 0, 20, 0, 0, -10, 0, 0, 20, 0, 0)),
        new Key(242, key(-13, 10, 0, 10, -7, 0, -119, 9, -38, -38, 0, 0, -101, -10, 38, -33, 0, 0, -7, 0, 0, 13, 0, 0, -7, 0, 0, 13, 0, 0)),
        new Key(298, key(-24, 0, 0, 18, 0, 0, -163, 0, -13, -27, 0, 0, -163, 0, 13, -27, 0, 0, -12, 0, 0, 24, 0, 0, -12, 0, 0, 24, 0, 0)),
        new Key(333, key(-13, 0, 0, 8, 0, 0, -153, 2, -15, -12, 0, 0, -153, -2, 15, -12, 0, 0, -19, 0, 0, 34, 0, 0, -19, 0, 0, 34, 0, 0)),
        new Key(340, key(32, 0, 0, -18, 0, 0, -39, 0, -11, 28, 0, 0, -39, 0, 11, 28, 0, 0, -25, 0, 0, 43, 0, 0, -25, 0, 0, 43, 0, 0)),
        new Key(362, key(21, 0, 0, -11, 0, 0, -24, 0, -9, 15, 0, 0, -24, 0, 9, 15, 0, 0, -20, 0, 0, 37, 0, 0, -20, 0, 0, 37, 0, 0)),
        new Key(420, key(-9, -7, 0, 12, 5, 0, -84, 14, -58, -16, 0, 0, -69, -14, 57, -22, 0, 0, -9, 0, 0, 19, 0, 0, -7, 0, 0, 17, 0, 0)),
        new Key(492, key(-16, 0, 0, 15, 0, 0, -126, 0, -46, -17, 0, 0, -126, 0, 46, -17, 0, 0, -6, 0, 0, 13, 0, 0, -6, 0, 0, 13, 0, 0)),
        new Key(545, key(-7, 0, 0, 9, 0, 0, -91, 0, -58, 8, 0, 0, -91, 0, 58, 8, 0, 0, -5, 0, 0, 13, 0, 0, -5, 0, 0, 13, 0, 0)),
        new Key(615, key(7, 8, -2, -3, -6, 0, -34, 4, -21, 14, 0, 0, -22, -5, 18, -4, 0, 0, -5, 0, 0, 11, 0, 0, -4, 0, 0, 9, 0, 0)),
        new Key(680, key(4, 0, 0, -2, 0, 0, -10, 0, -6, 4, 0, 0, -10, 0, 6, 4, 0, 0, -2, 0, 0, 4, 0, 0, -2, 0, 0, 4, 0, 0)),
        new Key(720, ZERO)
    };

    private static float ease(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float tri(float t, float a, float b, float c) {
        if (t <= a || t >= c) return 0f;
        return t <= b ? ease((t - a) / Math.max(1e-4f, b - a)) : 1f - ease((t - b) / Math.max(1e-4f, c - b));
    }

    private static Point lerp(Point a, Point b, float u) {
        return new Point(a.x() + (b.x() - a.x()) * u, a.y() + (b.y() - a.y()) * u, a.z() + (b.z() - a.z()) * u);
    }

    private static void addRot(Map<String, BoneDelta> ds, GuardianPose base, String name, float dx, float dy, float dz) {
        var old = ds.getOrDefault(name, base.deltaFor(name));
        var r = old.rotation();
        ds.put(name, new BoneDelta(old.translation(), new Point(r.x() + dx, r.y() + dy, r.z() + dz), old.scale()));
    }

    private static void applySilhouette(Map<String, BoneDelta> ds, GuardianPose base) {
        var body = ds.getOrDefault("body", base.deltaFor("body"));
        var bs = body.scale();
        ds.put("body", new BoneDelta(body.translation(), body.rotation(), new Point(bs.x() * 1.075f, bs.y(), bs.z() * 1.055f)));
        for (int side : new int[]{-1, 1}) {
            String u = side < 0 ? "left_hand" : "right_hand";
            var ou = ds.getOrDefault(u, base.deltaFor(u));
            var su = ou.scale();
            ds.put(u, new BoneDelta(ou.translation(), ou.rotation(), new Point(su.x() * 1.14f, su.y(), su.z() * 1.10f)));
            String l = u + "_low";
            var ol = ds.getOrDefault(l, base.deltaFor(l));
            var sl = ol.scale();
            ds.put(l, new BoneDelta(ol.translation(), ol.rotation(), new Point(sl.x() * 1.18f, sl.y(), sl.z() * 1.12f)));
        }
    }

    private static float[] offsets(float age) {
        age = Math.clamp(age, 0f, 720f);
        int i = 1;
        while (i < ACT.length - 1 && age > ACT[i].t()) i++;
        var a = ACT[i - 1];
        var b = ACT[i];
        float f = ease((age - a.t()) / Math.max(1f, b.t() - a.t()));
        float[] out = new float[30];
        for (int j = 0; j < 30; j++) out[j] = a.r()[j] + (b.r()[j] - a.r()[j]) * f;
        return out;
    }

    static GuardianPose sampleScoped(int cast, float age, int duration, float life, float speed, NativeRenderers.FormState state) {
        if (state.phase != 2) return PhaseTwoMotion.sampleScoped(cast, age, duration, life, speed, state);
        boolean intro = cast == 27 && duration > 144;
        float t = intro ? PhaseThreeScenery.realIntroAge(age, duration) : Math.max(0f, age);

        // Cast 27: strictly preserve authored ACT[] keyframes + subtle rising tension tremor across t=280..340 into release snap.
        if (cast == 27) {
            GuardianPose base = intro ? sample(t, life) : PhaseTwoMotion.sampleScoped(cast, age, duration, life, speed, state);
            var ds = new HashMap<>(base.deltas());
            if (intro && t >= 275f && t <= 346f) {
                float tremor = tri(t, 275f, 333f, 346f);
                float q1 = (float) Math.sin(t * 2.15f) * tremor;
                float q2 = (float) Math.cos(t * 2.75f) * tremor;
                addRot(ds, base, "body", 1.1f * q1, 0.7f * q2, 0.6f * q1);
                addRot(ds, base, "head", 1.5f * q2, 1.2f * q1, 0.5f * q2);
                addRot(ds, base, "left_hand", 1.8f * q1, 0f, -1.1f * q2);
                addRot(ds, base, "right_hand", -1.8f * q1, 0f, 1.1f * q2);
            }
            applySilhouette(ds, base);
            return PhaseOneMotion.anchor(base, ds);
        }

        // Cast 28 (METEORS): drive directly from KilnMotion.arm(28) + bodyPose(28), head look-up, and leg brace synced to 96, 109, 122.
        if (cast == 28) {
            GuardianPose base = GuardianMotion.sample(0, 0, 0, life, 0);
            var ds = new HashMap<>(base.deltas());
            for (int side : new int[]{-1, 1}) {
                String n = side < 0 ? "left_hand" : "right_hand";
                var a = KilnMotion.arm(28, t, life, side);
                var old = base.deltaFor(n);
                ds.put(n, new BoneDelta(old.translation(), new Point((float) a.upper(), (float) a.twist(), (float) a.out()), old.scale()));
                n += "_low";
                old = base.deltaFor(n);
                ds.put(n, new BoneDelta(old.translation(), new Point((float) a.fore(), 0f, (float) (a.twist() * 0.09)), old.scale()));
            }
            var bp = KilnMotion.bodyPose(28, t);
            addRot(ds, base, "body", (float) bp.pitch(), (float) bp.yaw(), (float) bp.roll());
            float env = ease(t / 12f) * (1f - ease((t - 144f) / 25f));
            float gazeUp = ease(t / 58f) * (1f - ease((t - 86f) / 14f));
            float b0 = tri(t, 86f, 96f, 107f);
            float b1 = tri(t, 99f, 109f, 120f);
            float b2 = tri(t, 112f, 122f, 138f);
            float thrust = b0 + b1 + 1.2f * b2;
            addRot(ds, base, "head", env * (-22f * gazeUp + 12f * thrust), env * (11f * (b0 - b1)), 0f);
            float brace = env * Math.max(0.35f * ease(t / 48f), thrust);
            float shift = env * (b0 - b1);
            addRot(ds, base, "left_leg", -11f * brace - 8f * shift, 0f, -5f * brace);
            addRot(ds, base, "left_leg_low", 20f * brace + 10f * shift, 0f, 0f);
            addRot(ds, base, "right_leg", -11f * brace + 8f * shift, 0f, 5f * brace);
            addRot(ds, base, "right_leg_low", 20f * brace - 10f * shift, 0f, 0f);
            applySilhouette(ds, base);
            return PhaseOneMotion.anchor(base, ds);
        }

        // Cast 29 (FORGE): drive directly from KilnMotion.arm(29) + 3-beat anvil slam body/head/leg choreography synced to 14, 34, 52 & surge 64.
        if (cast == 29) {
            GuardianPose base = GuardianMotion.sample(0, 0, 0, life, 0);
            var ds = new HashMap<>(base.deltas());
            for (int side : new int[]{-1, 1}) {
                String n = side < 0 ? "left_hand" : "right_hand";
                var a = KilnMotion.arm(29, t, life, side);
                var old = base.deltaFor(n);
                ds.put(n, new BoneDelta(old.translation(), new Point((float) a.upper(), (float) a.twist(), (float) a.out()), old.scale()));
                n += "_low";
                old = base.deltaFor(n);
                ds.put(n, new BoneDelta(old.translation(), new Point((float) a.fore(), 0f, (float) (a.twist() * 0.09)), old.scale()));
            }
            var bp = KilnMotion.bodyPose(29, t);
            addRot(ds, base, "body", (float) bp.pitch(), (float) bp.yaw(), (float) bp.roll());
            float env = ease(t / 8f) * (1f - ease((t - 64f) / 14f));
            float slam = tri(t, 10f, 14f, 23f) + tri(t, 30f, 34f, 43f) + 1.25f * tri(t, 48f, 52f, 60f);
            float surge = tri(t, 56f, 64f, 74f);
            addRot(ds, base, "head", env * ((float) (-0.45 * bp.pitch()) + 7f * slam - 15f * surge), 0f, 0f);
            float crouch = env * Math.clamp(0.42f + 0.65f * slam - 0.35f * surge, 0f, 1.3f);
            float stance = env * (tri(t, 10f, 14f, 23f) - tri(t, 30f, 34f, 43f));
            addRot(ds, base, "left_leg", -13f * crouch - 6f * stance, 0f, -7f * env);
            addRot(ds, base, "left_leg_low", 24f * crouch + 8f * stance, 0f, 0f);
            addRot(ds, base, "right_leg", -13f * crouch + 6f * stance, 0f, 7f * env);
            addRot(ds, base, "right_leg_low", 24f * crouch - 8f * stance, 0f, 0f);
            applySilhouette(ds, base);
            return PhaseOneMotion.anchor(base, ds);
        }

        // Cast 30 (KILN): synced arm/torso score with beat-synced leg brace & head counter-stabilization toward active hand.
        if (cast == 30) {
            GuardianPose base = GuardianMotion.sample(0, 0, 0, life, 0);
            var ds = new HashMap<>(base.deltas());
            for (int side : new int[]{-1, 1}) {
                String n = side < 0 ? "left_hand" : "right_hand";
                var a = KilnMotion.arm(30, t, life, side);
                var old = base.deltaFor(n);
                ds.put(n, new BoneDelta(old.translation(), new Point((float) a.upper(), (float) a.twist(), (float) a.out()), old.scale()));
                n += "_low";
                old = base.deltaFor(n);
                ds.put(n, new BoneDelta(old.translation(), new Point((float) a.fore(), 0f, (float) (a.twist() * 0.09)), old.scale()));
            }
            var bp = KilnMotion.bodyPose(30, t);
            addRot(ds, base, "body", (float) bp.pitch(), (float) bp.yaw(), (float) bp.roll());

            // Counter-stabilize head toward active chain hand while keeping gaze focused forward.
            float aL = t, aR = t - 65f;
            float focusL = tri(aL, 14f, 52f, 82f);
            float focusR = tri(aR, 14f, 52f, 82f);
            addRot(
                ds, base, "head",
                (float) (-0.62 * bp.pitch() + 4f * (focusL + focusR)),
                (float) (-0.72 * bp.yaw() + 12f * (focusL - focusR)),
                (float) (-0.35 * bp.roll())
            );

            // Beat-synced leg brace: knee drop + asymmetric stance countering left/right haul impulses.
            float kickL=tri(aL,55f,61f,74f),kickR=tri(aR,55f,61f,74f);
            float brace = .32f*(kickL+kickR)+Math.max(tri(aL, 0f, 56f, 98f), tri(aR, 0f, 56f, 98f));
            float shift = .48f*(kickR-kickL)+tri(aL, 14f, 56f, 78f) - tri(aR, 14f, 56f, 78f);
            addRot(ds, base, "left_leg", -10f * brace - 9f * shift, 6f * shift, -5f * brace);
            addRot(ds, base, "left_leg_low", 18f * brace + 12f * shift, 0f, 0f);
            addRot(ds, base, "right_leg", -10f * brace + 9f * shift, 6f * shift, 5f * brace);
            addRot(ds, base, "right_leg_low", 18f * brace - 12f * shift, 0f, 0f);

            applySilhouette(ds, base);
            return PhaseOneMotion.anchor(base, ds);
        }

        // Melee/whip chain casts 8..11: blend KilnMotion.arm smoothly with PhaseOneMotion base.
        GuardianPose base = (cast >= 8 && cast <= 11)
            ? PhaseOneMotion.sample(cast, age, duration, life, speed)
            : PhaseTwoMotion.sampleScoped(cast, age, duration, life, speed, state);
        var ds = new HashMap<>(base.deltas());
        if (cast >= 8 && cast <= 11) {
            int dur = Math.max(1, duration);
            float blend = ease(t / 4f) * (1f - ease((t - (dur - 5f)) / 5f));
            for (int side : new int[]{-1, 1}) {
                String n = side < 0 ? "left_hand" : "right_hand";
                var a = KilnMotion.arm(cast, t, life, side);
                var old = base.deltaFor(n);
                ds.put(n, new BoneDelta(old.translation(), lerp(old.rotation(), new Point((float) a.upper(), (float) a.twist(), (float) a.out()), blend), old.scale()));
                n += "_low";
                old = base.deltaFor(n);
                ds.put(n, new BoneDelta(old.translation(), lerp(old.rotation(), new Point((float) a.fore(), 0f, (float) (a.twist() * 0.09)), blend), old.scale()));
            }
            addRot(ds, base, "body", 4f * blend, 0f, 0f);
        } else {
            addRot(ds, base, "body", 4f, 0f, 0f);
        }
        applySilhouette(ds, base);
        return PhaseOneMotion.anchor(base, ds);
    }

    static GuardianPose furnaceCast(int cast, float age, int duration, float life) {
        return InfernalCastingRig.sample(cast, age, duration, life);
    }

    static GuardianPose sample(float t, float life) {
        var base = GuardianMotion.sample(0, 0, 0, life, 0);
        var deltas = new HashMap<>(base.deltas());
        var r = offsets(t);
        for (int i = 0; i < JOINTS.length; i++) {
            String n = JOINTS[i];
            var old = base.deltaFor(n);
            var p = old.rotation();
            deltas.put(n, new BoneDelta(old.translation(), new Point(p.x() + r[i * 3], p.y() + r[i * 3 + 1], p.z() + r[i * 3 + 2]), old.scale()));
        }
        return PhaseOneMotion.anchor(base, deltas);
    }

    static float furnace(int cast, float age, float life) {
        if (cast != 27 || !PhaseThreeScenery.extended()) {
            return Math.clamp(OverloadGuardianPose.furnace(cast, age, life) * 1.25f + 0.07f, 0f, 1f);
        }
        float u = PhaseThreeScenery.realIntroAge(age, 720);
        float gather = ease((u - 80f) / 180f);
        float impact = (float) Math.exp(-Math.pow((u - 340f) / 34.0, 2.0));
        float bloom = ease((u - 380f) / 150f);
        return Math.clamp(0.18f + 0.36f * gather + 0.36f * impact + 0.27f * bloom + 0.025f * (float) Math.sin(life * 0.17f), 0f, 1f);
    }
}
