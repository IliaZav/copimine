package me.copimine.fabric.event;

import me.copimine.fabric.WaveOneScene;

/**
 * Wave I only. Preserve the single unique shard-bearing elite.
 * Scale actual escort and pursuit spawn budgets against active participants,
 * with a hard aggregate peak of 140 mobs if both groups overlap.
 */
public final class WaveOneHordeBudget {
    private static final int MAX_FORMATION = 80;
    private static final int MAX_HUNTERS = 60;
    private WaveOneHordeBudget() {}

    public static int escorts(int originalPlannedCount, int cycle, RiftService event) {
        int active = event.bossPlayers().size();
        if (active == 0) return 0;
        // The elite is one mob counted in the old formation, but must never duplicate.
        int oldTotal = 1 + WaveOneScene.escortCount(active, cycle);
        return Math.min(MAX_FORMATION, oldTotal * 5) - 1;
    }

    public static int hunters(int originalRosterCount, int cycle, RiftService event) {
        int active = event.bossPlayers().size();
        if (active == 0) return 0;
        return Math.min(MAX_HUNTERS, WaveOneScene.huntCount(active, cycle) * 5);
    }
}
