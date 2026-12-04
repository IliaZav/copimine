package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Master V7 §22.7.2–§22.7.4: the authored Last Seal scene.
 *
 * <p>The final phase is a physically opened, broken seal that reads as two
 * dimensions colliding — not five particle clusters and not a portal room.
 * This policy owns the deterministic composition only: fissure lines, shifted
 * world plates, levitating debris and broken seal fragments. It deliberately
 * places <b>no</b> portal block, frame, gateway or teleport point. The one
 * §13.1 exception lives in the client presentation, not here: the vanilla
 * star-depth render type may be drawn on the floor of an open fissure, as
 * visual material only, with no block, collision or travel behaviour.</p>
 *
 * <p>Everything is bounded and seeded: the same site revision always produces
 * the same scene, a restart rebuilds it identically, and the display budget is
 * a hard ceiling rather than a per-tick growth. Coordinates are polar around
 * the published Core anchor, never fixed world X/Z.</p>
 *
 * <p><b>2026-12-05 monument scale.</b> The authored masses were increased so
 * the scene fills the real 69-block arena: shifted plates are sized as a
 * fraction of the site, the seven broken seal segments sit on a ~24-29 block
 * ring instead of hugging the Core, and the levitating debris is larger and
 * lifted higher. The authored 5-7 fissures, 4-6 plates, 20-35 debris and seven
 * fragments are unchanged, and every mass still passes {@link #insideSite}.</p>
 */
public final class LastSealSceneCompositionPolicy {
    /** §22.7.2: 5–7 main branching floor fissures. */
    public static final int MIN_FISSURES = 5;
    public static final int MAX_FISSURES = 7;
    /** §22.7.2: 12–20 branches across the main fissures. */
    public static final int MIN_TOTAL_BRANCHES = 12;
    public static final int MAX_TOTAL_BRANCHES = 20;
    /** §22.7.2: 18–40 blocks long on the current site scale. */
    public static final double MIN_FISSURE_LENGTH = 18.0D;
    public static final double MAX_FISSURE_LENGTH = 40.0D;
    /** §22.7.2: 4–6 shifted world plates per site. */
    public static final int MIN_PLATES = 4;
    public static final int MAX_PLATES = 6;
    /** §22.7.2: 20–35 levitating decorative debris. */
    public static final int MIN_DEBRIS = 20;
    public static final int MAX_DEBRIS = 35;
    /** §22.7.2: broken monumental seal segments. */
    public static final int SEAL_FRAGMENTS = 7;
    /**
     * Server-owned display ceiling. Plates, debris and fragments are real
     * client-visible masses, so the total stays small enough for a 20-player
     * raid; no floor cell becomes a dynamic display.
     */
    public static final int MAX_DISPLAYS = MAX_PLATES + MAX_DEBRIS + SEAL_FRAGMENTS;

    private LastSealSceneCompositionPolicy() {
    }

    /** One branching floor fissure, anchored at {@code angle} from the Core. */
    public record Fissure(int index, double angle, double length, int branches,
                          double branchSpread, double bend, double depth, double phase) {
    }

    /** One shifted plate of world rock, visibly displaced and tilted. */
    public record Plate(int index, double angle, double distance, double height,
                        double width, double depth, double thickness,
                        double yaw, double tilt, double phase) {
    }

    /** One slow levitating debris shard. */
    public record Debris(int index, double angle, double distance, double height,
                         double scale, double spin, double drift, double phase) {
    }

    /** One broken segment of the monumental seal ring. */
    public record Fragment(int index, double angle, double distance, double height,
                           double scale, double yaw, double tilt, double phase) {
    }

    /** The complete deterministic scene for one site revision. */
    public record Scene(long seed, double radius,
                        List<Fissure> fissures,
                        List<Plate> plates,
                        List<Debris> debris,
                        List<Fragment> fragments) {
        public int displayBudget() {
            return plates.size() + debris.size() + fragments.size();
        }

        public int totalBranches() {
            int total = 0;
            for (Fissure fissure : fissures) {
                total += fissure.branches();
            }
            return total;
        }
    }

    /**
     * Compose the scene from a stable seed and the published arena radius.
     *
     * @param seed   stable per site revision/event generation
     * @param radius validated playable radius; values below 18 are clamped so a
     *               small test arena still gets a readable composition
     */
    public static Scene compose(long seed, double radius) {
        double site = Math.max(18.0D, Double.isFinite(radius) ? radius : 18.0D);
        Random random = new Random(seed);
        int fissureCount = MIN_FISSURES + random.nextInt(MAX_FISSURES - MIN_FISSURES + 1);
        int plateCount = MIN_PLATES + random.nextInt(MAX_PLATES - MIN_PLATES + 1);
        int debrisCount = MIN_DEBRIS + random.nextInt(MAX_DEBRIS - MIN_DEBRIS + 1);
        List<Fissure> fissures = new ArrayList<>(fissureCount);
        double baseAngle = random.nextDouble() * Math.PI * 2.0D;
        for (int index = 0; index < fissureCount; index++) {
            double angle = baseAngle + Math.PI * 2.0D * index / fissureCount
                    + (random.nextDouble() - 0.5D) * 0.42D;
            double length = Math.clamp(site * (0.55D + random.nextDouble() * 0.40D),
                    MIN_FISSURE_LENGTH, MAX_FISSURE_LENGTH);
            int branches = 2 + random.nextInt(3);
            fissures.add(new Fissure(index, angle, length, branches,
                    0.35D + random.nextDouble() * 0.55D,
                    (random.nextDouble() - 0.5D) * 2.0D,
                    0.65D + random.nextDouble() * 1.35D,
                    random.nextDouble() * Math.PI * 2.0D));
        }
        // Normalise the branch total into the authored 12–20 band while keeping
        // every fissure branch-bearing (a fissure without a split reads as a
        // clean glowing stripe, exactly what §22.7.2 rejects).
        int totalBranches = fissures.stream().mapToInt(Fissure::branches).sum();
        while (totalBranches < MIN_TOTAL_BRANCHES) {
            int index = random.nextInt(fissures.size());
            Fissure old = fissures.get(index);
            fissures.set(index, new Fissure(old.index(), old.angle(), old.length(),
                    old.branches() + 1, old.branchSpread(), old.bend(), old.depth(), old.phase()));
            totalBranches++;
        }
        while (totalBranches > MAX_TOTAL_BRANCHES) {
            int index = -1;
            for (int candidate = 0; candidate < fissures.size(); candidate++) {
                if (fissures.get(candidate).branches() > 2) {
                    index = candidate;
                    break;
                }
            }
            if (index < 0) {
                break;
            }
            Fissure old = fissures.get(index);
            fissures.set(index, new Fissure(old.index(), old.angle(), old.length(),
                    old.branches() - 1, old.branchSpread(), old.bend(), old.depth(), old.phase()));
            totalBranches--;
        }
        List<Plate> plates = new ArrayList<>(plateCount);
        double plateBase = random.nextDouble() * Math.PI * 2.0D;
        for (int index = 0; index < plateCount; index++) {
            double angle = plateBase + Math.PI * 2.0D * index / plateCount
                    + (random.nextDouble() - 0.5D) * 0.35D;
            // Monument scale (2026-12-05): the plates are authored as fractions
            // of the site so a small test arena stays bounded, while the real
            // 57-block site gets 2.8-5.7 block wide, 2.6-5.1 block deep
            // displaced world masses on a 25-39 block ring. The outward cap
            // keeps the whole envelope inside the plan radius so a plate is
            // admitted instead of dropped. Fragments sit on a wider broken
            // ring and the debris is both larger and lifted further into the
            // open volume.
            plates.add(new Plate(index, angle,
                    site * (0.44D + random.nextDouble() * 0.24D),
                    2.0D + random.nextDouble() * 5.6D,
                    site * (0.050D + random.nextDouble() * 0.050D),
                    site * (0.045D + random.nextDouble() * 0.045D),
                    0.70D + random.nextDouble() * 0.90D,
                    random.nextDouble() * Math.PI * 2.0D,
                    (random.nextDouble() - 0.5D) * 0.85D,
                    random.nextDouble() * Math.PI * 2.0D));
        }
        List<Debris> debris = new ArrayList<>(debrisCount);
        for (int index = 0; index < debrisCount; index++) {
            debris.add(new Debris(index,
                    random.nextDouble() * Math.PI * 2.0D,
                    site * (0.18D + random.nextDouble() * 0.70D),
                    2.0D + random.nextDouble() * 8.0D,
                    0.45D + random.nextDouble() * 0.90D,
                    (random.nextDouble() - 0.5D) * 0.08D,
                    0.18D + random.nextDouble() * 0.42D,
                    random.nextDouble() * Math.PI * 2.0D));
        }
        List<Fragment> fragments = new ArrayList<>(SEAL_FRAGMENTS);
        for (int index = 0; index < SEAL_FRAGMENTS; index++) {
            fragments.add(new Fragment(index,
                    Math.PI * 2.0D * index / SEAL_FRAGMENTS + (random.nextDouble() - 0.5D) * 0.20D,
                    site * (0.42D + random.nextDouble() * 0.08D),
                    1.2D + random.nextDouble() * 2.0D,
                    1.0D + random.nextDouble() * 2.4D,
                    random.nextDouble() * Math.PI * 2.0D,
                    (random.nextDouble() - 0.5D) * 0.55D,
                    random.nextDouble() * Math.PI * 2.0D));
        }
        return new Scene(seed, site, List.copyOf(fissures), List.copyOf(plates),
                List.copyOf(debris), List.copyOf(fragments));
    }

    /** True when every authored mass sits inside the published arena circle. */
    public static boolean insideSite(Scene scene) {
        if (scene == null) {
            return false;
        }
        double limit = scene.radius() * 0.92D;
        for (Plate plate : scene.plates()) {
            if (plate.distance() + Math.max(plate.width(), plate.depth()) * 0.5D > limit) {
                return false;
            }
        }
        for (Debris shard : scene.debris()) {
            if (shard.distance() > limit) {
                return false;
            }
        }
        for (Fragment fragment : scene.fragments()) {
            if (fragment.distance() > limit) {
                return false;
            }
        }
        for (Fissure fissure : scene.fissures()) {
            // A fissure is a floor line from the Core outwards: on the smallest
            // legal site its authored 18-block length reaches the rim exactly,
            // so the line budget is the radius itself, not the mass inset.
            if (fissure.length() > scene.radius()) {
                return false;
            }
        }
        return true;
    }

    /** Deterministic digest used in logs so a visual report can name the scene. */
    public static String digest(Scene scene) {
        if (scene == null) {
            return "none";
        }
        long hash = 1125899906842597L ^ scene.seed();
        hash = hash * 31L + scene.fissures().size();
        hash = hash * 31L + scene.plates().size();
        hash = hash * 31L + scene.debris().size();
        for (Fissure fissure : scene.fissures()) {
            hash = hash * 31L + Double.doubleToLongBits(fissure.length());
            hash = hash * 31L + fissure.branches();
        }
        return Long.toUnsignedString(hash, 16);
    }
}
