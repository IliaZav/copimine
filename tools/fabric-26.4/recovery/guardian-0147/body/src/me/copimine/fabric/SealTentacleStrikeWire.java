package me.copimine.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

public final class SealTentacleStrikeWire implements ModInitializer {
    @Override public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(SealTentacleStrikeFrame.TYPE, SealTentacleStrikeFrame.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SealBodySweepFrame.TYPE, SealBodySweepFrame.CODEC);
    }
}
