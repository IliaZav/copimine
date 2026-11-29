package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Presentation-only choreography for the victory ceremony (master V7 §20.12,
 * acceptance V7-45).
 *
 * <p>The ceremony exists to show the player what the durable reward machine has
 * already decided. It must never create, roll, deliver or delay an item. This
 * policy therefore knows only three things: which legal artifacts are shown,
 * whether one of them is the rare one, and how many ticks each visual stage
 * lasts.</p>
 *
 * <p>The list is derived from committed outcomes by the caller; this class never
 * decides eligibility. An entry is created only when the corresponding reward
 * is actually issued or durably entitled, so the ceremony cannot lie about a
 * rare drop that did not happen.</p>
 */
public final class VictoryCeremonyPolicy {
    /** Core re-ignites and the survivors' energy returns. 1.5 s. */
    public static final int CORE_AWAKEN_TICKS = 30;
    /** Concentric rings expand around the restored Core. 2.5 s. */
    public static final int RING_TICKS = 50;
    /** Three-dimensional artifact models rise and orbit. 5.0 s. */
    public static final int ARTIFACT_TICKS = 100;
    /** The rare artifact gets its own light and sound accent. 2.0 s. */
    public static final int RARE_FOCUS_TICKS = 40;
    /** Streams leave for the lawful recipients and the seal settles. 2.0 s. */
    public static final int DISPERSE_TICKS = 40;

    public static final int TOTAL_TICKS = CORE_AWAKEN_TICKS
            + RING_TICKS + ARTIFACT_TICKS + RARE_FOCUS_TICKS + DISPERSE_TICKS;

    /** A full roster is 20; keep a defensive bound for malformed snapshots. */
    public static final int MAX_SHARD_DISPLAYS = 50;

    private VictoryCeremonyPolicy() {
    }

    /**
     * Builds the deterministic artifact list.
     *
     * @param shardWinners number of lawful winners entitled to a shard
     * @param nightCloakWon true only when the durable independent roll was won
     *                      and the random artifact is therefore actually shown
     * @param returnStoneIssued true only when the return stone operation was
     *                          accepted or durably queued
     */
    public static List<Entry> entries(
            int shardWinners, boolean nightCloakWon, boolean returnStoneIssued) {
        return entries(shardWinners, nightCloakWon ? 1 : 0, returnStoneIssued);
    }

    public static List<Entry> entries(int shardWinners, int nightCloakWinners, boolean returnStoneIssued) {
        List<Entry> entries = new ArrayList<>();
        int shards = Math.max(0, Math.min(MAX_SHARD_DISPLAYS, shardWinners));
        for (int index = 0; index < shards; index++) {
            entries.add(new Entry(Artifact.SHARD, false));
        }
        for (int index = 0; index < Math.min(shards, nightCloakWinners); index++) {
            entries.add(new Entry(Artifact.NIGHT_CLOAK, true));
        }
        if (returnStoneIssued) {
            entries.add(new Entry(Artifact.RETURN_STONE, false));
        }
        return List.copyOf(entries);
    }

    /** Zero-based presentation stage; {@code COMPLETE} owns no visuals. */
    public static Stage stageAt(long elapsedTicks) {
        long elapsed = Math.max(0L, elapsedTicks);
        if (elapsed < CORE_AWAKEN_TICKS) {
            return Stage.CORE_AWAKEN;
        }
        if (elapsed < CORE_AWAKEN_TICKS + RING_TICKS) {
            return Stage.RINGS;
        }
        if (elapsed < CORE_AWAKEN_TICKS + RING_TICKS + ARTIFACT_TICKS) {
            return Stage.ARTIFACTS;
        }
        if (elapsed < CORE_AWAKEN_TICKS + RING_TICKS + ARTIFACT_TICKS
                + RARE_FOCUS_TICKS) {
            return Stage.RARE_FOCUS;
        }
        if (elapsed < TOTAL_TICKS) {
            return Stage.DISPERSE;
        }
        return Stage.COMPLETE;
    }

    /** Tick at which the artifact models must appear. */
    public static int artifactsAppearAt() {
        return CORE_AWAKEN_TICKS + RING_TICKS;
    }

    /** Tick at which the rare artifact receives its distinct accent. */
    public static int rareFocusAt() {
        return CORE_AWAKEN_TICKS + RING_TICKS + ARTIFACT_TICKS;
    }

    /** Tick from which streams visibly travel to the recipients. */
    public static int disperseAt() {
        return rareFocusAt() + RARE_FOCUS_TICKS;
    }

    /** Adds the ceremony's bounded, non-blocking runtime window. */
    public static boolean withinOwnerWindow() {
        return TOTAL_TICKS >= 200 && TOTAL_TICKS <= 400;
    }

    /** Stable ring position; never random, so restarts cannot reshuffle. */
    public static double orbitAngle(int index, int count, long elapsedTicks) {
        double safeCount = Math.max(1, count);
        // A constant drift keeps the models alive; the repeated sine keeps the
        // exact position a pure function of tick + slot.
        return (Math.PI * 2.0D * index / safeCount) + Math.sin(elapsedTicks * 0.02D) * 0.15D;
    }

    public static double bobOffset(int index, long elapsedTicks) {
        return Math.sin(elapsedTicks * 0.10D + index * 0.9D) * 0.14D;
    }

    public enum Stage {
        CORE_AWAKEN,
        RINGS,
        ARTIFACTS,
        RARE_FOCUS,
        DISPERSE,
        COMPLETE
    }

    public enum Artifact {
        SHARD,
        NIGHT_CLOAK,
        RETURN_STONE
    }

    public record Entry(Artifact artifact, boolean rare) {
        public Entry {
            if (artifact == null) {
                throw new IllegalArgumentException("artifact is required");
            }
            if (rare && artifact != Artifact.NIGHT_CLOAK) {
                throw new IllegalArgumentException("only the night cloak is rare");
            }
        }
    }
}
