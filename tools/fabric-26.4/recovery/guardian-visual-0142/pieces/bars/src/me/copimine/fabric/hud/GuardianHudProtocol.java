package me.copimine.fabric.hud;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class GuardianHudProtocol implements ModInitializer {
    @Override public void onInitialize(){
        PayloadTypeRegistry.clientboundPlay().register(GuardianHudFrame.ID,
                CustomPacketPayload.codec(GuardianHudFrame::write,GuardianHudFrame::new));
    }
}
