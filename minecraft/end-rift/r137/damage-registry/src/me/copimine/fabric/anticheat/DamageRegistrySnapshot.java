package me.copimine.fabric.anticheat;

import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;

/** Only authoritative server damage definitions. The PE-only mixin consumes this immutable snapshot. */
public final class DamageRegistrySnapshot implements DedicatedServerModInitializer {
    public static final Set<String> NAMES = Set.of("copimine:scythe_drain", "copimine:void_recoil");
    private static volatile Map<String, DamageRow> rows=Map.of();
    public record DamageRow(int rawId,String messageId,String scaling,float exhaustion,String effects,String deathMessageType) {}
    public static DamageRow lookup(String name) { return rows.get(name); }
    static boolean supported() {
        var loader=FabricLoader.getInstance();
        return loader.getModContainer("minecraft").map(m->m.getMetadata().getVersion().getFriendlyString().equals("26.4")).orElse(false)
            && loader.getModContainer("packetevents").map(m->m.getMetadata().getVersion().getFriendlyString().equals("2.15.2+15c3cc2-SNAPSHOT")).orElse(false);
    }
    @Override public void onInitializeServer() {
        if (!supported()) return;
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            var registry=server.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE);
            Map<String,DamageRow> found=new LinkedHashMap<>();
            for(String name:NAMES) {
                var damage=registry.getValue(Identifier.parse(name));
                if(damage==null || registry.getId(damage)<0) throw new IllegalStateException("CopiMine missing damage type "+name);
                found.put(name,new DamageRow(registry.getId(damage),damage.msgId(),damage.scaling().getSerializedName(),damage.exhaustion(),damage.effects().getSerializedName(),damage.deathMessageType().getSerializedName()));
            }
            rows=Map.copyOf(found);
            System.out.println("COPIMINE_PE_DAMAGE_REGISTRY_READY native="+found.size());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> rows=Map.of());
    }
}
