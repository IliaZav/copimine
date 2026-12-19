package me.copimine.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

public final class GuardianGeyserWire implements ModInitializer {
    @Override public void onInitialize(){
        PayloadTypeRegistry.clientboundPlay().register(GuardianGeyserFrame.TYPE,GuardianGeyserFrame.CODEC);
    }
}
