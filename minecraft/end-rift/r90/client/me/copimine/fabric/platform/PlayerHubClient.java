package me.copimine.fabric.platform;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * R88 PlayerHubClient: keeps client-side seat pose synchronization (holdLocalSeat + SeatState),
 * while removing the PauseScreen (ESC) CopiMine menu injection.
 */
public final class PlayerHubClient implements ClientModInitializer {
    private static LocalPlayer seatedPlayer;
    private static Vec3 seatOrigin;

    public static boolean holdLocalSeat(LocalPlayer player) {
        if (player != seatedPlayer || seatOrigin == null) {
            return false;
        }
        if (!player.isAlive()
            || player.isSpectator()
            || player.isPassenger()
            || player.isShiftKeyDown()
            || player.isSleeping()
            || player.isFallFlying()
            || player.isInWater()
            || player.position().distanceToSqr(seatOrigin) > 0.0529) {
            seatedPlayer = null;
            seatOrigin = null;
            return false;
        }
        return true;
    }

    private static void clearClient() {
        seatedPlayer = null;
        seatOrigin = null;
    }

    @Override
    public void onInitializeClient() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(PlayerHubClient::clearClient));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(PlayerHubClient::clearClient));
        ClientPlayNetworking.registerGlobalReceiver(PlayerHubWire.SeatState.ID, (payload, ctx) -> {
            var client = ctx.client();
            client.execute(() -> {
                LocalPlayer player = client.player;
                if (player != null && payload.seated()) {
                    seatedPlayer = player;
                    seatOrigin = player.position();
                } else {
                    seatedPlayer = null;
                    seatOrigin = null;
                }
            });
        });
        // Accept any legacy hub state packets cleanly without injecting ESC pause menu UI.
        ClientPlayNetworking.registerGlobalReceiver(PlayerHubWire.State.ID, (payload, ctx) -> {});
    }
}
