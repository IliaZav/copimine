package me.copimine.fabric.r106mixin;

import java.util.Set;
import me.copimine.fabric.anticheat.ServerAntiCheat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * R113 Authoritative server player state tracker:
 *  - Hooks onUpdateAbilities() so Angel Wings (ShopPowers WINGS), /fly, and Creative flight grants/revocations
 *    immediately notify FlightExemptionTracker.
 *  - Hooks teleportTo() so short-range BLINK arrows, HOME, GRAVE, /tp, and portals never trigger Blink/Speed.
 */
@Mixin(ServerPlayer.class)
public abstract class AntiCheatStateMixin {
    @Inject(method = "onUpdateAbilities", at = @At("TAIL"))
    private void copimine$acAbilitiesUpdated(CallbackInfo ci) {
        ServerAntiCheat.onAbilitiesUpdated((ServerPlayer) (Object) this);
    }

    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FFZ)Z", at = @At("RETURN"))
    private void copimine$acTeleportTo(
            ServerLevel level, double x, double y, double z, Set<Relative> relatives,
            float yaw, float pitch, boolean resetCamera, CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            ServerAntiCheat.onServerTeleport((ServerPlayer) (Object) this);
        }
    }
}
