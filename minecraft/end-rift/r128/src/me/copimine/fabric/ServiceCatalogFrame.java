package me.copimine.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** R128 S2C catalog for Lavka: carries both AR and CM entries plus live balances and pending pickup count. */
public record ServiceCatalogFrame(
    List<Entry> entries,
    long arBalance,
    long cmBalance,
    int pendingCount
) implements CustomPacketPayload {
    public static final Type<ServiceCatalogFrame> ID =
        new Type<>(Identifier.fromNamespaceAndPath("copimine", "service_catalog_v1"));
    public static final int MAX_ENTRIES = 240;

    public record Entry(String id, String label, long price, String currency) {
        public Entry(String id, String label, long price) {
            this(id, label, price, "AR");
        }
        public Entry {
            if (!ServiceCatalogRules.itemId(id) || price < 0)
                throw new IllegalArgumentException("Invalid catalogue row");
            label = ServiceCatalogRules.plainLabel(label, 160);
            if (label.isEmpty()) label = id;
            currency = "CM".equalsIgnoreCase(currency) ? "CM" : "AR";
        }
    }

    public ServiceCatalogFrame(List<Entry> entries) {
        this(entries, 0L, 0L, 0);
    }

    public ServiceCatalogFrame {
        entries = List.copyOf(entries);
        if (entries.size() > MAX_ENTRIES) throw new IllegalArgumentException("Too many catalogue entries");
        arBalance = Math.max(0L, arBalance);
        cmBalance = Math.max(0L, cmBalance);
        pendingCount = Math.max(0, pendingCount);
    }

    ServiceCatalogFrame(RegistryFriendlyByteBuf b) {
        this(decode(b), b.readVarLong(), b.readVarLong(), b.readVarInt());
    }

    private static List<Entry> decode(RegistryFriendlyByteBuf b) {
        int count = b.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) throw new IllegalArgumentException("Invalid catalogue size");
        var result = new ArrayList<Entry>(count);
        for (int i = 0; i < count; i++) {
            String id = b.readUtf(96);
            String lbl = b.readUtf(160);
            long price = b.readVarLong();
            String cur = b.readUtf(8);
            result.add(new Entry(id, lbl, price, cur));
        }
        return result;
    }

    void write(RegistryFriendlyByteBuf b) {
        b.writeVarInt(entries.size());
        for (var e : entries) {
            b.writeUtf(e.id(), 96);
            b.writeUtf(e.label(), 160);
            b.writeVarLong(e.price());
            b.writeUtf(e.currency(), 8);
        }
        b.writeVarLong(arBalance);
        b.writeVarLong(cmBalance);
        b.writeVarInt(pendingCount);
    }

    @Override
    public Type<ServiceCatalogFrame> type() { return ID; }
}
