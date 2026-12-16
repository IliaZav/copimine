package me.copimine.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class BridgePayloadCapabilitiesTest {
    private static final String SESSION = "123e4567-e89b-12d3-a456-426614174000";

    private static BridgePayload roundTrip(BridgePayload payload) {
        var frame = new net.minecraft.network.RegistryFriendlyByteBuf(
                io.netty.buffer.Unpooled.buffer(), net.minecraft.core.RegistryAccess.EMPTY);
        try {
            BridgePayload.CODEC.encode(frame, payload);
            return BridgePayload.CODEC.decode(frame);
        } finally {
            frame.release();
        }
    }

    @Test
    void helloAndCapabilitiesUpdatePreserveProtocolCapabilityTokens() {
        Set<String> capabilities = Set.of(
                "ECHO_PRESENTATION_V1",
                "TRIAL_ANIMATION_V1",
                "TENTACLE_ROLE_POSE_V1",
                "DESATURATE",
                "UNKNOWN_FUTURE_SHADER"
        );
        BridgePayload hello = BridgePayload.hello(
                SESSION, "0.1.5+26.3", capabilities,
                true, true, false
        );
        BridgePayload decodedHello = roundTrip(hello);
        assertTrue(decodedHello.supportedEffects().contains("ECHO_PRESENTATION_V1"));
        assertTrue(decodedHello.supportedEffects().contains("TRIAL_ANIMATION_V1"));
        assertTrue(decodedHello.supportedEffects().contains("TENTACLE_ROLE_POSE_V1"));
        assertTrue(decodedHello.supportedEffects().contains("DESATURATE"));
        assertTrue(decodedHello.supportedEffects().contains("CHAOS"));
        assertFalse(decodedHello.supportedEffects().contains("UNKNOWN_FUTURE_SHADER"));

        BridgePayload update = BridgePayload.capabilitiesUpdate(
                SESSION, "0.1.5+26.3", Set.of("ECHO_PRESENTATION_V1", "TRIAL_ANIMATION_V1", "TENTACLE_ROLE_POSE_V1"),
                true, true, false
        );
        BridgePayload decodedUpdate = roundTrip(update);
        assertTrue(decodedUpdate.supportedEffects().contains("ECHO_PRESENTATION_V1"));
        assertTrue(decodedUpdate.supportedEffects().contains("TRIAL_ANIMATION_V1"));
        assertTrue(decodedUpdate.supportedEffects().contains("TENTACLE_ROLE_POSE_V1"));
        assertFalse(decodedUpdate.supportedEffects().contains("CHAOS"));
    }
}
