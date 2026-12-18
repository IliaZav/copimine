package me.copimine.fabric.economy;

import java.sql.SQLException;
import java.util.*;
import me.copimine.fabric.skins.SiteSkinPayload;

/** Read the narrow cosmetic snapshot from the same authoritative PostgreSQL. */
public final class SiteSkinRows {
    private SiteSkinRows() {}
    public static Map<UUID, SiteSkinPayload> load(List<UUID> identities) throws SQLException {
        if (identities.isEmpty()) return Map.of();
        if (identities.size() > 200 || !EconomyModule.ready()) throw new SQLException("Skin storage not ready");
        var skins = new LinkedHashMap<UUID, SiteSkinPayload>();
        String placeholders = String.join(",", Collections.nCopies(identities.size(), "?"));
        String sql = "SELECT player_uuid,texture,slim FROM cm_site_skins WHERE player_uuid IN (" + placeholders + ")";
        try (var conn = EconomyModule.INSTANCE.open(); var st = conn.prepareStatement(sql)) {
            st.setQueryTimeout(3);
            int i = 1;
            for (var id : identities) st.setString(i++, id.toString());
            try (var rows = st.executeQuery()) {
                while (rows.next()) {
                    byte[] image = SiteSkinPayload.storedPng(rows.getString(2));
                    if (image == null) continue;
                    UUID id = UUID.fromString(rows.getString(1));
                    skins.put(id, new SiteSkinPayload(id, rows.getBoolean(3), image));
                }
            }
        }
        return Map.copyOf(skins);
    }
}
