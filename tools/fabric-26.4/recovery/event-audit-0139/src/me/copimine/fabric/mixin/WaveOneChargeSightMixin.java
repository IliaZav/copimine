package me.copimine.fabric.mixin;

import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.ChargeChannel;
import me.copimine.fabric.event.RiftService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The Wave I charge link cannot start or remain active across a physical obstruction. */
@Mixin(RiftService.class)
abstract class WaveOneChargeSightMixin {
    @Redirect(method={"beginChargeDelivery","tickChargeDeliveries"},
        at=@At(value="INVOKE",target=
            "Lnet/minecraft/server/level/ServerPlayer;distanceToSqr(Lnet/minecraft/world/entity/Entity;)D"),
        require=2,expect=2,allow=2)
    private double copimine$waveOneVisibleChargeDistance(ServerPlayer player,Entity target) {
        double distance=player.distanceToSqr(target);
        if (!ChargeChannel.inRange(distance)) return distance;
        if (!(target instanceof RiftMobs.Core core) || player.level()!=core.level())
            return Double.POSITIVE_INFINITY;
        // Use the same point as the carrier-only charge animation. Block collisions
        // (including glass) block the link; harmless non-colliding decorations and fluids don't.
        var eye=player.getEyePosition();
        var anchor=core.position().add(0,.8,0);
        var hit=player.level().clip(new ClipContext(eye,anchor,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player));
        return hit.getType()==HitResult.Type.MISS ? distance : Double.POSITIVE_INFINITY;
    }
}
