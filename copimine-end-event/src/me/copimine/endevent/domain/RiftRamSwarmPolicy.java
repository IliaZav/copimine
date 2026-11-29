package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * The finite elite pack released by each shattered Rift Ram pillar.
 *
 * <p>Master V7 §22.2 supersedes the old Endermite-only release: a pillar must
 * release a real, <em>diverse</em> mix of the approved combat archetypes
 * (zombie tank, skeleton ranged, spider support, enderman caster), and the
 * whole encounter owes exactly five bounded releases, one per physically
 * destroyed pillar. The pack is small enough to stay readable in the arena and
 * hard-capped so a missed cleanup can never turn the wave into an add farm.</p>
 *
 * <p>Composition is a pure deterministic function of {@code (release, slot)}.
 * That is what makes every slot and every death durable without storing a new
 * parallel actor table: a restored release and an in-flight spawn agree on the
 * exact body that belongs in slot {@code n}.</p>
 */
public final class RiftRamSwarmPolicy {
    /** One release per physically destroyed pillar (four ordinary + finale). */
    public static final int RELEASE_EVENTS = RiftRamPolicy.PILLAR_COUNT;

    /** Smallest legal release; a pillar never pops a single token body. */
    public static final int MIN_PER_RELEASE = 2;

    /** Largest roll before the shared living cap is applied. */
    public static final int MAX_PER_RELEASE = 6;

    /** Hard ceiling on living event-owned pack actors. */
    public static final int LIVING_CAP = 8;

    /** Approved ordinary archetypes; no Endermite and no decorative body. */
    public enum Archetype {
        ZOMBIE,
        SKELETON,
        SPIDER,
        ENDERMAN
    }

    private static final Archetype[] ARCHETYPES = Archetype.values();

    private RiftRamSwarmPolicy() {
    }

    /**
     * Bodies a release asks for, before the living cap.
     *
     * <p>The roll grows with the release ordinal and the party-size pressure
     * bonus, then clamps to the authored band. It is deliberately not random:
     * a restart must reproduce the same request for the same pillar.</p>
     */
    public static int requestedFor(int releaseOrdinal, int pressureBonus) {
        int ordinal = Math.max(0, releaseOrdinal);
        int bonus = Math.max(0, Math.min(2, pressureBonus));
        return Math.max(MIN_PER_RELEASE,
                Math.min(MAX_PER_RELEASE, MIN_PER_RELEASE + Math.floorMod(ordinal, 3) + bonus));
    }

    /** Bodies admitted now, bounded by the shared living cap. */
    public static int admitted(int livingPack, int requested) {
        int living = Math.max(0, livingPack);
        int room = LIVING_CAP - living;
        if (room <= 0) {
            return 0;
        }
        int wanted = Math.max(MIN_PER_RELEASE, Math.min(MAX_PER_RELEASE, requested));
        return Math.min(room, wanted);
    }

    /** Deterministic archetype for a slot of one release. */
    public static Archetype archetypeFor(int releaseOrdinal, int slot) {
        if (slot < 0 || slot >= MAX_PER_RELEASE) {
            throw new IllegalArgumentException("swarm slot out of range: " + slot);
        }
        int ordinal = Math.max(0, releaseOrdinal);
        return ARCHETYPES[Math.floorMod(ordinal * 2 + slot * 3, ARCHETYPES.length)];
    }

    /** The complete, ordered pack for one release. */
    public static List<Archetype> composition(int releaseOrdinal, int count) {
        int bounded = Math.max(0, Math.min(MAX_PER_RELEASE, count));
        List<Archetype> pack = new ArrayList<>(bounded);
        for (int slot = 0; slot < bounded; slot++) {
            pack.add(archetypeFor(releaseOrdinal, slot));
        }
        return List.copyOf(pack);
    }

    /**
     * Every release of a full encounter must read as "diverse": at least two
     * distinct archetypes for the smallest pack, and all four across the five
     * releases. The runtime consumes this as a contract test, not a display.
     */
    public static boolean releaseIsDiverse(int releaseOrdinal, int count) {
        return composition(releaseOrdinal, count).stream().distinct().count() >= 2;
    }
}
