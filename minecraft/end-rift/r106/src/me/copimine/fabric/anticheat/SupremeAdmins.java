package me.copimine.fabric.anticheat;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;

/**
 * Immutable Supreme Administrators of CopiMine.
 * Rules enforced across server, ban lists, anti-cheat, launcher, and website:
 *  1. Strictly UNBANNABLE by any command, anti-cheat, GrimAC, or web admin action.
 *  2. Utility mods (Freecam, Litematica, Minimap, etc.) are permitted (server anti-xray still protects ores).
 *  3. Serious cheats (SEVERE_CHEAT + behavioral hacks) are STILL actively caught and KICKED (never banned)
 *     so Supreme Admins can live-test anti-cheat enforcement.
 */
public final class SupremeAdmins {
    public static final Set<String> NAMES_LOWER = Set.of(
        "sudokilldash9",
        "alvarez_227"
    );
    public static final Set<UUID> UUIDS = Set.of(
        UUID.fromString("c88df564-4edb-3c73-89cc-842f480e454d"),
        UUID.fromString("39b7b919-c93e-310f-ae41-177d9536d862")
    );

    private static final Set<String> PROTECTED_IPS = ConcurrentHashMap.newKeySet();

    private SupremeAdmins() {}

    public static boolean isSupremeName(String name) {
        return name != null && NAMES_LOWER.contains(name.trim().toLowerCase(Locale.ROOT));
    }

    public static boolean isSupremeUuid(UUID uuid) {
        return uuid != null && UUIDS.contains(uuid);
    }

    public static boolean isSupreme(NameAndId user) {
        if (user == null) return false;
        return isSupremeUuid(user.id()) || isSupremeName(user.name());
    }

    public static boolean isSupreme(ServerPlayer player) {
        if (player == null) return false;
        return isSupremeUuid(player.getUUID()) || isSupremeName(player.getGameProfile().name());
    }

    public static void recordIp(String ip) {
        if (ip == null || ip.isBlank()) return;
        String clean = normalizeIp(ip);
        if (!clean.isEmpty()) PROTECTED_IPS.add(clean);
    }

    public static boolean isProtectedIp(String ip) {
        if (ip == null || ip.isBlank()) return false;
        return PROTECTED_IPS.contains(normalizeIp(ip));
    }

    private static String normalizeIp(String raw) {
        String s = raw.trim();
        if (s.startsWith("/")) s = s.substring(1);
        int colon = s.lastIndexOf(':');
        if (colon > 0 && s.indexOf(':') == colon) {
            s = s.substring(0, colon);
        }
        return s.toLowerCase(Locale.ROOT);
    }
}
