package me.copimine.fabric.guardianearly.mixin;

import me.copimine.fabric.RiftMobs.Guardian;
import me.copimine.fabric.event.EarlyGuardianTerrain;
import me.copimine.fabric.event.GuardianDirector.Cast;
import me.copimine.fabric.event.GuardianEarlyContactSink;
import me.copimine.fabric.event.RiftService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

@Mixin(targets = "me.copimine.fabric.event.GuardianStrikes", remap = false)
abstract class GuardianEarlyStrikesMixin {
    @Shadow private Vec3 origin;

    @WrapOperation(method = "resolve(Lme/copimine/fabric/RiftMobs$Guardian;Lme/copimine/fabric/event/GuardianDirector$Cast;J)V",
            at = @At(value = "INVOKE", target = "Lme/copimine/fabric/event/RiftService;bossDamage(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/Entity;D)Z", ordinal = 1),
            require = 1, allow = 1)
    private boolean copimine$authoritativeEarlyContact(RiftService service, ServerPlayer player, Entity source,
            double damage, Operation<Boolean> original, @Local(argsOnly = true) Cast strike) {
        if (!(source instanceof Guardian guardian) || guardian.phase() < 0 || guardian.phase() > 2) {
            return original.call(service, player, source, damage);
        }
        if (!EarlyGuardianTerrain.physicalDeck(guardian, origin, player, strike.skill())) return false;
        boolean accepted = original.call(service, player, source, damage);
        if (accepted) ((GuardianEarlyContactSink) (Object) service)
                .copimine$recordEarlyGuardianContact(strike, player.getUUID());
        return accepted;
    }
}
