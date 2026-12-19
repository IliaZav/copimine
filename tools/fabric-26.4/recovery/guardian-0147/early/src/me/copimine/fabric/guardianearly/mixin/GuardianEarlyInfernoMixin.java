package me.copimine.fabric.guardianearly.mixin;

import me.copimine.fabric.InfernoFrame;
import me.copimine.fabric.RiftMobs.Guardian;
import me.copimine.fabric.event.EarlyGuardianTerrain;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

@Mixin(targets = "me.copimine.fabric.event.InfernoController", remap = false)
abstract class GuardianEarlyInfernoMixin {
    @WrapOperation(method = "rareContact",
            at = @At(value = "INVOKE", target = "Lme/copimine/fabric/event/RiftService;bossClear(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Z"),
            require = 1, allow = 1)
    private boolean copimine$requireVisibleRareSurface(RiftService service, Entity source,
            Vec3 from, Vec3 to, Operation<Boolean> original, @Local ServerPlayer witness) {
        if (source instanceof Guardian guardian && guardian.phase() == 2
                && (!ServerPlayNetworking.canSend(witness, InfernoFrame.ID)
                    || !EarlyGuardianTerrain.matchesSurface(guardian, witness, from.y - 0.13))) return false;
        return original.call(service, source, from, to);
    }
}
