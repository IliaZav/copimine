package me.copimine.client;

import me.copimine.fabric.admin.DeskFrame;
import me.copimine.client.admin.AdminHubScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class DeskReceiver implements ClientModInitializer {
    public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(DeskFrame.ID,(frame,ctx)->{
            // request zero was a legacy open packet. Never construct ControlDesk.
            if (frame.request() <= 0) return;
            ctx.client().execute(() -> {
                var client = ctx.client();
                if (client.player == null || client.getConnection() == null || client.gui == null) return;
                if (client.gui.screen() instanceof AdminHubScreen hub) hub.offerDeskReport(frame);
            });
        });
    }
}
