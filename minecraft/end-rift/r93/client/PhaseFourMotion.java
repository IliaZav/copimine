package me.copimine.client;

import java.util.*;
import me.copimine.client.ChameleonGuardianGeometry.*;

/** Stronger, asymmetric final-form body motion; preserves R77 0.24f wind-to-strike snap and PhaseOneMotion.anchor. */
final class PhaseFourMotion {
    private static final String[] JOINTS = {
        "body", "head",
        "right_hand", "right_hand_low",
        "left_hand", "left_hand_low",
        "right_leg", "right_leg_low",
        "left_leg", "left_leg_low"
    };

    private static float smooth(float u) {
        u = Math.clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    private static float[] key(float... x) {
        if (x.length != 30) throw new IllegalArgumentException();
        return x;
    }

    private static final float[] STANCE = key(
        13, 0, 0, -8, 0, 0, -12, 1, -9, -9, 0, 0, -10, -1, 8, -8, 0, 0, -5, 0, 0, 9, 0, 0, -5, 0, 0, 9, 0, 0
    );

    private record Spell(float[] wind, float[] strike, float[] recover) {}

    private static final Map<Integer, Spell> SPELLS = Map.of(
        1, new Spell(
            key(-14, 0, 0, 10, 0, 0, -40, 10, -26, -22, 0, 0, -47, -11, 28, -24, 0, 0, -7, 0, 0, 10, 0, 0, -7, 0, 0, 10, 0, 0),
            key(11, 0, 0, -7, 0, 0, -31, -7, -37, 14, 0, 0, -29, 7, 37, 14, 0, 0, 8, 0, 0, 9, 0, 0, -4, 0, 0, 10, 0, 0),
            key(5, 0, 0, -3, 0, 0, -17, 0, -15, 2, 0, 0, -17, 0, 15, 2, 0, 0, 2, 0, 0, 4, 0, 0, 2, 0, 0, 4, 0, 0)
        ),
        5, new Spell(
            key(12, -7, 4, -4, 5, 0, -29, 14, -13, -45, 0, 0, -15, -9, 12, -15, 0, 0, -8, 0, 0, 13, 0, 0, -6, 0, 0, 11, 0, 0),
            key(19, 4, -4, -7, -3, 0, -67, 6, -13, 15, 0, 0, -13, -8, 19, -7, 0, 0, 2, 0, 0, 9, 0, 0, -6, 0, 0, 12, 0, 0),
            key(8, -5, 1, -4, 2, 0, -35, 12, -12, -8, 0, 0, -20, -6, 12, -4, 0, 0, 1, 0, 0, 5, 0, 0, -3, 0, 0, 5, 0, 0)
        ),
        6, new Spell(
            key(-8, -20, 3, 7, 14, 0, -22, -9, -37, -20, 0, 0, -35, -16, 26, -18, 0, 0, -7, 0, 0, 12, 0, 0, 6, 0, 0, 8, 0, 0),
            key(6, 23, -3, -2, -16, 0, -58, 17, -28, 20, 0, 0, -36, 8, 29, 14, 0, 0, 6, 0, 0, 9, 0, 0, -6, 0, 0, 9, 0, 0),
            key(8, 10, 0, -3, -7, 0, -22, 7, -12, 4, 0, 0, -18, -3, 14, 3, 0, 0, 3, 0, 0, 5, 0, 0, -2, 0, 0, 5, 0, 0)
        ),
        13, new Spell(
            key(-14, 0, 0, 9, 0, 0, -94, 4, -18, -25, 0, 0, -93, -4, 18, -25, 0, 0, -8, 0, 0, 14, 0, 0, -8, 0, 0, 14, 0, 0),
            key(28, 0, 0, -11, 0, 0, -14, 0, -7, 19, 0, 0, -16, 0, 7, 19, 0, 0, -15, 0, 0, 25, 0, 0, -15, 0, 0, 25, 0, 0),
            key(12, 0, 0, -5, 0, 0, -12, 0, -7, 5, 0, 0, -12, 0, 7, 5, 0, 0, -7, 0, 0, 10, 0, 0, -7, 0, 0, 10, 0, 0)
        ),
        14, new Spell(
            key(24, 0, 0, -12, 0, 0, -44, 16, -11, -30, 0, 0, -44, -16, 11, -30, 0, 0, -12, 0, 0, 21, 0, 0, -12, 0, 0, 21, 0, 0),
            key(-8, 0, 0, 11, 0, 0, -50, 0, -58, 12, 0, 0, -50, 0, 58, 12, 0, 0, -4, 0, 0, 6, 0, 0, -4, 0, 0, 6, 0, 0),
            key(8, 0, 0, -4, 0, 0, -20, 1, -22, 2, 0, 0, -20, -1, 22, 2, 0, 0, -4, 0, 0, 6, 0, 0, -4, 0, 0, 6, 0, 0)
        ),
        15, new Spell(
            key(2, -11, -2, 0, 8, 0, -64, 21, -24, -21, 0, 0, -24, -6, 12, -16, 0, 0, -5, 0, 0, 9, 0, 0, -4, 0, 0, 9, 0, 0),
            key(14, 11, 3, -4, -7, 0, -26, 7, -18, 8, 0, 0, -62, -21, 23, 13, 0, 0, 4, 0, 0, 7, 0, 0, -4, 0, 0, 7, 0, 0),
            key(4, -4, 0, -2, 3, 0, -18, 4, -12, 3, 0, 0, -18, -4, 12, 3, 0, 0, 2, 0, 0, 4, 0, 0, 2, 0, 0, 4, 0, 0)
        )
    );

    private static float[] mix(float[] a, float[] b, float u) {
        float f = smooth(u);
        float[] c = new float[30];
        for (int i = 0; i < 30; i++) c[i] = a[i] + (b[i] - a[i]) * f;
        return c;
    }

    private static final float[] ZERO = new float[30];

    private static GuardianPose offset(GuardianPose base, float[] offsets) {
        var m = new HashMap<>(base.deltas());
        for (int i = 0; i < JOINTS.length; i++) {
            String n = JOINTS[i];
            var old = base.deltaFor(n);
            var p = old.rotation();
            m.put(
                n,
                new BoneDelta(
                    old.translation(),
                    new Point(p.x() + offsets[3 * i], p.y() + offsets[3 * i + 1], p.z() + offsets[3 * i + 2]),
                    old.scale()
                )
            );
        }
        return PhaseOneMotion.anchor(base, m);
    }

    // Centered angular filter avoids delaying the contact marker. Translation stays foot-anchored.
    private static GuardianPose melee(int cast,float age,int duration,float life,float speed){
        var pose=PhaseOneMotion.sample(cast,age,duration,life,speed);
        if(age<.01f || age>=duration)return pose;
        float window=Math.min(1.65f,Math.min(age,duration-age));
        var before=PhaseOneMotion.sample(cast,age-window,duration,life-window,speed);
        var after=PhaseOneMotion.sample(cast,age+window,duration,life+window,speed);
        var m=new HashMap<>(pose.deltas());
        for(String joint:JOINTS){
            var d=pose.deltaFor(joint);
            var p=d.rotation();var l=before.deltaFor(joint).rotation();var r=after.deltaFor(joint).rotation();
            m.put(joint,new BoneDelta(d.translation(),new Point(
                (l.x()+2*p.x()+r.x())*.25f,(l.y()+2*p.y()+r.y())*.25f,(l.z()+2*p.z()+r.z())*.25f),d.scale()));
        }
        return new GuardianPose(m);
    }

    static GuardianPose sampleScoped(int cast, float age, int duration, float life, float speed, NativeRenderers.FormState state) {
        if (state.phase != 3 || cast == 16) return PhaseThreeMotion.sampleScoped(cast, age, duration, life, speed, state);
        return sample(cast, age, duration, life, speed);
    }

    static GuardianPose sample(int cast, float age, int duration, float life, float speed) {
        var base = cast >= 8 && cast <= 11
            ? melee(cast,age,duration,life,speed)
            : GuardianMotion.sample(cast, age, duration, life, speed);
        var angles = STANCE.clone();
        var spell = SPELLS.get(cast);
        if (spell != null && duration > 0) {
            float u = Math.clamp(age / Math.max(1, duration), 0, 1);
            float[] k;
            // Long beam and ring hold a readable casting silhouette while real server hazards run;
            // casts 13/14/15 gain dramatic slam/hold follow-through with smooth recovery transitions.
            float peak = cast == 1 ? 0.17f : cast == 14 ? 0.24f : 0.40f;
            float holdEnd = cast == 1 ? 0.90f : cast == 14 ? 0.78f : cast == 13 ? 0.56f : cast == 15 ? 0.54f : peak;
            float release = cast == 1 ? 0.90f : cast == 14 ? 0.88f : cast == 13 ? 0.76f : cast == 15 ? 0.75f : 0.70f;
            if (u < peak * 0.52f) {
                k = mix(ZERO, spell.wind(), u / (peak * 0.52f));
            } else if (u < peak) {
                // Complete the full swing exactly at contact rather than holding early.
                k = mix(spell.wind(), spell.strike(), (u - peak * 0.52f) / (peak * 0.48f));
            } else if (u < holdEnd) {
                k = spell.strike().clone();
                if (cast == 13 || cast == 14 || cast == 15) {
                    float h = (u - peak) / Math.max(0.001f, holdEnd - peak);
                    float pulse = (float) Math.sin(h * Math.PI);
                    if (cast == 13) {
                        k[0] += 4.0f * pulse;
                        k[3] -= 2.5f * pulse;
                        k[18] -= 2.5f * pulse;
                        k[24] -= 2.5f * pulse;
                    } else if (cast == 14) {
                        k[0] += 3.0f * pulse;
                        k[8] -= 4.0f * pulse;
                        k[14] += 4.0f * pulse;
                    } else {
                        k[1] += 3.5f * pulse;
                        k[0] += 2.5f * pulse;
                    }
                }
            } else if (u < release) {
                k = mix(spell.strike(), cast == 1 ? spell.strike() : spell.recover(), (u - holdEnd) / Math.max(0.001f, release - holdEnd));
            } else {
                k = mix(cast == 1 ? spell.strike() : spell.recover(), ZERO, (u - release) / (1.0f - release));
            }
            // Follow-through travels from the grounded knee to the opposite wrist.
            float contact=RiftMotion.bell(u,peak,.12f),late=RiftMotion.bell(u,peak+.102f,.15f);
            float coil=RiftMotion.bell(u,peak*.54f,peak*.49f);
            float sign=cast==5||cast==15?-1:1;
            float twist=(cast==6?8:4)*sign*(coil-late);
            float brace=(cast==13?10:4)*contact;
            k[1]+=twist;k[4]-=.83f*twist;k[2]+=sign*2.7f*late;
            k[18]-=brace;k[21]+=brace*1.6f;k[24]-=.58f*brace;k[27]+=brace;
            k[9]+=6*late-4*coil;k[15]+=5*late-3*coil;
            if(cast==1||cast==14){
                float sustain=smooth((u-peak)/.11f)*smooth((release-u)/.14f);
                float shiver=sustain*(float)Math.sin(age*.22);
                k[8]-=3.5f*shiver;k[14]+=3.5f*shiver;k[3]-=shiver;
            }
            for (int i = 0; i < 30; i++) angles[i] += k[i] * 0.90f;
        } else if (cast == 0) {
            float stride = smooth(speed / 0.25f);
            float wave = (float) Math.sin(life * 0.27f) * stride;
            angles[0] += 5 * wave * wave;
            angles[2] += 3.5f * wave;
            angles[6] += 8 * wave;
            angles[12] -= 7 * wave;
            angles[18] += 5 * wave;
            angles[24] -= 5 * wave;
        }
        return offset(base, angles);
    }
}
