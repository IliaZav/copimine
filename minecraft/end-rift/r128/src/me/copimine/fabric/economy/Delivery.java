package me.copimine.fabric.economy;

import java.sql.*;
import java.util.*;
import me.copimine.fabric.artifacts.Artifacts;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * R128 Unified Delivery record supporting:
 *  - NOTE  : AR bank cash notes (`cmv4_ar_notes`)
 *  - AR    : AR artifact purchases (`artifact_pending_deliveries` + `artifact_purchases` + `artifact_item_instances`)
 *  - CM    : CM donation purchases (`donation_item_claims` + `donation_purchases`)
 *  - ADMIN : Web/In-game admin item grants (`cm_admin_item_grants`, delivery_mode = 'LAVKA' or 'AUTO_ON_JOIN')
 */
record Delivery(String kind, String owner, String id, String purchase, String serial, String item, long amount, int qty) {
    Delivery(String owner, String id, String purchase, String serial, String item, long amount) {
        this(amount > 0 ? "NOTE" : "AR", owner, id, purchase, serial, item, amount, 1);
    }

    static void ensureGrantsTable(Connection c) throws SQLException {
        try (var st = c.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS cm_admin_item_grants (
                    grant_id TEXT PRIMARY KEY,
                    player_uuid TEXT NOT NULL,
                    player_name TEXT NOT NULL DEFAULT '',
                    item_id TEXT NOT NULL,
                    qty INTEGER NOT NULL DEFAULT 1,
                    delivery_mode TEXT NOT NULL DEFAULT 'LAVKA',
                    status TEXT NOT NULL DEFAULT 'PENDING',
                    actor TEXT NOT NULL DEFAULT 'admin',
                    reason TEXT NOT NULL DEFAULT '',
                    created_at BIGINT NOT NULL,
                    updated_at BIGINT NOT NULL
                )
            """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_cm_admin_grants_owner ON cm_admin_item_grants(player_uuid, status, delivery_mode)");
        }
    }

    static List<Delivery> queue(Connection c, String owner, boolean lock) throws SQLException {
        return queue(c, owner, lock, "");
    }

    static List<Delivery> queue(Connection c, String owner, boolean lock, String delivery) throws SQLException {
        var rows = new ArrayList<Delivery>();
        boolean any = delivery == null || delivery.isEmpty();

        // 1. AR Cash Notes
        try (var st = c.prepareStatement(
            "SELECT serial,amount FROM cmv4_ar_notes WHERE holder=? AND status='READY'"
                + (any ? "" : " AND serial=?") + " ORDER BY issued_at,serial LIMIT 10" + (lock ? " FOR UPDATE" : ""))) {
            st.setString(1, owner);
            if (!any) st.setString(2, delivery);
            try (var r = st.executeQuery()) {
                while (r.next()) rows.add(new Delivery("NOTE", owner, "", "", r.getString(1), "", r.getLong(2), 1));
            }
        }

        // 2. AR Shop Purchases
        try (var st = c.prepareStatement("""
            SELECT d.delivery_id,d.purchase_id,d.unique_item_id,d.item_id
            FROM artifact_pending_deliveries d
            JOIN artifact_purchases p USING(purchase_id,player_uuid,unique_item_id,item_id)
            JOIN artifact_item_instances i USING(purchase_id,unique_item_id,item_id)
            WHERE d.player_uuid=? AND i.owner_uuid=d.player_uuid AND d.status='PENDING'
              AND p.status='PENDING_DELIVERY' AND i.status='PENDING_DELIVERY'
            """ + (any ? "" : " AND d.delivery_id=?") + " ORDER BY d.created_at,d.delivery_id LIMIT 12"
            + (lock ? " FOR UPDATE OF d,p,i" : ""))) {
            st.setString(1, owner);
            if (!any) st.setString(2, delivery);
            try (var r = st.executeQuery()) {
                while (r.next()) rows.add(new Delivery("AR", owner, r.getString(1), r.getString(2), r.getString(3), r.getString(4), 0, 1));
            }
        }

        // 3. CM (Donation) Shop Purchases — NOW fully claimable in Lavka!
        try (var st = c.prepareStatement(
            "SELECT id, COALESCE(purchase_id,''), item_id, COALESCE(amount,1) "
                + "FROM donation_item_claims WHERE player_uuid=? AND status='UNCLAIMED'"
                + (any ? "" : " AND id=?") + " ORDER BY created_at, id LIMIT 12" + (lock ? " FOR UPDATE" : ""))) {
            st.setString(1, owner);
            if (!any) st.setString(2, delivery);
            try (var r = st.executeQuery()) {
                while (r.next()) {
                    String claimId = r.getString(1);
                    String purId = r.getString(2);
                    String itemId = r.getString(3);
                    int q = Math.max(1, Math.min(64, (int) r.getLong(4)));
                    rows.add(new Delivery("CM", owner, claimId, purId, claimId, itemId, 0, q));
                }
            }
        } catch (SQLException ignored) {
            // Table may be absent in minimal test schemas; skip cleanly
        }

        // 4. Web Admin Grants destined for Lavka
        try {
            ensureGrantsTable(c);
            try (var st = c.prepareStatement(
                "SELECT grant_id, item_id, qty FROM cm_admin_item_grants "
                    + "WHERE player_uuid=? AND status='PENDING' AND delivery_mode='LAVKA'"
                    + (any ? "" : " AND grant_id=?") + " ORDER BY created_at, grant_id LIMIT 12" + (lock ? " FOR UPDATE" : ""))) {
                st.setString(1, owner);
                if (!any) st.setString(2, delivery);
                try (var r = st.executeQuery()) {
                    while (r.next()) {
                        String gid = r.getString(1);
                        String itemId = r.getString(2);
                        int q = Math.max(1, Math.min(64, r.getInt(3)));
                        rows.add(new Delivery("ADMIN", owner, gid, gid, gid, itemId, 0, q));
                    }
                }
            }
        } catch (SQLException ignored) {}

        rows.sort(Comparator.comparing(d -> !d.supported()));
        return rows;
    }

    static List<Delivery> autoJoinQueue(Connection c, String owner, boolean lock) throws SQLException {
        var rows = new ArrayList<Delivery>();
        ensureGrantsTable(c);
        try (var st = c.prepareStatement(
            "SELECT grant_id, item_id, qty FROM cm_admin_item_grants "
                + "WHERE player_uuid=? AND status='PENDING' AND delivery_mode='AUTO_ON_JOIN' "
                + "ORDER BY created_at, grant_id LIMIT 8" + (lock ? " FOR UPDATE" : ""))) {
            st.setString(1, owner);
            try (var r = st.executeQuery()) {
                while (r.next()) {
                    String gid = r.getString(1);
                    String itemId = r.getString(2);
                    int q = Math.max(1, Math.min(64, r.getInt(3)));
                    rows.add(new Delivery("ADMIN", owner, gid, gid, gid, itemId, 0, q));
                }
            }
        }
        return rows;
    }

    static List<Delivery> cash(Connection c, String owner, String serial) throws SQLException {
        boolean next = serial == null || serial.isEmpty();
        try (var st = c.prepareStatement("SELECT serial,amount FROM cmv4_ar_notes WHERE holder=? AND status='READY'"
            + (next ? "" : " AND serial=?") + " ORDER BY issued_at,serial LIMIT 1 FOR UPDATE")) {
            st.setString(1, owner);
            if (!next) st.setString(2, serial);
            try (var r = st.executeQuery()) {
                return r.next() ? List.of(new Delivery("NOTE", owner, "", "", r.getString(1), "", r.getLong(2), 1)) : List.of();
            }
        }
    }

    String receipt() { return "NOTE".equals(kind) ? serial : id; }

    static Optional<String> completed(Connection c, String owner, String delivery) throws SQLException {
        if (delivery == null || delivery.isEmpty()) return Optional.empty();
        try (var st = c.prepareStatement("SELECT item_id FROM artifact_pending_deliveries "
            + "WHERE delivery_id=? AND player_uuid=? AND status='DELIVERED'")) {
            st.setString(1, delivery); st.setString(2, owner);
            try (var rs = st.executeQuery()) { if (rs.next()) return Optional.of(rs.getString(1)); }
        }
        try (var st = c.prepareStatement("SELECT item_id FROM donation_item_claims "
            + "WHERE id=? AND player_uuid=? AND status='CLAIMED'")) {
            st.setString(1, delivery); st.setString(2, owner);
            try (var rs = st.executeQuery()) { if (rs.next()) return Optional.of(rs.getString(1)); }
        } catch (SQLException ignored) {}
        try (var st = c.prepareStatement("SELECT item_id FROM cm_admin_item_grants "
            + "WHERE grant_id=? AND player_uuid=? AND status='DELIVERED'")) {
            st.setString(1, delivery); st.setString(2, owner);
            try (var rs = st.executeQuery()) { if (rs.next()) return Optional.of(rs.getString(1)); }
        } catch (SQLException ignored) {}
        return Optional.empty();
    }

    static ItemStack resolveItemStack(String itemId, int qty) {
        if (itemId == null || itemId.isBlank()) return ItemStack.EMPTY;
        String clean = itemId.trim().toLowerCase(Locale.ROOT);
        int safeQty = Math.max(1, Math.min(64, qty));

        // 1. Registered CopiMine custom artifact
        var art = Artifacts.ITEMS.get(clean);
        if (art != null) {
            return new ItemStack(art, Math.min(safeQty, art.getDefaultMaxStackSize()));
        }
        // Strip optional prefix copimine:artifact_
        if (clean.startsWith("copimine:artifact_")) {
            var a2 = Artifacts.ITEMS.get(clean.substring("copimine:artifact_".length()));
            if (a2 != null) return new ItemStack(a2, Math.min(safeQty, a2.getDefaultMaxStackSize()));
        }
        // 2. Direct registry lookup (copimine:<id>, copimine:artifact_<id>, minecraft:<id>)
        List<Identifier> candidates = new ArrayList<>(3);
        if (clean.contains(":")) {
            Identifier id = Identifier.tryParse(clean);
            if (id != null) candidates.add(id);
        } else {
            candidates.add(Identifier.fromNamespaceAndPath("copimine", "artifact_" + clean));
            candidates.add(Identifier.fromNamespaceAndPath("copimine", clean));
            candidates.add(Identifier.fromNamespaceAndPath("minecraft", clean));
        }
        for (Identifier cand : candidates) {
            if (BuiltInRegistries.ITEM.containsKey(cand)) {
                Item it = BuiltInRegistries.ITEM.getValue(cand);
                if (it != null && it != Items.AIR) {
                    return new ItemStack(it, Math.min(safeQty, it.getDefaultMaxStackSize()));
                }
            }
        }
        return ItemStack.EMPTY;
    }

    boolean writtenTo(java.nio.file.Path file) throws java.io.IOException {
        var data = net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.create(33_554_432L));
        return inventoryContains(data);
    }

    boolean inventoryContains(net.minecraft.nbt.CompoundTag data) {
        for (var stack : data.getListOrEmpty("Inventory").compoundStream().toList()) {
            var tag = stack.getCompoundOrEmpty("components").getCompoundOrEmpty("minecraft:custom_data");
            if ("NOTE".equals(kind)) {
                if (serial.equals(tag.getStringOr("serial", ""))) return true;
            } else if ("CM".equals(kind)) {
                if (id.equals(tag.getStringOr("donation_claim_id", ""))) return true;
            } else if ("ADMIN".equals(kind)) {
                if (id.equals(tag.getStringOr("admin_grant_id", ""))) return true;
            } else {
                if (serial.equals(tag.getStringOr("unique_item_id", ""))
                    && purchase.equals(tag.getStringOr("purchase_id", ""))) return true;
            }
        }
        return false;
    }

    boolean supported() {
        if ("NOTE".equals(kind)) return true;
        if ("ADMIN".equals(kind)) return !resolveItemStack(item, qty).isEmpty();
        return Artifacts.ITEMS.containsKey(item) || !resolveItemStack(item, qty).isEmpty();
    }

    String label() {
        if ("NOTE".equals(kind)) return "Купюра • " + amount + " AR";
        String baseName;
        var art = Artifacts.ITEMS.get(item);
        if (art != null) baseName = art.label();
        else {
            ItemStack st = resolveItemStack(item, qty);
            baseName = st.isEmpty() ? ("Нужна сверка • " + item) : st.getHoverName().getString();
        }
        String suffix = qty > 1 ? " ×" + qty : "";
        return switch (kind) {
            case "CM" -> "[CM] " + baseName + suffix;
            case "ADMIN" -> "[Выдача] " + baseName + suffix;
            default -> baseName + suffix;
        };
    }

    ItemStack stack() {
        if ("NOTE".equals(kind)) return ArNote.create(serial, amount);
        var stack = resolveItemStack(item, qty);
        if (stack.isEmpty()) throw new IllegalStateException("Unsupported item: " + item);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> {
            if ("CM".equals(kind)) {
                t.putString("donation_claim_id", id);
                if (!purchase.isEmpty()) t.putString("purchase_id", purchase);
                t.putString("owner_uuid", owner);
            } else if ("ADMIN".equals(kind)) {
                t.putString("admin_grant_id", id);
                t.putString("owner_uuid", owner);
            } else {
                t.putString("unique_item_id", serial);
                t.putString("purchase_id", purchase);
            }
        });
        return stack;
    }

    private static void one(Connection c, String sql, Object... values) throws SQLException {
        try (var st = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) st.setObject(i + 1, values[i]);
            if (st.executeUpdate() != 1) throw new SQLException("Delivery changed");
        }
    }

    void reserve(Connection c) throws SQLException {
        long now = System.currentTimeMillis();
        switch (kind) {
            case "NOTE" -> one(c, "UPDATE cmv4_ar_notes SET status='PRINTED' WHERE serial=? AND holder=? AND status='READY'", serial, owner);
            case "CM" -> {
                one(c, "UPDATE donation_item_claims SET status='CLAIMING', updated_at=? WHERE id=? AND player_uuid=? AND status='UNCLAIMED'", now, id, owner);
            }
            case "ADMIN" -> {
                one(c, "UPDATE cm_admin_item_grants SET status='DELIVERING', updated_at=? WHERE grant_id=? AND player_uuid=? AND status='PENDING'", now, id, owner);
            }
            default -> changeAr(c, "PENDING", "PENDING_DELIVERY", "DELIVERING", "DELIVERING");
        }
    }

    void finish(Connection c, boolean delivered) throws SQLException {
        long now = System.currentTimeMillis();
        switch (kind) {
            case "NOTE" -> {
                if (!delivered)
                    one(c, "UPDATE cmv4_ar_notes SET status='READY' WHERE serial=? AND holder=? AND status='PRINTED'", serial, owner);
            }
            case "CM" -> {
                if (delivered) {
                    one(c, "UPDATE donation_item_claims SET status='CLAIMED', claimed_at=?, updated_at=? WHERE id=? AND player_uuid=? AND status='CLAIMING'", now, now, id, owner);
                    if (!purchase.isEmpty()) {
                        try (var st = c.prepareStatement("UPDATE donation_purchases SET status='CLAIMED', updated_at=? WHERE id=? AND player_uuid=?")) {
                            st.setLong(1, now); st.setString(2, purchase); st.setString(3, owner);
                            st.executeUpdate();
                        }
                    }
                } else {
                    one(c, "UPDATE donation_item_claims SET status='UNCLAIMED', updated_at=? WHERE id=? AND player_uuid=? AND status='CLAIMING'", now, id, owner);
                }
            }
            case "ADMIN" -> {
                one(c, "UPDATE cm_admin_item_grants SET status=?, updated_at=? WHERE grant_id=? AND player_uuid=? AND status='DELIVERING'",
                    delivered ? "DELIVERED" : "PENDING", now, id, owner);
            }
            default -> changeAr(c, "DELIVERING", "DELIVERING", delivered ? "DELIVERED" : "PENDING", delivered ? "DELIVERED" : "PENDING_DELIVERY");
        }
    }

    private void changeAr(Connection c, String old, String prev, String status, String next) throws SQLException {
        long now = System.currentTimeMillis();
        one(c, "UPDATE artifact_pending_deliveries SET status=?,updated_at=? WHERE delivery_id=? AND player_uuid=? AND status=?", status, now, id, owner, old);
        one(c, "UPDATE artifact_purchases SET status=?,updated_at=?,delivery_mode=? WHERE purchase_id=? AND player_uuid=? AND status=?", next, now, next.equals("DELIVERED") ? "INVENTORY" : "PENDING", purchase, owner, prev);
        one(c, "UPDATE artifact_item_instances SET status=?,updated_at=? WHERE unique_item_id=? AND owner_uuid=? AND status=?", "DELIVERED".equals(next) ? "ACTIVE" : next, now, serial, owner, prev);
    }
}
