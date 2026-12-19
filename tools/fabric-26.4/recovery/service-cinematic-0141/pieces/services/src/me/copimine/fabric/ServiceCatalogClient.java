package me.copimine.fabric;

import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class ServiceCatalogClient implements ClientModInitializer {
    @Override public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(ServiceCatalogFrame.ID,(frame,ctx)->
            ctx.client().gui.setScreen(new ServiceScreen(new Panel("catalog",List.of()),true,frame.entries())));
    }
}
