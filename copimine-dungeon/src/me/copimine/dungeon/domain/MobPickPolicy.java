package me.copimine.dungeon.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Bounded rules for adding a mob to a wave by clicking it in the world.
 *
 * <p>The builder no longer has to type a template id: they point the wand at a
 * live mob and the server resolves which {@link MobTemplate} that entity is.
 * Several templates share one vanilla base type (a zombie can be an elite, an
 * ordinary enemy or the Rift giant), so the resolver returns every candidate and
 * the editor asks the builder to choose instead of guessing.</p>
 *
 * <p>Pure Java, no Bukkit types: the listener passes
 * {@code EntityType.name()} and a count, so this stays unit-testable.</p>
 */
public final class MobPickPolicy {

    /** Same ceiling the {@code wave mob} command enforces. */
    public static final int MAX_COUNT = 200;

    private MobPickPolicy() {
    }

    /**
     * Every template whose base entity type matches, in enum order.
     *
     * @param entityTypeName a Bukkit {@code EntityType} name, optionally namespaced
     */
    public static List<MobTemplate> candidates(String entityTypeName) {
        if (entityTypeName == null || entityTypeName.isBlank()) {
            return List.of();
        }
        String normalized = entityTypeName.trim().toUpperCase(Locale.ROOT);
        int namespace = normalized.indexOf(':');
        if (namespace >= 0) {
            normalized = normalized.substring(namespace + 1);
        }
        List<MobTemplate> matches = new ArrayList<>(4);
        for (MobTemplate template : MobTemplate.values()) {
            if (template.baseType().equals(normalized)) {
                matches.add(template);
            }
        }
        return List.copyOf(matches);
    }

    /** One wand pick never exceeds the wave limit or goes below an empty group. */
    public static int increment(int current) {
        return clamp(current + 1);
    }

    public static int decrement(int current) {
        return clamp(current - 1);
    }

    /** A relative edit from the mob screen ({@code -5 … +5}). */
    public static int adjust(int current, int delta) {
        return clamp(current + delta);
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(MAX_COUNT, value));
    }
}
