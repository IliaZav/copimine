package me.copimine.fabric.guardiansafety.mixin;

import me.copimine.fabric.RiftMobs.Guardian;
import me.copimine.fabric.event.ArenaConfig;
import me.copimine.fabric.event.GuardianHazardSafety;
import net.minecraft.server.level.ServerLevel;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="me.copimine.fabric.event.InfernoController")
abstract class GuardianInfernoTerrainMixin {
    @Unique private final Object copimine$surfaceLease=new Object();
    @Shadow private void resetGeometry(){throw new AssertionError();}

    @Inject(method="scan",
        at=@At(value="FIELD",target="Lme/copimine/fabric/event/InfernoController;scannedAt:J",
            opcode=Opcodes.PUTFIELD,shift=At.Shift.AFTER),require=1,allow=1)
    private void copimine$beginRealScan(ServerLevel world,Guardian guardian,ArenaConfig arena,long now,CallbackInfo ci){
        // This bytecode anchor is after both plan-present and retry guards.
        // Never clear a published cast here; only restart a partially stale scan.
        if(GuardianHazardSafety.dirty(copimine$surfaceLease))resetGeometry();
        GuardianHazardSafety.watchSurface(copimine$surfaceLease,world,arena,guardian.getY());
    }

    @Inject(method="terrainStillSafe",at=@At("HEAD"),cancellable=true,require=1,allow=1)
    private void copimine$failClosed(CallbackInfoReturnable<Boolean> cir){
        // Let prepareFloor use its native clear/readout/reset and warning timers.
        if(GuardianHazardSafety.dirty(copimine$surfaceLease))cir.setReturnValue(false);
    }

    @Inject(method="hit",at=@At("HEAD"),cancellable=true,require=1,allow=1)
    private void copimine$guardContact(CallbackInfoReturnable<Boolean> cir){
        if(GuardianHazardSafety.dirty(copimine$surfaceLease))cir.setReturnValue(false);
    }

    @Inject(method="resetGeometry",at=@At("HEAD"),require=1,allow=1)
    private void copimine$retireSurface(CallbackInfo ci){
        GuardianHazardSafety.retire(copimine$surfaceLease);
    }
}
