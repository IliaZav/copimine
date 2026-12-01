import me.copimine.endevent.domain.TentacleAnimationPolicy;
import me.copimine.endevent.domain.TentacleHitRegionPolicy;

public final class TentacleHitRegionPolicyTest {
    public static void main(String[] args) {
        var regions = TentacleHitRegionPolicy.permanentRegions(
                9.76D, 2.95D, TentacleAnimationPolicy.State.READY);
        require(regions.size() == 4, "the permanent body exposes base, middle, upper and tip");
        double previousCenter = -1.0D;
        for (var region : regions) {
            require(region.centerY() > previousCenter, "regions are ordered from base to tip");
            previousCenter = region.centerY();
            require(region.width() >= 1.1D, "a section is wide enough to aim at");
        }
        var tip = regions.get(3);
        require(tip.centerY() + tip.height() / 2.0D >= 9.76D,
                "the tip section covers the top of the visible body");
        require(tip.forwardOffset() > regions.get(0).forwardOffset(),
                "the tip follows the lean farther than the anchored base");
        require(TentacleHitRegionPolicy.carrierScale(tip) > 0.0D,
                "each region has a positive carrier scale");
        // The box height follows the section, not the 2.95-block body width;
        // otherwise every section would cover the whole 9.76-block body.
        require(TentacleHitRegionPolicy.carrierScale(tip) * TentacleHitRegionPolicy.GIANT_HEIGHT_BLOCKS
                        < 9.76D,
                "a section carrier is shorter than the whole body");
        var offsets = TentacleHitRegionPolicy.lateralOffsets(tip);
        require(offsets.size() == TentacleHitRegionPolicy.MAX_SECTION_COLUMNS,
                "the width is covered by bounded lateral columns");
        double span = offsets.get(offsets.size() - 1) - offsets.get(0)
                + TentacleHitRegionPolicy.carrierWidth(tip);
        require(Math.abs(span - tip.width()) < 0.05D,
                "the outer columns cover the requested section width");

        var windup = TentacleHitRegionPolicy.permanentRegions(
                9.76D, 2.95D, TentacleAnimationPolicy.State.SMALL_WINDUP);
        var strike = TentacleHitRegionPolicy.permanentRegions(
                9.76D, 2.95D, TentacleAnimationPolicy.State.SMALL_STRIKE);
        require(windup.get(3).forwardOffset() < 0.0D,
                "a wind-up leans the tip away from the target");
        require(strike.get(3).forwardOffset() > regions.get(3).forwardOffset(),
                "a directed strike leans farther forward than the idle pose");

        // Damage is only accepted in READY/SHIELD_CHANNEL/SMALL_RECOVERY, so
        // those poses must still put the tip inside the configured envelope.
        for (var state : new TentacleAnimationPolicy.State[]{
                TentacleAnimationPolicy.State.READY,
                TentacleAnimationPolicy.State.SHIELD_CHANNEL,
                TentacleAnimationPolicy.State.SMALL_RECOVERY}) {
            var pose = TentacleHitRegionPolicy.permanentRegions(9.76D, 2.95D, state);
            require(Math.abs(pose.get(3).forwardOffset()) < 9.76D,
                    "an accepted-damage pose stays within the arena-scale body");
        }

        require(TentacleHitRegionPolicy.permanentRegions(0.0D, 2.95D,
                TentacleAnimationPolicy.State.READY).isEmpty(),
                "a missing envelope exposes no hit regions");
        require(TentacleHitRegionPolicy.permanentRegions(Double.NaN, 2.95D,
                TentacleAnimationPolicy.State.READY).isEmpty(),
                "a non-finite envelope exposes no hit regions");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
