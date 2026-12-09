package me.copimine.dungeon.editor;

import me.copimine.dungeon.domain.Cuboid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * In-memory "zone inventory": the wand picks a volume (pos1/pos2) and stores it
 * as a named zone that can later be linked to a room, gate, secret or spawn.
 *
 * <p>The legacy flow only accepted a selection as a command argument, so a builder
 * could never look over what had been marked or fix a name. This catalog keeps
 * every zone with its owning object, world and volume, and answers "which zone is
 * under this block" for the wand. It is pure Java, no Bukkit types.</p>
 */
public final class ZoneInventory {

    /** One saved volume; {@code owner} is filled once the zone becomes an object. */
    public record Zone(String id, String label, String world, Cuboid bounds, EditorTarget owner) {

        public Zone {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("id");
            if (label == null || label.isBlank()) label = id;
            if (world == null || world.isBlank()) throw new IllegalArgumentException("world");
            if (bounds == null) throw new IllegalArgumentException("bounds");
        }

        public boolean contains(int x, int y, int z) {
            return bounds.contains(x, y, z);
        }

        public Zone withOwner(EditorTarget value) {
            return new Zone(id, label, world, bounds, value);
        }

        public Zone withBounds(Cuboid value) {
            return new Zone(id, label, world, value, owner);
        }

        public Zone withLabel(String value) {
            return new Zone(id, value, world, bounds, owner);
        }
    }

    private static final int MAX_ZONES = 512;
    private final List<Zone> zones = new ArrayList<>();
    private int sequence;

    /** Creates a zone from a fresh selection; ids are short and readable. */
    public Zone add(String label, String world, Cuboid bounds) {
        if (zones.size() >= MAX_ZONES) {
            throw new IllegalStateException("Лимит зон — " + MAX_ZONES + ". Удалите неиспользуемые.");
        }
        String base = slug(label);
        String id = base;
        while (find(id).isPresent()) {
            id = base + "_" + (++sequence);
        }
        Zone zone = new Zone(id, label == null || label.isBlank() ? id : label.trim(), world, bounds, null);
        zones.add(zone);
        return zone;
    }

    public Optional<Zone> find(String id) {
        if (id == null) return Optional.empty();
        String key = id.toLowerCase(Locale.ROOT);
        return zones.stream().filter(zone -> zone.id().equalsIgnoreCase(key)).findFirst();
    }

    /** Store a label / bounds change and keep the list order stable. */
    public Optional<Zone> update(String id, Cuboid bounds, String label) {
        for (int i = 0; i < zones.size(); i++) {
            Zone zone = zones.get(i);
            if (!zone.id().equalsIgnoreCase(id)) continue;
            Zone updated = zone;
            if (bounds != null) updated = updated.withBounds(bounds);
            if (label != null && !label.isBlank()) updated = updated.withLabel(label);
            zones.set(i, updated);
            return Optional.of(updated);
        }
        return Optional.empty();
    }

    public boolean link(String id, EditorTarget owner) {
        for (int i = 0; i < zones.size(); i++) {
            Zone zone = zones.get(i);
            if (!zone.id().equalsIgnoreCase(id)) continue;
            zones.set(i, zone.withOwner(owner));
            return true;
        }
        return false;
    }

    public boolean remove(String id) {
        return zones.removeIf(zone -> zone.id().equalsIgnoreCase(id));
    }

    public List<Zone> zones() {
        return List.copyOf(zones);
    }

    public List<Zone> inWorld(String world) {
        return zones.stream().filter(zone -> world == null || zone.world().equals(world))
                .sorted(Comparator.comparing(Zone::id)).toList();
    }

    public List<Zone> ownedBy(String ownerId) {
        return zones.stream().filter(zone -> zone.owner() != null && zone.owner().id().equalsIgnoreCase(ownerId))
                .toList();
    }

    /** Smallest saved zone that contains the block, which is the natural wand pick. */
    public Optional<Zone> pick(String world, int x, int y, int z) {
        return zones.stream()
                .filter(zone -> world == null || zone.world().equals(world))
                .filter(zone -> zone.contains(x, y, z))
                .min(Comparator.comparingLong(zone -> volume(zone.bounds())));
    }

    public List<Zone> search(Predicate<Zone> filter) {
        return zones.stream().filter(filter).toList();
    }

    public int size() {
        return zones.size();
    }

    public void clear() {
        zones.clear();
        sequence = 0;
    }

    /** Copy of another builder's inventory, used when a session is restored. */
    public void replaceAll(List<Zone> source) {
        zones.clear();
        zones.addAll(source);
    }

    private static long volume(Cuboid bounds) {
        return (long) bounds.sizeX() * bounds.sizeY() * bounds.sizeZ();
    }

    /** Rule: zone ids are latin lowercase, digits and underscores; Cyrillic is transliterated. */
    public static String slug(String label) {
        String source = label == null ? "" : label.trim().toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder();
        boolean lastWasSeparator = false;
        for (char raw : source.toCharArray()) {
            char symbol = transliterate(raw);
            if (symbol >= 'a' && symbol <= 'z' || symbol >= '0' && symbol <= '9') {
                out.append(symbol);
                lastWasSeparator = false;
            } else if (!lastWasSeparator && out.length() > 0) {
                out.append('_');
                lastWasSeparator = true;
            }
        }
        String slug = out.toString().replaceAll("_+$", "");
        return slug.isEmpty() ? "zone" : slug;
    }

    private static char transliterate(char value) {
        return switch (value) {
            case 'а' -> 'a';
            case 'б' -> 'b';
            case 'в' -> 'v';
            case 'г' -> 'g';
            case 'д' -> 'd';
            case 'е', 'ё' -> 'e';
            case 'ж' -> 'z';
            case 'з' -> 'z';
            case 'и' -> 'i';
            case 'й' -> 'i';
            case 'к' -> 'k';
            case 'л' -> 'l';
            case 'м' -> 'm';
            case 'н' -> 'n';
            case 'о' -> 'o';
            case 'п' -> 'p';
            case 'р' -> 'r';
            case 'с' -> 's';
            case 'т' -> 't';
            case 'у' -> 'u';
            case 'ф' -> 'f';
            case 'х' -> 'h';
            case 'ц' -> 'c';
            case 'ч' -> 'c';
            case 'ш' -> 's';
            case 'щ' -> 's';
            case 'ъ', 'ь' -> ' ';
            case 'ы' -> 'y';
            case 'э' -> 'e';
            case 'ю' -> 'u';
            case 'я' -> 'a';
            default -> value;
        };
    }

    /** Stable identity for a session-owned inventory (sessions are per player). */
    public static ZoneInventory forPlayer(UUID playerId) {
        return new ZoneInventory();
    }
}
