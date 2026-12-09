package me.copimine.dungeon.editor;

/**
 * Which dungeon object the builder wand is currently editing (owner rework).
 *
 * <p>The legacy grammar made every action a separate subcommand with its own
 * identifiers ({@code gate add gate_ab12cd34}, {@code spawn zone spawn_9f3e…}),
 * which forced builders to copy names out of chat. The rework gives each session
 * an explicit <em>target</em>: the wand points at one object at a time, and the
 * menus/hotkeys act on it. This is a pure value type so it can be unit-tested and
 * shown in the action bar without touching Bukkit.</p>
 */
public record EditorTarget(Kind kind, String id) {

    public enum Kind {
        ROOM("комната", "room"),
        GATE("шлюз", "gate"),
        SECRET("секрет", "secret"),
        SPAWN("спавн", "spawn");

        private final String label;
        private final String token;

        Kind(String label, String token) {
            this.label = label;
            this.token = token;
        }

        public String label() {
            return label;
        }

        public String token() {
            return token;
        }
    }

    public EditorTarget {
        if (kind == null) {
            throw new IllegalArgumentException("kind");
        }
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id");
        }
    }

    public static EditorTarget room(String id) {
        return new EditorTarget(Kind.ROOM, id);
    }

    public static EditorTarget gate(String id) {
        return new EditorTarget(Kind.GATE, id);
    }

    public static EditorTarget secret(String id) {
        return new EditorTarget(Kind.SECRET, id);
    }

    public static EditorTarget spawn(String id) {
        return new EditorTarget(Kind.SPAWN, id);
    }

    /** Human-readable form for the action bar: {@code шлюз gate_ab12cd34}. */
    public String describe() {
        return kind.label() + " " + id;
    }
}
