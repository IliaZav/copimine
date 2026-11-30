package me.copimine.client;

/**
 * Keeps the authored tentacle rig's model-unit to world-unit conversion in
 * one place. The source Kagune model is authored in compact Blockbench units;
 * its imported coordinates are rendered directly and need one compact scale.
 */
public final class EndRiftTentacleWorldScalePolicy {
    public static final float MODEL_UNITS_PER_BLOCK = 16.0F;
    /** Keeps the supplied 7.8681-unit tentacle compact instead of arena-dominating. */
    public static final float BASE_RENDER_SCALE = 0.40F;
    /** Renders the 7.8681-unit authored height at about 4.9 world blocks. */
    public static final float BASE_LENGTH_RENDER_SCALE = 0.62F;
    /**
     * V7 §12.1: the permanent defensive Kagune is rendered at roughly twice
     * the ambush/ring size, 9-10 blocks tall instead of 4.5-5. The source
     * model is authored once; only the role multiplier changes, so the pose,
     * bones and sockets stay identical.
     */
    public static final float PERMANENT_MODEL_MULTIPLIER = 2.0F;
    /** Rendered height of a permanent defender in world blocks. */
    public static final float PERMANENT_RENDERED_HEIGHT_BLOCKS =
            7.8681F * BASE_LENGTH_RENDER_SCALE * PERMANENT_MODEL_MULTIPLIER;

    private EndRiftTentacleWorldScalePolicy() {
    }

    /** Role tag the server attaches to a permanent Last Seal defender. */
    public static boolean isPermanentDefender(String role) {
        return "PERMANENT".equals(role);
    }

    /** Matrix X/Z scale for a role, including the doubled permanent body. */
    public static float widthScaleForRole(float rigScale, String role) {
        return rendererScaleForRig(rigScale)
                * (isPermanentDefender(role) ? PERMANENT_MODEL_MULTIPLIER : 1.0F);
    }

    /** Matrix Y scale for a role, including the doubled permanent body. */
    public static float lengthScaleForRole(float rigScale, String role) {
        return rendererLengthScaleForRig(rigScale)
                * (isPermanentDefender(role) ? PERMANENT_MODEL_MULTIPLIER : 1.0F);
    }

    /** World height for a role, used by the hitbox and reach policies. */
    public static float worldHeightForRole(float authoredUnits, float rigScale, String role) {
        float safeUnits = Float.isFinite(authoredUnits) ? Math.max(0.0F, authoredUnits) : 0.0F;
        return safeUnits * lengthScaleForRole(rigScale, role);
    }

    /**
     * Returns the matrix scale for the imported source model. The importer
     * leaves source dimensions in Blockbench units instead of pre-scaling them.
     */
    public static float rendererScaleForRig(float rigScale) {
        float safe = Float.isFinite(rigScale) && rigScale > 0.0F ? rigScale : 1.0F;
        return safe * BASE_RENDER_SCALE;
    }

    public static float rendererLengthScaleForRig(float rigScale) {
        float safe = Float.isFinite(rigScale) && rigScale > 0.0F ? rigScale : 1.0F;
        return safe * BASE_LENGTH_RENDER_SCALE;
    }

    /**
     * Converts an authored rig height to world blocks.
     *
     * <p>The importer leaves source dimensions in raw Blockbench units and the
     * renderer applies {@link #rendererLengthScaleForRig(float)} directly, so
     * the authored height is multiplied by the same length scale - it is NOT
     * divided by {@link #MODEL_UNITS_PER_BLOCK}. Dividing here reported the
     * 7.8681-unit rig as 0.30 blocks while the comment above and the renderer
     * both put it at about 4.9. Kept consistent with the two methods above.
     */
    public static float worldHeightForAuthoredUnits(float authoredUnits,
                                                    float rigScale) {
        float safeUnits = Float.isFinite(authoredUnits) ? Math.max(0.0F, authoredUnits) : 0.0F;
        return safeUnits * rendererLengthScaleForRig(rigScale);
    }
}
