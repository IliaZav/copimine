package me.copimine.client;

import me.copimine.fabric.admin.OperatorStatus;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Status frames update an existing menu, never open one on their own. */
public final class OperatorStatusClient implements ClientModInitializer {
    @Override public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(OperatorStatus.ID,(p,context)->{
            if(context.client().gui.screen() instanceof AdminScreen screen)screen.acceptStatus(p);
        });
    }
}
