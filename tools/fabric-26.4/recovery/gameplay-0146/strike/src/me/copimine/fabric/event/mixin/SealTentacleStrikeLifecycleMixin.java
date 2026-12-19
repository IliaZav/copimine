package me.copimine.fabric.event.mixin;

import me.copimine.fabric.event.LastSealController;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.event.SealTentacleStrikeCheckpoint;
import me.copimine.fabric.event.SealTentacleStrikeWatch;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RiftService.class, remap = false)
abstract class SealTentacleStrikeLifecycleMixin implements SealTentacleStrikeCheckpoint {
    @Shadow @Final private LastSealController lastSeal;
    @Shadow abstract void checkpointSeal();

    @Override public void copimine$checkpointTentacleStrike() { checkpointSeal(); }

    @Inject(method="tick",at=@At("RETURN"),require=1)
    private void copimine$verifyStrikeOwner(MinecraftServer server,CallbackInfo ci) {
        ((SealTentacleStrikeWatch)(Object)lastSeal).copimine$watchTentacleStrike();
    }
}
