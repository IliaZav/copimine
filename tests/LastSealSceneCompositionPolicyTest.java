import me.copimine.endevent.domain.LastSealSceneCompositionPolicy;
import me.copimine.endevent.domain.LastSealSceneCompositionPolicy.*;

import java.util.HashSet;
import java.util.Set;

/**
 * Master V7 §22.7.2–§22.7.4 executable probe.
 *
 * <p>The Last Seal scene must be a bounded, deterministic composition: 5–7
 * branching fissures, 4–6 shifted plates, 20–35 debris and broken seal
 * fragments. It must rebuild identically after a restart, stay inside the
 * published arena, and never exceed the display budget. The policy has no
 * portal concept at all, which the source probe in
 * {@code test_last_seal_scene_composition.py} also enforces.</p>
 */
public final class LastSealSceneCompositionPolicyTest {
    private static int failures = 0;

    public static void main(String[] args) {
        countsAndBounds();
        deterministic();
        seedChangesComposition();
        insideEveryPublishedRadius();
        budget();
        System.out.println(failures == 0 ? "OK" : "FAILURES " + failures);
        if (failures != 0) {
            System.exit(1);
        }
    }

    private static void countsAndBounds() {
        for (long seed : new long[]{1L, 7L, 42L, 7919L, Long.MIN_VALUE}) {
            for (double radius : new double[]{18.0D, 40.0D, 62.0D, 96.0D}) {
                Scene scene = LastSealSceneCompositionPolicy.compose(seed, radius);
                check("fissures 5..7 at " + seed + "/" + radius,
                        scene.fissures().size() >= LastSealSceneCompositionPolicy.MIN_FISSURES
                                && scene.fissures().size() <= LastSealSceneCompositionPolicy.MAX_FISSURES);
                check("plates 4..6", scene.plates().size() >= LastSealSceneCompositionPolicy.MIN_PLATES
                        && scene.plates().size() <= LastSealSceneCompositionPolicy.MAX_PLATES);
                check("debris 20..35", scene.debris().size()
                        >= LastSealSceneCompositionPolicy.MIN_DEBRIS
                        && scene.debris().size() <= LastSealSceneCompositionPolicy.MAX_DEBRIS);
                check("seven broken seal fragments",
                        scene.fragments().size() == LastSealSceneCompositionPolicy.SEAL_FRAGMENTS);
                check("12..20 branches", scene.totalBranches()
                        >= LastSealSceneCompositionPolicy.MIN_TOTAL_BRANCHES
                        && scene.totalBranches() <= LastSealSceneCompositionPolicy.MAX_TOTAL_BRANCHES);
                for (Fissure fissure : scene.fissures()) {
                    check("fissure length 18..40",
                            fissure.length() >= LastSealSceneCompositionPolicy.MIN_FISSURE_LENGTH
                                    && fissure.length() <= LastSealSceneCompositionPolicy.MAX_FISSURE_LENGTH);
                    check("fissure branches positive", fissure.branches() >= 2);
                    check("fissure angle finite", Double.isFinite(fissure.angle()));
                    check("fissure bend finite", Double.isFinite(fissure.bend()));
                }
                for (Plate plate : scene.plates()) {
                    check("plate mass positive", plate.width() > 0 && plate.depth() > 0
                            && plate.thickness() > 0 && plate.height() > 0);
                    // 2026-12-05 monument scale: the plate is a site fraction,
                    // so it keeps growing with the real arena instead of
                    // collapsing back to a Core-sized pebble.
                    check("plate width is a site fraction", plate.width()
                            >= scene.radius() * 0.05D - 1e-9);
                    check("plate depth is a site fraction", plate.depth()
                            >= scene.radius() * 0.045D - 1e-9);
                    check("plate thickness is monumental", plate.thickness() >= 0.70D - 1e-9);
                    check("plate lift is monumental", plate.height() >= 2.0D - 1e-9);
                }
                for (Debris shard : scene.debris()) {
                    check("debris scale positive", shard.scale() > 0 && shard.height() > 0);
                    check("debris is readable at arena scale", shard.scale() >= 0.45D - 1e-9
                            && shard.height() >= 2.0D - 1e-9);
                    check("debris finite", Double.isFinite(shard.angle())
                            && Double.isFinite(shard.distance()) && Double.isFinite(shard.drift()));
                }
                for (Fragment fragment : scene.fragments()) {
                    check("fragment is a broken monument", fragment.scale() >= 1.0D - 1e-9
                            && fragment.height() >= 1.2D - 1e-9);
                    check("fragment ring is authored outward", fragment.distance()
                            >= scene.radius() * 0.42D - 1e-9);
                }
            }
        }
    }

    private static void deterministic() {
        for (long seed : new long[]{3L, 11L, 9001L}) {
            Scene first = LastSealSceneCompositionPolicy.compose(seed, 62.0D);
            Scene second = LastSealSceneCompositionPolicy.compose(seed, 62.0D);
            check("same seed rebuilds the same fissures", first.fissures().equals(second.fissures()));
            check("same seed rebuilds the same plates", first.plates().equals(second.plates()));
            check("same seed rebuilds the same debris", first.debris().equals(second.debris()));
            check("same seed rebuilds the same fragments", first.fragments().equals(second.fragments()));
            check("same seed has the same digest",
                    LastSealSceneCompositionPolicy.digest(first)
                            .equals(LastSealSceneCompositionPolicy.digest(second)));
        }
    }

    private static void seedChangesComposition() {
        Set<String> digests = new HashSet<>();
        for (long seed = 0L; seed < 16L; seed++) {
            digests.add(LastSealSceneCompositionPolicy.digest(
                    LastSealSceneCompositionPolicy.compose(seed, 62.0D)));
        }
        check("a new site revision produces a different scene", digests.size() >= 12);
    }

    private static void insideEveryPublishedRadius() {
        for (long seed = 0L; seed < 64L; seed++) {
            for (double radius : new double[]{18.0D, 62.0D, 96.0D}) {
                Scene scene = LastSealSceneCompositionPolicy.compose(seed, radius);
                check("scene stays inside the arena circle", LastSealSceneCompositionPolicy.insideSite(scene));
                for (Plate plate : scene.plates()) {
                    check("plate inside radius", plate.distance()
                            + Math.max(plate.width(), plate.depth()) * 0.5D <= scene.radius() * 0.92D);
                }
                for (Debris shard : scene.debris()) {
                    check("debris inside radius", shard.distance() <= scene.radius() * 0.92D);
                }
            }
        }
    }

    private static void budget() {
        for (long seed = 0L; seed < 64L; seed++) {
            Scene scene = LastSealSceneCompositionPolicy.compose(seed, 62.0D);
            check("display budget is the authored ceiling",
                    scene.displayBudget() <= LastSealSceneCompositionPolicy.MAX_DISPLAYS);
            check("no floor cell becomes a display", scene.displayBudget() <= 48);
        }
    }

    private static void check(String message, boolean condition) {
        if (!condition) {
            failures++;
            System.out.println("FAIL " + message);
        }
    }
}
