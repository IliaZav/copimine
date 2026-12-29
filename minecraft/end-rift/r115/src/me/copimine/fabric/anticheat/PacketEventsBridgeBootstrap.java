package me.copimine.fabric.anticheat;

import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

/** Optional dependency: ordinary CopiMine servers without PacketEvents do not load its API. */
public final class PacketEventsBridgeBootstrap implements DedicatedServerModInitializer {
    /** Gate changed admin issuance routes, before touching any inventory. */
    public static boolean canIssue(net.minecraft.world.item.ItemStack stack) {
        return !FabricLoader.getInstance().isModLoaded("packetevents") || PacketEventsItemRegistryBridge.canIssue(stack);
    }

    @Override public void onInitializeServer() {
        if (FabricLoader.getInstance().isModLoaded("packetevents")) {
            ServerLifecycleEvents.SERVER_STARTED.register(PacketEventsItemRegistryBridge::install);
        }
    }
}
