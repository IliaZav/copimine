package me.copimine.client.hud;

import me.copimine.fabric.hud.GuardianHudFrame;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class GuardianHudClient implements ClientModInitializer {
    @Override public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(GuardianHudFrame.ID,(frame,ctx)->GuardianHud.accept(frame));
    }
}
