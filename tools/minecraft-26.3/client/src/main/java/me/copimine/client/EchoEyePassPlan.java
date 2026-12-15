package me.copimine.client;

/**
 * When a personalised copy's violet eyes are worth drawing.
 *
 * <p>The copy is drained from its first frame by the base player pass, which
 * carries the drain in its model tint (see
 * {@link EchoVanillaRenderer#ECHO_BODY_TINT}). The eye layer therefore owns one
 * decision only: whether the glow has ramped far enough to show. Tying the
 * drain to that ramp was the bug this policy rules out.</p>
 *
 * <p>The class imports no Minecraft types, so the decision is exercised as
 * arithmetic by the test suite.</p>
 */
public final class EchoEyePassPlan {
    /** Glow above which the eyes are worth drawing. */
    public static final float GLOW_THRESHOLD = 0.02F;

    private EchoEyePassPlan() {
    }

    /** Whether this frame submits the emissive eye islands. */
    public static boolean eyesVisible(float glow) {
        return glow > GLOW_THRESHOLD;
    }
}
