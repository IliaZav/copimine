import java.util.OptionalDouble;
import me.copimine.endevent.domain.BossHitboxPose;
import me.copimine.endevent.domain.BossHitboxProfile;
import me.copimine.endevent.domain.BossHitboxTransformPolicy;
import me.copimine.endevent.domain.BossOrientedHitboxPolicy;

/**
 * Behavioural regression for
 * {@code BOSS_CARRIER_DAMAGE_BLOCKED reason=outside-composite-hitbox}.
 *
 * <p>The client can only target the carrier's own entity AABB, whose centre
 * is the natural place for a player to aim. On the authored Guardian that
 * centre line runs between the two thin legs, so a legitimate melee swing at
 * shin height crossed neither leg box and the damage gate cancelled it. The
 * same mismatch appears at the carrier AABB edges: Paper's selector is
 * axis-aligned, the model boxes are oriented, and the client interpolates the
 * animation between server ticks, so a visible hit can be a few centimetres
 * outside the sampled box.</p>
 *
 * <p>The gate must still reject a fabricated attack aimed away from the body;
 * {@code tests/RunEndRiftBossHitboxLive.ps1} aims twenty blocks above the
 * Guardian and expects {@code outside-composite-hitbox}.</p>
 */
public final class BossCarrierHitTolerancePolicyTest {
    private static final double TOLERANCE = 0.45D;

    public static void main(String[] args) {
        BossHitboxProfile profile = BossHitboxProfile.canonical();
        BossHitboxTransformPolicy.Anchor anchor =
                new BossHitboxTransformPolicy.Anchor(0.0D, 64.0D, 0.0D, 0.0D);

        // The carrier AABB centre line at shin height: a real player standing
        // two blocks south and aiming at the boss's centre. The two leg boxes
        // sit at x = +-0.188 +- 0.094, so x = 0 is the rendered gap between
        // them and the exact test misses.
        BossOrientedHitboxPolicy.Vec3 shinEye =
                new BossOrientedHitboxPolicy.Vec3(0.0D, 64.0D + 1.62D, 2.0D);
        BossOrientedHitboxPolicy.Ray betweenLegs = ray(shinEye,
                new BossOrientedHitboxPolicy.Vec3(0.0D, 64.0D + 1.2D, 0.0D));
        check(!hitsAnyPart(profile, anchor, betweenLegs, 0.0D),
                "fixture sanity: the carrier-centre shin ray must miss every exact box");
        check(hitsAnyPart(profile, anchor, betweenLegs, TOLERANCE),
                "a legitimate carrier-centre hit must be accepted by the near-miss tolerance");

        // A visible chest hit must still be accepted by the exact chest box.
        BossOrientedHitboxPolicy.Ray chest = ray(shinEye,
                new BossOrientedHitboxPolicy.Vec3(0.0D, 64.0D + 3.16D, 0.0D));
        check(hitsAnyPart(profile, anchor, chest, 0.0D),
                "a chest-height hit must still be attributed to the exact chest box");

        // Animation/client interpolation slack: a hit a few centimetres outside
        // a limb box is still a hit on the rendered limb. Stand beside the
        // Guardian at upper-arm height (y = 3.3 above the feet) and aim
        // 0.40 blocks outside the authored arm surface - inside the tolerance,
        // outside the exact box.
        BossOrientedHitboxPolicy.Ray grazedArm = new BossOrientedHitboxPolicy.Ray(
                new BossOrientedHitboxPolicy.Vec3(0.583D + 0.40D, 64.0D + 3.3D, 2.0D),
                new BossOrientedHitboxPolicy.Vec3(0.0D, 0.0D, -2.0D));
        check(!hitsAnyPart(profile, anchor, grazedArm, 0.0D),
                "fixture sanity: the grazed arm ray must miss every exact box");
        check(hitsAnyPart(profile, anchor, grazedArm, TOLERANCE),
                "a grazed visible limb hit must be accepted by the near-miss tolerance");

        // The fabricated miss probe: the live runner aims twenty blocks above
        // the Guardian. That must stay blocked, tolerance or not.
        BossOrientedHitboxPolicy.Ray emptyAir = ray(shinEye,
                new BossOrientedHitboxPolicy.Vec3(0.0D, 64.0D + 20.0D, 0.0D));
        check(!hitsAnyPart(profile, anchor, emptyAir, TOLERANCE),
                "an attack aimed far above the boss must stay blocked");

        // So must an attack aimed far to the side.
        BossOrientedHitboxPolicy.Ray beside = ray(shinEye,
                new BossOrientedHitboxPolicy.Vec3(-20.0D, 64.0D + 1.2D, 0.0D));
        check(!hitsAnyPart(profile, anchor, beside, TOLERANCE),
                "an attack aimed far to the side must stay blocked");

        // Inflating a box must never move or rotate it, only grow it.
        BossOrientedHitboxPolicy.OrientedBox chestBox =
                BossOrientedHitboxPolicy.fromPartWithPose(
                        profile.part(BossHitboxProfile.PartId.CHEST), anchor, BossHitboxPose.NONE);
        BossOrientedHitboxPolicy.OrientedBox inflated =
                BossOrientedHitboxPolicy.inflate(chestBox, TOLERANCE);
        check(inflated.center().equals(chestBox.center()),
                "inflation must not move the box centre");
        check(inflated.orientation().equals(chestBox.orientation()),
                "inflation must not change the box orientation");
        check(Math.abs(inflated.halfExtents().x()
                        - (chestBox.halfExtents().x() + TOLERANCE)) < 1.0E-12D
                        && Math.abs(inflated.halfExtents().y()
                        - (chestBox.halfExtents().y() + TOLERANCE)) < 1.0E-12D
                        && Math.abs(inflated.halfExtents().z()
                        - (chestBox.halfExtents().z() + TOLERANCE)) < 1.0E-12D,
                "inflation must add the margin on every local axis");
        check(BossOrientedHitboxPolicy.inflate(chestBox, 0.0D) == chestBox,
                "a zero margin must return the same box");

        // The tolerance is the documented gate constant, not an unbounded fudge.
        check(Math.abs(TOLERANCE
                        - me.copimine.endevent.runtime.BossHitboxController
                        .CARRIER_RAY_TOLERANCE_BLOCKS) < 1.0E-12D,
                "the test must exercise the production tolerance constant");
        check(TOLERANCE > 0.30D && TOLERANCE < 1.0D,
                "tolerance must cover half the carrier AABB without swallowing open air");

        System.out.println("BossCarrierHitTolerancePolicyTest OK");
    }

    private static BossOrientedHitboxPolicy.Ray ray(BossOrientedHitboxPolicy.Vec3 origin,
                                                    BossOrientedHitboxPolicy.Vec3 target) {
        return new BossOrientedHitboxPolicy.Ray(origin, target.subtract(origin));
    }

    private static boolean hitsAnyPart(BossHitboxProfile profile,
                                       BossHitboxTransformPolicy.Anchor anchor,
                                       BossOrientedHitboxPolicy.Ray ray,
                                       double margin) {
        for (BossHitboxProfile.Part part : profile.parts()) {
            BossOrientedHitboxPolicy.OrientedBox box =
                    BossOrientedHitboxPolicy.fromPartWithPose(part, anchor, BossHitboxPose.NONE);
            OptionalDouble hit = BossOrientedHitboxPolicy.nearestHitDistance(
                    ray, margin == 0.0D ? box : BossOrientedHitboxPolicy.inflate(box, margin), 8.0D);
            if (hit.isPresent()) {
                return true;
            }
        }
        return false;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
