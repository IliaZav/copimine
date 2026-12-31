package me.copimine.fabric.economy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.*;
import java.util.regex.Pattern;
import me.copimine.fabric.artifacts.Artifacts;

/**
 * R128 Unified AR + CM Catalog loader.
 *  - AR catalog: live PostgreSQL `artifact_items_catalog` (authoritative prices & limits)
 *  - CM catalog: live `items.yml` (`donation-catalog.items`) synced with website & cached by mtime.
 */
final class ShopModule {
    private static final Pattern COLOR_RE = Pattern.compile("(?i)[&§][0-9a-fk-or]");
    private static volatile long cmCachedMtime = -1L;
    private static volatile List<CmItem> cmCache = List.of();

    record CmItem(String id, String name, long price, boolean enabled) {}

    private ShopModule() {}

    static List<Map<String, Object>> catalogJson() throws SQLException {
        var rows = new ArrayList<Map<String, Object>>();
        try (var c = EconomyModule.INSTANCE.open(); var st = c.prepareStatement(
            "SELECT item_id,display_name,price_ar FROM artifact_items_catalog "
                + "WHERE enabled IS TRUE AND price_ar > 0 ORDER BY display_name,item_id LIMIT 200");
             var rs = st.executeQuery()) {
            while (rs.next()) {
                String id = rs.getString(1);
                String name = cleanName(rs.getString(2), id);
                rows.add(Map.of("id", id, "name", name, "price", rs.getLong(3), "currency", "AR"));
            }
        }
        for (CmItem cm : cmCatalog()) {
            if (cm.enabled() && cm.price() > 0) {
                rows.add(Map.of("id", cm.id(), "name", cm.name(), "price", cm.price(), "currency", "CM"));
            }
        }
        return rows;
    }

    static List<CmItem> cmCatalog() {
        Path file = resolveItemsYml();
        if (file == null || !Files.isRegularFile(file)) {
            return fallbackCmCatalog();
        }
        try {
            long mtime = Files.getLastModifiedTime(file).toMillis();
            if (mtime == cmCachedMtime && !cmCache.isEmpty()) return cmCache;
            List<CmItem> parsed = parseDonationItemsYml(Files.readAllLines(file, StandardCharsets.UTF_8));
            cmCache = List.copyOf(parsed);
            cmCachedMtime = mtime;
            return cmCache;
        } catch (Exception ignored) {
            return cmCache.isEmpty() ? fallbackCmCatalog() : cmCache;
        }
    }

    static Optional<CmItem> findCmItem(String itemId) {
        if (itemId == null || itemId.isBlank()) return Optional.empty();
        for (CmItem cm : cmCatalog()) {
            if (cm.id().equals(itemId) && cm.enabled() && cm.price() > 0) return Optional.of(cm);
        }
        return Optional.empty();
    }

    private static Path resolveItemsYml() {
        String env = System.getenv("COPIMINE_ITEMS_YML");
        if (env != null && !env.isBlank()) {
            Path p = Path.of(env.trim());
            if (Files.isRegularFile(p)) return p;
        }
        String gameRoot = System.getenv("COPIMINE_GAME_ROOT");
        if (gameRoot != null && !gameRoot.isBlank()) {
            Path p = Path.of(gameRoot.trim(), "copimine-artifacts", "items.yml");
            if (Files.isRegularFile(p)) return p;
        }
        for (String candidate : List.of(
            "/opt/copimine-game/copimine-artifacts/items.yml",
            "copimine-artifacts/items.yml",
            "config/copimine/items.yml"
        )) {
            Path p = Path.of(candidate);
            if (Files.isRegularFile(p)) return p;
        }
        return null;
    }

    /** Zero-dependency parser for the `donation-catalog.items` block in `items.yml`. */
    static List<CmItem> parseDonationItemsYml(List<String> lines) {
        List<CmItem> out = new ArrayList<>();
        boolean inDonation = false;
        boolean inItems = false;
        String curId = null;
        String curName = null;
        long curPrice = 0L;
        boolean curEnabled = true;

        for (String raw : lines) {
            String trimmed = raw.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            int indent = 0;
            while (indent < raw.length() && raw.charAt(indent) == ' ') indent++;

            if (indent == 0) {
                if (inDonation && curId != null) {
                    out.add(new CmItem(curId, cleanName(curName, curId), curPrice, curEnabled));
                    curId = null;
                }
                inDonation = trimmed.startsWith("donation-catalog:");
                inItems = false;
                continue;
            }
            if (!inDonation) continue;
            if (indent == 2 && trimmed.startsWith("items:")) {
                inItems = true;
                continue;
            }
            if (!inItems) continue;

            if (trimmed.startsWith("- item-id:") || trimmed.startsWith("- id:")) {
                if (curId != null) {
                    out.add(new CmItem(curId, cleanName(curName, curId), curPrice, curEnabled));
                }
                curId = unquote(trimmed.substring(trimmed.indexOf(':') + 1));
                curName = curId;
                curPrice = 0L;
                curEnabled = true;
            } else if (curId != null) {
                if (trimmed.startsWith("display-name:") || trimmed.startsWith("name:")) {
                    curName = unquote(trimmed.substring(trimmed.indexOf(':') + 1));
                } else if (trimmed.startsWith("price-donation:")) {
                    try {
                        curPrice = Long.parseLong(unquote(trimmed.substring(trimmed.indexOf(':') + 1)));
                    } catch (NumberFormatException ignored) {}
                } else if (trimmed.startsWith("enabled:")) {
                    curEnabled = !"false".equalsIgnoreCase(unquote(trimmed.substring(trimmed.indexOf(':') + 1)));
                }
            }
        }
        if (inDonation && curId != null) {
            out.add(new CmItem(curId, cleanName(curName, curId), curPrice, curEnabled));
        }
        return out;
    }

    private static List<CmItem> fallbackCmCatalog() {
        // Fallback only if items.yml is unreadable on a local test instance
        List<CmItem> list = new ArrayList<>();
        Map<String, Long> defaults = Map.ofEntries(
            Map.entry("batin_remen_sudnogo_dnya", 500L),
            Map.entry("nu_ty_i_nakopal_blyat_pickaxe", 400L),
            Map.entry("kosa_nalogovoy_inspekcii", 200L),
            Map.entry("kaska_prorab_huev", 50L),
            Map.entry("mne_pohuy_ya_v_tanke_vest", 150L),
            Map.entry("pohuy_na_debaffy_amulet", 150L),
            Map.entry("vremya_platit_nalogi_clock", 300L),
            Map.entry("berserker_heart", 200L),
            Map.entry("zhilorez_pickaxe", 250L),
            Map.entry("donation_night_cloak", 150L)
        );
        for (var e : defaults.entrySet()) {
            var art = Artifacts.ITEMS.get(e.getKey());
            if (art != null) list.add(new CmItem(e.getKey(), art.label(), e.getValue(), true));
        }
        return list;
    }

    private static String unquote(String v) {
        String s = v == null ? "" : v.trim();
        if (s.length() >= 2 && ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'")))) {
            s = s.substring(1, s.length() - 1).replace("\\\"", "\"");
        }
        return s.trim();
    }

    private static String cleanName(String raw, String fallback) {
        String s = raw == null ? "" : COLOR_RE.matcher(raw).replaceAll("").trim();
        return s.isEmpty() ? fallback : s;
    }

    static List<Map<String, Object>> claimsJson(UUID uuid) throws SQLException {
        var rows = new ArrayList<Map<String, Object>>();
        try (var c = EconomyModule.INSTANCE.open()) {
            try (var st = c.prepareStatement(
                "SELECT delivery_id,item_id,status,created_at FROM artifact_pending_deliveries "
                    + "WHERE player_uuid=? AND status IN ('PENDING','DELIVERING','DELIVERED','DELIVERY_REVIEW') "
                    + "ORDER BY created_at DESC,delivery_id LIMIT 150")) {
                st.setString(1, uuid.toString());
                try (var rs = st.executeQuery()) {
                    while (rs.next()) rows.add(Map.of("deliveryId", rs.getString(1), "itemId", rs.getString(2),
                        "status", rs.getString(3), "currency", "AR", "createdAt", rs.getLong(4)));
                }
            }
            try (var st = c.prepareStatement(
                "SELECT id,item_id,status,created_at FROM donation_item_claims "
                    + "WHERE player_uuid=? ORDER BY created_at DESC,id LIMIT 100")) {
                st.setString(1, uuid.toString());
                try (var rs = st.executeQuery()) {
                    while (rs.next()) rows.add(Map.of("deliveryId", rs.getString(1), "itemId", rs.getString(2),
                        "status", rs.getString(3), "currency", "CM", "createdAt", rs.getLong(4)));
                }
            } catch (SQLException ignored) {}
        }
        return rows;
    }
}
