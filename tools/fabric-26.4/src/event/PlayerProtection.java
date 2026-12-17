package me.copimine.fabric.event;

import net.minecraft.server.level.ServerPlayer;

/** Death receipt lives on the original player alongside the vanilla inventory. */
public final class PlayerProtection {
    public static final String KEEP="copimine.rift.keep_on_respawn";
    private PlayerProtection(){}
    public static boolean eligible(ServerPlayer p) {
        return RiftService.get().participant(p);
    }
}
