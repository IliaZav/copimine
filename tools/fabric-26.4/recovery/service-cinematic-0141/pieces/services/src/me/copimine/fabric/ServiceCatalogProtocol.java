package me.copimine.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class ServiceCatalogProtocol implements ModInitializer {
    @Override public void onInitialize(){
        PayloadTypeRegistry.clientboundPlay().register(ServiceCatalogFrame.ID,
            CustomPacketPayload.codec(ServiceCatalogFrame::write,ServiceCatalogFrame::new));
    }
}
