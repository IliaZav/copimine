package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * V7 §12.2/§14.3: the permanent Kagune is a tall, curved rig, so a single
 * giant box is not a damage target a player can aim at. The server splits the
 * invisible carrier into a small number of overlapping regions along the
 * visible body: base, middle, upper section and tip.
 *
 * <p>The regions follow the authored lean of the current animation state. The
 * client still owns the render pose; this policy only needs to keep the
 * server-authoritative contact volumes on the same side of the base as the
 * visible body so a player can hit what they see. Every region maps back to
 * the same guardian slot and health ledger, and the damage handler
 * deduplicates one swing that touches neighbouring pieces.</p>
 */
public final class TentacleHitRegionPolicy {
    /** Four readable sections: base, middle, upper section, tip. */
    public static final int PERMANENT_REGION_COUNT = 4;
    /** Overlap absorbs the gap between adjacent section centres. */
    public static final double REGION_OVERLAP_BLOCKS = 0.6D;
    /** The mother carrier keeps its full envelope; regions add aim precision. */
    public static final double MIN_REGION_WIDTH_BLOCKS = 1.1D;
    /** Bounded lateral tiling so the native hitbox count stays small. */
    public static final int MAX_SECTION_COLUMNS = 3;
    /** Giant native dimensions used to translate a region into a carrier scale. */
    public static final double GIANT_WIDTH_BLOCKS = 3.6D;
    public static final double GIANT_HEIGHT_BLOCKS = 12.0D;

    private TentacleHitRegionPolicy() {
    }

    /**
     * Deterministic vertical sections for one permanent defender.
     *
     * @param totalHeight configured permanent envelope height in blocks
     * @param bodyWidth   configured permanent envelope width in blocks
     * @param state       current animation state, used for the authored lean
     */
    public static List<Region> permanentRegions(double totalHeight, double bodyWidth,
                                                TentacleAnimationPolicy.State state) {
        if (!Double.isFinite(totalHeight) || totalHeight <= 0.0D) {
            return List.of();
        }
        double width = Double.isFinite(bodyWidth) && bodyWidth > 0.0D
                ? Math.max(bodyWidth, MIN_REGION_WIDTH_BLOCKS) : MIN_REGION_WIDTH_BLOCKS;
        double sectionHeight = totalHeight / PERMANENT_REGION_COUNT
                + REGION_OVERLAP_BLOCKS;
        double lean = leanFraction(state) * totalHeight;
        List<Region> regions = new ArrayList<>(PERMANENT_REGION_COUNT);
        for (int index = 0; index < PERMANENT_REGION_COUNT; index++) {
            double centerY = totalHeight * (index + 0.5D) / PERMANENT_REGION_COUNT;
            double progress = centerY / totalHeight;
            // Curved body: the base stays anchored and the lean grows
            // super-linearly toward the tip.
            double forward = lean * Math.pow(progress, 1.6D);
            regions.add(new Region(index, centerY, forward, width, sectionHeight));
        }
        return List.copyOf(regions);
    }

    /**
     * Lean of the authored pose along the tentacle's facing direction, as a
     * fraction of its total height. Positive leans away from the base toward
     * the target; negative leans back for a wind-up or a flinch.
     */
    public static double leanFraction(TentacleAnimationPolicy.State state) {
        TentacleAnimationPolicy.State canonical =
                TentacleAnimationPolicy.canonical(state);
        if (canonical == null) {
            canonical = TentacleAnimationPolicy.State.READY;
        }
        return switch (canonical) {
            case READY -> 0.10D;
            case EMERGING, SPAWN_UNDER_PLAYER -> 0.0D;
            case TELEGRAPH_GRAB -> 0.16D;
            case GRAB_SUCCESS -> 0.20D;
            case HOLD -> 0.05D;
            case THROW -> 0.24D;
            case SMALL_WINDUP -> -0.14D;
            case SMALL_STRIKE -> 0.28D;
            case SHIELD_CHANNEL -> 0.0D;
            case HIT_RECOVERY -> -0.08D;
            case MISS_RECOVERY, RECOVERY, SMALL_RECOVERY -> 0.04D;
            case DYING, DEAD_RESPAWN, RETRACT -> -0.12D;
        };
    }

    /**
     * Uniform Giant scale that makes one carrier box match the section
     * <em>height</em>. The width term deliberately does not participate: a
     * Giant is 3.6×12, so matching the 2.95-block width would also give a
     * 10-block-tall box and every section would overlap the whole body. The
     * section width is covered by {@link #lateralOffsets(Region)} columns
     * instead, which keeps each box a real, aimable slice.
     */
    public static double carrierScale(Region region) {
        if (region == null) {
            return 1.0D;
        }
        return Math.max(0.05D, region.height()) / GIANT_HEIGHT_BLOCKS * 1.02D;
    }

    /** Native width of one scaled Giant carrier, in blocks. */
    public static double carrierWidth(Region region) {
        return GIANT_WIDTH_BLOCKS * carrierScale(region);
    }

    /**
     * Lateral offsets (along the body's right axis) of the carrier columns
     * that cover the section width. Three columns are enough for the doubled
     * permanent body and keep the entity count bounded; the outer boxes are
     * spread so the covered span equals the requested section width.
     */
    public static List<Double> lateralOffsets(Region region) {
        if (region == null) {
            return List.of(0.0D);
        }
        double carrier = Math.max(0.05D, carrierWidth(region));
        int columns = (int) Math.ceil(region.width() / carrier);
        columns = Math.max(1, Math.min(MAX_SECTION_COLUMNS, columns));
        if (columns == 1) {
            return List.of(0.0D);
        }
        double span = region.width() - carrier;
        List<Double> offsets = new ArrayList<>(columns);
        for (int column = 0; column < columns; column++) {
            offsets.add(-span / 2.0D + span * column / (columns - 1));
        }
        return List.copyOf(offsets);
    }

    public record Region(int index, double centerY, double forwardOffset,
                         double width, double height) {
        public Region {
            if (index < 0 || !Double.isFinite(centerY) || !Double.isFinite(forwardOffset)
                    || !Double.isFinite(width) || !Double.isFinite(height)
                    || centerY < 0.0D || width <= 0.0D || height <= 0.0D) {
                throw new IllegalArgumentException("invalid tentacle hit region");
            }
        }
    }
}
