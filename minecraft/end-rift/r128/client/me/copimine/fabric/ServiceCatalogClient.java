package me.copimine.fabric;

import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class ServiceCatalogClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(ServiceCatalogFrame.ID, (frame, ctx) -> {
            List<String> meta = List.of(
                Long.toString(frame.arBalance()),
                Long.toString(frame.cmBalance()),
                Integer.toString(frame.pendingCount())
            );
            ctx.client().gui.setScreen(new ServiceScreen(new Panel("catalog", meta), true, frame.entries()));
        });
    }
}
