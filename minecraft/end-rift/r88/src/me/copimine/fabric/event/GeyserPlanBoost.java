package me.copimine.fabric.event;

import java.util.ArrayList;
import java.util.List;

/**
 * R88 GeyserPlanBoost:
 * Ensures Phase II normal geysers spawn multiple simultaneous volcanic eruptions (3-6 clusters)
 * even for 1-2 players by adding flanking pressure-vent targets around each player's movement zone,
 * while letting GuardianGeyserPlan.normal perform all native terrain & escape-lane checks.
 */
public final class GeyserPlanBoost {
    private static final double[][] FLANKS = {
        {4.2, 0.0}, {-4.2, 0.0}, {0.0, 4.2}, {0.0, -4.2},
        {3.5, 3.5}, {-3.5, 3.5}, {3.5, -3.5}, {-3.5, -3.5}
    };

    private GeyserPlanBoost() {}

    public static List<GuardianGeyserPlan.Feet> expandTargets(
        GuardianGeyserPlan.Feet boss,
        List<GuardianGeyserPlan.Feet> targets,
        int seed
    ) {
        if (targets == null || targets.isEmpty()) return targets;
        if (targets.size() >= 4) return targets;
        ArrayList<GuardianGeyserPlan.Feet> out = new ArrayList<>(Math.max(5, targets.size() * 2 + 2));
        out.addAll(targets);
        int want = Math.min(5, Math.max(4, targets.size() + 3));
        int baseIdx = Math.floorMod(seed * 3, FLANKS.length);
        int added = 0;
        for (int attempt = 0; attempt < FLANKS.length && out.size() < want; attempt++) {
            GuardianGeyserPlan.Feet anchor = targets.get(attempt % targets.size());
            double[] off = FLANKS[(baseIdx + attempt * 2 + (added & 1)) % FLANKS.length];
            double nx = anchor.x() + off[0];
            double nz = anchor.z() + off[1];
            // Keep flank vents at least 2.5 blocks clear of the boss's own feet so visuals stay crisp
            if (boss != null) {
                double dx = nx - boss.x();
                double dz = nz - boss.z();
                if (dx * dx + dz * dz < 6.25) continue;
            }
            out.add(new GuardianGeyserPlan.Feet(nx, anchor.y(), nz));
            added++;
        }
        return out;
    }
}
