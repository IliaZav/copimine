package me.copimine.endevent.runtime;

import me.copimine.endevent.domain.BossAnimationId;
import java.util.EnumMap;
import java.util.UUID;
import java.util.function.Predicate;

/** Tick-domain owner of the Last Seal reveal, scene milestones and one heavy slot. */
public final class MobileLastSeal {
    public static final String STATE_KEY = "mobile-last-seal-v2";
    public static final int REVEAL_TICKS = 240;
    public static final int REVEAL_DEADLINE = 320;
    public static final int HEAVY_SPACING = 60;

    public enum Stage { REVEAL, MOBILE_COMBAT, OUTCOME, RESTORE }
    public enum Heavy {
        SWEEP(320), GRAB(600), ERUPTION(360), SCATTER(360), RINGS(900), BEAM(2400);

        final int cooldown;
        Heavy(int cooldown) { this.cooldown = cooldown; }
    }

    private final long generation;
    private final UUID boss;
    private final long started;
    private final EnumMap<Heavy, Long> ready = new EnumMap<>(Heavy.class);
    private Stage stage = Stage.REVEAL;
    private long nextHeavyAt;
    private Heavy active;
    private int cursor;
    private int accepted;
    private boolean resumeRotation;
    private int milestone;
    private long resumeHeavyDelay;
    private long[] resumeCooldowns;

    public MobileLastSeal(long generation, UUID boss, long tick) {
        this.generation = generation;
        this.boss = boss;
        started = tick;
    }

    public boolean owns(long generation, UUID boss) {
        return this.generation == generation && this.boss.equals(boss);
    }
    public UUID boss() { return boss; }
    public Stage stage() { return stage; }
    public long age(long tick) { return Math.max(0, tick - started); }
    public BossAnimationId revealPose(long tick) {
        long elapsed = age(tick);
        if (elapsed < 25) return BossAnimationId.PHASE_TRANSITION;
        if (elapsed < 60) return BossAnimationId.CAST_CHARGE;
        if (elapsed < 95) return BossAnimationId.GROUND_SLAM;
        if (elapsed < 150) return BossAnimationId.SUMMON_CHANNEL;
        if (elapsed < 175) return BossAnimationId.CAST_RELEASE;
        if (elapsed < 230) return BossAnimationId.LAST_STAND_INTRO;
        return BossAnimationId.IDLE_BREATH;
    }

    public int milestone() { return milestone; }
    public Heavy active() { return active; }

    public boolean open(boolean terrainOpen, long tick) {
        if (stage != Stage.REVEAL || !terrainOpen || age(tick) < REVEAL_TICKS) return false;
        stage = Stage.MOBILE_COMBAT;
        nextHeavyAt = tick + Math.max(20, resumeHeavyDelay);
        if (resumeCooldowns != null) {
            for (Heavy family : Heavy.values()) {
                ready.put(family, tick + resumeCooldowns[family.ordinal()]);
            }
            resumeCooldowns = null;
        }
        return true;
    }

    public Integer nextMilestone(double health, double maximum) {
        if (stage != Stage.MOBILE_COMBAT || milestone >= 2 || maximum <= 0
                || health > maximum * (milestone == 0 ? .20D : .10D)) return null;
        return ++milestone;
    }

    public void rollbackMilestone() { milestone = Math.max(0, milestone - 1); }
    public void outcome() { stage = Stage.OUTCOME; }
    public void restore() { stage = Stage.RESTORE; }

    public boolean tryHeavy(long tick, Predicate<Heavy> start) {
        return tryHeavy(tick, () -> null, start);
    }

    /** One formation response may interrupt the rotation. The displaced slot goes first next time. */
    public boolean tryHeavy(long tick, java.util.function.Supplier<Heavy> formation, Predicate<Heavy> start) {
        if (stage != Stage.MOBILE_COMBAT || active != null || tick < nextHeavyAt) return false;
        Heavy[] families = Heavy.values();
        Heavy response = accepted >= 2 && !resumeRotation ? formation.get() : null;
        if (response != null && response.ordinal() != cursor && tick >= ready.getOrDefault(response, 0L)) {
            if (start.test(response)) {
                active = response;
                resumeRotation = true;
                return true;
            }
            ready.put(response, tick + 20);
        }
        for (int offset = 0; offset < families.length; offset++) {
            int index = (cursor + offset) % families.length;
            Heavy family = families[index];
            if (tick < ready.getOrDefault(family, 0L)) continue;
            if (start.test(family)) {
                active = family;
                accepted++;
                resumeRotation = false;
                cursor = (index + 1) % families.length;
                return true;
            }
            ready.put(family, tick + 20);
        }
        nextHeavyAt = tick + 10;
        return false;
    }

    public void finishHeavy(long tick) {
        if (active == null) return;
        ready.put(active, tick + (active == Heavy.BEAM ? 0 : active.cooldown));
        active = null;
        nextHeavyAt = tick + HEAVY_SPACING;
    }

    public String checkpoint(long tick) {
        var entry = new StringBuilder().append(generation).append('|').append(boss).append('|')
                .append(stage).append('|').append(milestone).append('|').append(cursor).append('|')
                .append(resumeCooldowns != null ? resumeHeavyDelay
                        : active == null ? Math.max(0, nextHeavyAt - tick) : HEAVY_SPACING);
        for (Heavy family : Heavy.values()) {
            long remaining = resumeCooldowns != null ? resumeCooldowns[family.ordinal()]
                    : family == active && family != Heavy.BEAM ? family.cooldown
                    : Math.max(0, ready.getOrDefault(family, 0L) - tick);
            entry.append('|').append(remaining);
        }
        return entry.toString();
    }

    /**
     * Resume through revalidated terrain admission. Committed casts are
     * retired; only their remaining cooldown, rotation, and scene receipts
     * survive. The new simulation never consumes the stopped server's clock.
     */
    public static MobileLastSeal resume(String encoded, long expectedGeneration, long tick) {
        if (encoded == null || encoded.length() > 200) throw new IllegalArgumentException("Invalid Last Seal checkpoint");
        String[] parts = encoded.split("\\|", -1);
        Heavy[] families = Heavy.values();
        if (parts.length != 6 + families.length || Long.parseLong(parts[0]) != expectedGeneration) {
            throw new IllegalArgumentException("Last Seal checkpoint owner mismatch");
        }
        Stage stage = Stage.valueOf(parts[2]);
        if (stage != Stage.REVEAL && stage != Stage.MOBILE_COMBAT) {
            throw new IllegalArgumentException("Last Seal checkpoint is terminal");
        }
        var state = new MobileLastSeal(expectedGeneration, UUID.fromString(parts[1]), tick);
        state.milestone = (int) bounded(parts[3], 2);
        state.cursor = (int) bounded(parts[4], families.length - 1);
        state.resumeHeavyDelay = bounded(parts[5], HEAVY_SPACING);
        state.resumeCooldowns = new long[families.length];
        for (Heavy family : families) {
            state.resumeCooldowns[family.ordinal()] = bounded(parts[6 + family.ordinal()], family.cooldown);
        }
        return state;
    }

    private static long bounded(String encoded, long maximum) {
        long value = Long.parseLong(encoded);
        if (value < 0L || value > maximum) throw new IllegalArgumentException("Last Seal checkpoint timer outside bounds");
        return value;
    }

}
