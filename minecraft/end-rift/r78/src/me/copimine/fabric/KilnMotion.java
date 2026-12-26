package me.copimine.fabric;

/** Shared shoulder, forearm & torso kinematics. Both client skeletal animation and the server's
 * link-chain solver use this exact score and FK transform; no client-supplied hit or screen-space collision. */
public final class KilnMotion {
    private KilnMotion() {}

    public record Arm(double upper, double fore, double out, double twist) {}
    public record BodyPose(double pitch, double yaw, double roll, double scaleX, double scaleY, double scaleZ) {}
    public record HandAnchor(double x, double y, double z, double dirX, double dirY, double dirZ) {}

    public static final double MODEL_SCALE = 1.0 / 16.0;
    public static final double MODEL_ORIGIN_CORRECTION_Y = 1.4827062;
    public static final double RENDER_OFFSET_Y = -1.501;

    // Exact geometry.json pivots and bind rotations (degrees, Bedrock source coordinates).
    private static final double[] BODY_PIVOT = {0.0, 62.0, 0.0};
    private static final double[] BODY_BIND = {5.0, 0.0, 0.0};
    private static final double[] HIP_TARGET = {0.0, -36.0, 0.75};

    private static final double[] R_SHOULDER_PIVOT = {7.5, 62.5, 0.75};
    private static final double[] R_SHOULDER_BIND = {21.55363, -3.40444, -13.78967};
    private static final double[] R_FORE_PIVOT = {8.0, 41.25, 0.75};
    private static final double[] R_WRIST_LOCAL = {8.0, 21.25, 0.5};

    private static final double[] L_SHOULDER_PIVOT = {-7.5, 62.5, 0.75};
    private static final double[] L_SHOULDER_BIND = {21.55363, 3.40444, 13.78967};
    private static final double[] L_FORE_PIVOT = {-8.0, 41.25, 0.75};
    private static final double[] L_WRIST_LOCAL = {-8.0, 21.25, 0.5};

    private static final double[] FORE_BIND = {-32.5, 0.0, 0.0};

    private static final double[] UPPER_SCALE_P3 = {1.14, 1.0, 1.10};
    private static final double[] FORE_SCALE_P3 = {1.18, 1.0, 1.12};

    public static final BodyPose NEUTRAL_BODY_P3 = new BodyPose(0.0, 0.0, 0.0, 1.075, 1.0, 1.055);

    public static double ease(double a) {
        a = Math.clamp(a, 0.0, 1.0);
        return a * a * (3.0 - 2.0 * a);
    }

    static double tri(double t, double a, double b, double c) {
        if (t <= a || t >= c) return 0.0;
        return t <= b ? ease((t - a) / Math.max(1e-6, b - a)) : 1.0 - ease((t - b) / Math.max(1e-6, c - b));
    }

    /** Impact tick for melee/whip casts, synced with GuardianDirector.Skill & PhaseOneMotion. */
    public static int impact(int c) {
        return switch (c) {
            case 8 -> 13;
            case 9 -> 21;
            case 10 -> 28;
            case 11 -> 16;
            default -> -1;
        };
    }

    public static BodyPose bodyPose(int cast, double t) {
        if (cast == 28) {
            // Arch upward during crown gather (0..82), then snap-lean into meteor launches 96, 109, 122.
            double env = ease(t / 12.0) * (1.0 - ease((t - 144.0) / 25.0));
            double gather = ease(t / 66.0) * (1.0 - ease((t - 84.0) / 14.0));
            double b0 = tri(t, 86, 96, 107);
            double b1 = tri(t, 99, 109, 120);
            double b2 = tri(t, 112, 122, 138);
            double pitch = env * (-13.0 * gather + 9.0 * b0 + 9.0 * b1 + 13.0 * b2);
            double yaw = env * (9.5 * b0 - 9.5 * b1);
            double roll = env * (-4.5 * b0 + 4.5 * b1);
            return new BodyPose(pitch, yaw, roll, 1.075, 1.0, 1.055);
        }
        if (cast == 29) {
            // 3-beat anvil slam body drive synced strictly to beats 14, 34, 52 and surge 64.
            double env = ease(t / 8.0) * (1.0 - ease((t - 64.0) / 14.0));
            double lift0 = tri(t, 2, 9, 15);
            double slam0 = tri(t, 10, 14, 23);
            double lift1 = tri(t, 21, 29, 35);
            double slam1 = tri(t, 30, 34, 43);
            double lift2 = tri(t, 41, 47, 53);
            double slam2 = tri(t, 48, 52, 60);
            double surge = tri(t, 56, 64, 74);
            double pitch = env * (-9.0 * (lift0 + lift1 + 1.2 * lift2)
                + 13.0 * slam0 + 15.0 * slam1 + 18.0 * slam2
                - 14.0 * surge);
            double roll = env * (3.5 * slam0 - 3.5 * slam1);
            return new BodyPose(pitch, 0.0, roll, 1.075, 1.0, 1.055);
        }
        if (cast == 30) {
            double aL = t;
            double aR = t - 65.0;
            // Full amplitude when only one hand acts; smoothly share authority across overlap ticks 65..104.
            double eL = (aL > 0.0 && aL < 104.0) ? Math.min(1.0, Math.min(aL / 10.0, (104.0 - aL) / 14.0)) : 0.0;
            double eR = (aR > 0.0 && aR < 104.0) ? Math.min(1.0, Math.min(aR / 10.0, (104.0 - aR) / 14.0)) : 0.0;
            double sum = Math.max(1.0, eL + eR);
            double sL = eL / sum;
            double sR = eR / sum;
            double pitch = Math.clamp(kilnBodyPitch(aL) * sL + kilnBodyPitch(aR) * sR, -18.0, 18.0);
            double yaw = Math.clamp(kilnBodyYaw(aL, -1) * sL + kilnBodyYaw(aR, 1) * sR, -20.0, 20.0);
            double roll = Math.clamp(kilnBodyRoll(aL, -1) * sL + kilnBodyRoll(aR, 1) * sR, -8.0, 8.0);
            return new BodyPose(pitch, yaw, roll, 1.075, 1.0, 1.055);
        }
        if (cast >= 8 && cast <= 11) {
            return new BodyPose(4.0, 0.0, 0.0, 1.075, 1.0, 1.055);
        }
        return NEUTRAL_BODY_P3;
    }

    private static double kilnBodyPitch(double a) {
        double wind = tri(a, 0, 14, 25);
        double fire = tri(a, 14, 29, 39);
        double haul = tri(a, 33, 56, 66);
        double snap = tri(a, 55, 66, 79);
        double settle = tri(a, 67, 81, 104);
        return -10.0 * wind + 14.0 * fire - 16.0 * haul + 15.0 * snap - 4.0 * settle;
    }

    private static double kilnBodyYaw(double a, int side) {
        double wind = tri(a, 0, 14, 25);
        double fire = tri(a, 14, 29, 39);
        double haul = tri(a, 33, 56, 66);
        double snap = tri(a, 55, 66, 79);
        return (-side) * (16.0 * wind - 12.0 * fire + 18.0 * haul - 14.0 * snap);
    }

    private static double kilnBodyRoll(double a, int side) {
        double haul = tri(a, 33, 56, 66);
        double snap = tri(a, 55, 66, 79);
        return side * (6.0 * haul - 5.0 * snap);
    }

    public static Arm arm(int cast, double t, double life, int side) {
        return arm(cast, t, life, side, -1);
    }

    /** Full arm score allowing mirrored single-arm whip selection on casts 8 & 11 (activeSide = -1 or +1). */
    public static Arm arm(int cast, double t, double life, int side, int activeSide) {
        int s = side < 0 ? -1 : 1;
        double wiggle = Math.sin(life * 0.105 + s * 0.66) * 2.5;
        if (cast == 27) {
            // Pressure release aligned strictly to tick 340 (real intro duration 720).
            double win = tri(t, 45, 128, 246);
            double tug = tri(t, 110, 196, 307);
            double fuse = ease((t - 185.0) / 135.0);
            double release = ease((t - 340.0) / 146.0);
            double env = ease(t / 18.0) * (1.0 - release);
            double hold = fuse * (1.0 - release);
            return new Arm(
                -9.0 + (-4.0 * env - 28.0 * win - 43.0 * tug - 19.0 * hold) + wiggle,
                -14.0 + (-2.0 * env - 47.0 * tug) - wiggle * 0.5 * release,
                -s * (9.0 + env + 23.0 * win + 20.0 * tug),
                s * (3.0 + 5.0 * env + 9.0 * hold + wiggle * release)
            );
        }
        if (cast == 28) {
            // Synced to all 3 actual CalderaDuel meteor launches: 96, 109, 122 (total duration 169).
            double env = ease(t / 12.0) * (1.0 - ease((t - 144.0) / 25.0));
            double up = ease(t / 59.0);
            double split = ease((t - 79.0) / 14.0);
            double b0 = s > 0 ? tri(t, 86, 96, 107) : 0.18 * tri(t, 88, 96, 105);
            double b1 = s < 0 ? tri(t, 99, 109, 120) : 0.18 * tri(t, 101, 109, 118);
            double b2 = tri(t, 112, 122, 138);
            double strike = b0 + b1 + 1.15 * b2;
            double settle = ease((t - 122.0) / 24.0);
            return new Arm(
                -9.0 + env * (-148.0 * up + 76.0 * strike + 88.0 * settle) + wiggle,
                -14.0 + env * (12.0 * up - 42.0 * strike - 16.0 * settle) - wiggle * 0.5,
                -s * (9.0 + env * (14.0 * up + 16.0 * split - 10.0 * strike)),
                s * (3.0 + env * (13.0 * split + 11.0 * (b0 - b1)) + wiggle)
            );
        }
        if (cast == 29) {
            // 3-beat anvil slam arm choreography synced strictly to CalderaDuel beats 14, 34, 52 and surge 64.
            double env = ease(t / 8.0) * (1.0 - ease((t - 64.0) / 14.0));
            double lift0 = tri(t, 2, 9, 15);
            double slam0 = tri(t, 10, 14, 23);
            double lift1 = tri(t, 21, 29, 35);
            double slam1 = tri(t, 30, 34, 43);
            double lift2 = tri(t, 41, 47, 53);
            double slam2 = tri(t, 48, 52, 60);
            double surge = tri(t, 56, 64, 74);
            double lift = lift0 * (s > 0 ? 1.0 : 0.45) + lift1 * (s < 0 ? 1.0 : 0.45) + 1.15 * lift2;
            double slam = slam0 * (s > 0 ? 1.0 : 0.42) + slam1 * (s < 0 ? 1.0 : 0.42) + 1.25 * slam2;
            return new Arm(
                -9.0 + env * (-88.0 * lift + 42.0 * slam - 28.0 * surge) + wiggle,
                -14.0 + env * (-28.0 * lift - 62.0 * slam + 26.0 * surge) - wiggle * 0.5,
                -s * (9.0 + env * (18.0 * lift - 10.0 * slam + 46.0 * surge)),
                s * (3.0 + env * (16.0 * lift + 26.0 * slam - 22.0 * surge) + wiggle)
            );
        }
        if (cast == 30) {
            double a = s < 0 ? t : t - 65.0;
            double wind = tri(a, 0, 14, 25);
            double fire = tri(a, 14, 29, 39);
            double lock = ease((a - 21.0) / 12.0) * (1.0 - ease((a - 51.0) / 15.0));
            double haul = tri(a, 33, 56, 66);
            double snap = tri(a, 55, 66, 79);
            double settle = tri(a, 67, 81, 104);
            double shake = haul * Math.sin(a * 1.52) * 1.6;
            return new Arm(
                -9.0 + 32.0 * wind - 48.0 * fire - 83.0 * lock + 26.0 * haul + 36.0 * snap - 20.0 * settle + shake,
                -14.0 - 62.0 * wind + 10.0 * lock - 20.0 * haul - 65.0 * snap - 28.0 * settle,
                -s * (9.0 + 14.0 * wind + 26.0 * lock + 14.0 * haul + 21.0 * snap - 4.0 * settle),
                s * (3.0 + 23.0 * wind - 14.0 * fire + 9.0 * lock + 17.0 * haul + 30.0 * snap - 11.0 * settle)
            );
        }
        int beat = impact(cast);
        if (beat > 0) {
            double t0 = t - (s > 0 && cast == 9 ? 2.0 : 0.0);
            double brace = tri(t0, 0, beat - 6, beat + 1);
            double slash = tri(t0, beat - 6, beat, beat + 11);
            double follow = tri(t0, beat - 1, beat + 5, beat + 15);
            double recoil = tri(t0, beat + 2, beat + 8, beat + 16);
            double strength = (cast == 9 || cast == 10 || activeSide == 0 || s == (activeSide < 0 ? -1 : 1)) ? 1.0 : 0.32;
            double high = cast == 10 ? 1.0 : 0.0;
            return new Arm(
                -9.0 + (34.0 * brace - (91.0 + high * 42.0) * slash + 22.0 * recoil) * strength + wiggle,
                -14.0 + (-52.0 * brace + 11.0 * slash - 28.0 * recoil) * strength - wiggle * 0.5 * (1.0 - strength),
                -s * (9.0 + strength * (23.0 * brace + (36.0 - 16.0 * high) * slash + 22.0 * follow)),
                s * (4.0 + strength * (48.0 * brace - 24.0 * slash - 32.0 * follow + 13.0 * recoil))
            );
        }
        return new Arm(-9.0 + wiggle, -14.0 - wiggle * 0.5, -s * 9.0, s * (3.0 + wiggle));
    }

    /** Exact forward-kinematic wrist position and forearm unit vector matching ChameleonGuardianGeometry.applyBone
     * + PhaseOneMotion.anchor + GuardianRenderer.submit (1/16 scale, modelOriginCorrectionY, -1.501 offset). */
    public static HandAnchor handAnchor(
        double entityX, double entityY, double entityZ,
        float yawDeg, float entityScale,
        int cast, double t, double life, int side
    ) {
        return handAnchor(entityX, entityY, entityZ, yawDeg, entityScale, cast, t, life, side, -1, bodyPose(cast, t));
    }

    public static HandAnchor handAnchor(
        double entityX, double entityY, double entityZ,
        float yawDeg, float entityScale,
        int cast, double t, double life, int side, BodyPose body
    ) {
        return handAnchor(entityX, entityY, entityZ, yawDeg, entityScale, cast, t, life, side, -1, body);
    }

    public static HandAnchor handAnchor(
        double entityX, double entityY, double entityZ,
        float yawDeg, float entityScale,
        int cast, double t, double life, int side, int activeSide, BodyPose body
    ) {
        return handAnchorFromArm(
            entityX, entityY, entityZ, yawDeg, entityScale,
            arm(cast, t, life, side, activeSide), side, body != null ? body : NEUTRAL_BODY_P3
        );
    }

    public static HandAnchor handAnchorFromArm(
        double entityX, double entityY, double entityZ,
        float yawDeg, float entityScale,
        Arm a, int side, BodyPose body
    ) {
        boolean right = side >= 0;
        double[] shoulderPivot = right ? R_SHOULDER_PIVOT : L_SHOULDER_PIVOT;
        double[] shoulderBind = right ? R_SHOULDER_BIND : L_SHOULDER_BIND;
        double[] forePivot = right ? R_FORE_PIVOT : L_FORE_PIVOT;
        double[] wristLocal = right ? R_WRIST_LOCAL : L_WRIST_LOCAL;
        double s = Double.isFinite(entityScale) && entityScale > 0.05 ? entityScale : 1.0;

        // Compute hip-anchored body transform shift identically to PhaseOneMotion.anchor.
        Mat4 bodyBase = applyBone(Mat4.identity(), BODY_PIVOT, BODY_BIND, 0, 0, 0, 0, 0, 0, 1, 1, 1);
        Mat4 bodyRaw = applyBone(
            Mat4.identity(), BODY_PIVOT, BODY_BIND,
            0, 0, 0,
            body.pitch(), body.yaw(), body.roll(),
            body.scaleX(), body.scaleY(), body.scaleZ()
        );
        double[] hipBase = bodyBase.transformPoint(HIP_TARGET[0], HIP_TARGET[1], HIP_TARGET[2]);
        double[] hipRaw = bodyRaw.transformPoint(HIP_TARGET[0], HIP_TARGET[1], HIP_TARGET[2]);
        double hdx = hipBase[0] - hipRaw[0];
        double hdy = hipBase[1] - hipRaw[1];
        double hdz = hipBase[2] - hipRaw[2];
        // shift() in PhaseOneMotion stores (tx - dx, ty - dy, tz + dz), which toTargetPoint maps to (+dx, +dy, +dz).
        Mat4 bodyAnchored = applyBone(
            Mat4.identity(), BODY_PIVOT, BODY_BIND,
            -hdx, -hdy, hdz,
            body.pitch(), body.yaw(), body.roll(),
            body.scaleX(), body.scaleY(), body.scaleZ()
        );

        double[] shTarget = {-shoulderPivot[0], -shoulderPivot[1], shoulderPivot[2]};
        double[] shBase = bodyBase.transformPoint(shTarget[0], shTarget[1], shTarget[2]);
        double[] shNew = bodyAnchored.transformPoint(shTarget[0], shTarget[1], shTarget[2]);
        double sdx = shNew[0] - shBase[0];
        double sdy = shNew[1] - shBase[1];
        double sdz = shNew[2] - shBase[2];

        Mat4 upper = applyBone(
            Mat4.identity(), shoulderPivot, shoulderBind,
            -sdx, -sdy, sdz,
            a.upper(), a.twist(), a.out(),
            UPPER_SCALE_P3[0], UPPER_SCALE_P3[1], UPPER_SCALE_P3[2]
        );
        Mat4 fore = applyBone(
            upper, forePivot, FORE_BIND,
            0, 0, 0,
            a.fore(), 0.0, a.twist() * 0.09,
            FORE_SCALE_P3[0], FORE_SCALE_P3[1], FORE_SCALE_P3[2]
        );

        double[] elbowT = fore.transformPoint(-forePivot[0], -forePivot[1], forePivot[2]);
        double[] wristT = fore.transformPoint(-wristLocal[0], -wristLocal[1], wristLocal[2]);

        // Match GuardianRenderer.submit: scale(-1,-1,1) * scale(s,s,s) * translate(0,-1.501,0) * (tx/16, ty/16+corr, tz/16)
        double[] wp = targetToWorld(wristT[0], wristT[1], wristT[2], yawDeg, s, true);
        double[] ep = targetToWorld(elbowT[0], elbowT[1], elbowT[2], yawDeg, s, true);
        double dx = wp[0] - ep[0];
        double dy = wp[1] - ep[1];
        double dz = wp[2] - ep[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len > 1e-8 && Double.isFinite(len)) {
            dx /= len;
            dy /= len;
            dz /= len;
        } else {
            dx = 0.0;
            dy = -1.0;
            dz = 0.0;
        }
        return new HandAnchor(entityX + wp[0], entityY + wp[1], entityZ + wp[2], dx, dy, dz);
    }

    private static double[] targetToWorld(double tx, double ty, double tz, float yawDeg, double scale, boolean translateY) {
        double mx = tx * MODEL_SCALE;
        double my = ty * MODEL_SCALE + (translateY ? MODEL_ORIGIN_CORRECTION_Y + RENDER_OFFSET_Y : 0.0);
        double mz = tz * MODEL_SCALE;
        // scale(-1, -1, 1) * scale(s, s, s)
        double rx = -mx * scale;
        double ry = -my * scale;
        double rz = mz * scale;
        // Axis.YP.rotationDegrees(180 - yaw): cos = -cos(yaw), sin = sin(yaw)
        double rad = Math.toRadians(Double.isFinite(yawDeg) ? yawDeg : 0.0);
        double c = Math.cos(rad);
        double s = Math.sin(rad);
        double wx = -rx * c + rz * s;
        double wz = -rx * s - rz * c;
        return new double[]{wx, ry, wz};
    }

    /** Exact equivalent of ChameleonGuardianGeometry.applyBone:
     * parent * T(toTarget(dTrans)) * T(toTarget(pivot)) * Rz(-rotZ) * Ry(-rotY) * Rx(+rotX) * S(scale) * T(-toTarget(pivot)). */
    private static Mat4 applyBone(
        Mat4 parent,
        double[] pivotSrc, double[] bindRotDeg,
        double dtx, double dty, double dtz,
        double drx, double dry, double drz,
        double sx, double sy, double sz
    ) {
        double px = -pivotSrc[0], py = -pivotSrc[1], pz = pivotSrc[2];
        double tx = -dtx, ty = -dty, tz = dtz;
        double rx = Math.toRadians(bindRotDeg[0] + drx);
        double ry = Math.toRadians(-(bindRotDeg[1] + dry));
        double rz = Math.toRadians(-(bindRotDeg[2] + drz));
        Mat4 m = parent.copy();
        m.translate(tx + px, ty + py, tz + pz);
        m.rotateZ(rz);
        m.rotateY(ry);
        m.rotateX(rx);
        m.scale(sx, sy, sz);
        m.translate(-px, -py, -pz);
        return m;
    }

    /** Minimal column-major 4x4 matrix matching JOML Matrix4f post-multiplication semantics. */
    private static final class Mat4 {
        final double[] m;

        private Mat4(double[] m) {
            this.m = m;
        }

        static Mat4 identity() {
            return new Mat4(new double[]{
                1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1
            });
        }

        Mat4 copy() {
            return new Mat4(m.clone());
        }

        void translate(double x, double y, double z) {
            m[12] += m[0] * x + m[4] * y + m[8] * z;
            m[13] += m[1] * x + m[5] * y + m[9] * z;
            m[14] += m[2] * x + m[6] * y + m[10] * z;
            m[15] += m[3] * x + m[7] * y + m[11] * z;
        }

        void scale(double sx, double sy, double sz) {
            for (int r = 0; r < 4; r++) {
                m[r] *= sx;
                m[4 + r] *= sy;
                m[8 + r] *= sz;
            }
        }

        void rotateX(double ang) {
            double c = Math.cos(ang), s = Math.sin(ang);
            for (int r = 0; r < 4; r++) {
                double m1 = m[4 + r], m2 = m[8 + r];
                m[4 + r] = m1 * c + m2 * s;
                m[8 + r] = m1 * -s + m2 * c;
            }
        }

        void rotateY(double ang) {
            double c = Math.cos(ang), s = Math.sin(ang);
            for (int r = 0; r < 4; r++) {
                double m0 = m[r], m2 = m[8 + r];
                m[r] = m0 * c + m2 * -s;
                m[8 + r] = m0 * s + m2 * c;
            }
        }

        void rotateZ(double ang) {
            double c = Math.cos(ang), s = Math.sin(ang);
            for (int r = 0; r < 4; r++) {
                double m0 = m[r], m1 = m[4 + r];
                m[r] = m0 * c + m1 * s;
                m[4 + r] = m0 * -s + m1 * c;
            }
        }

        double[] transformPoint(double x, double y, double z) {
            return new double[]{
                m[0] * x + m[4] * y + m[8] * z + m[12],
                m[1] * x + m[5] * y + m[9] * z + m[13],
                m[2] * x + m[6] * y + m[10] * z + m[14]
            };
        }
    }
}
