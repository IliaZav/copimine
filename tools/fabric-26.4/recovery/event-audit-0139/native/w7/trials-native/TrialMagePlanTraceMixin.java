package me.copimine.fabric.test.mixin;

import java.util.List;
import me.copimine.fabric.RiftMobs;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe whether an ordinary target produces three terrain-safe cannon lanes. */
@Mixin(targets="me.copimine.fabric.event.WaveSevenMageCombat",remap=false)
abstract class TrialMagePlanTraceMixin {
    @Shadow private RiftMobs.Archmage owner;
    @Inject(method="prepare",at=@At("RETURN"),require=1)
    private void witnessSpearPlan(int kind,ServerPlayer target,List<ServerPlayer> targets,long tick,
                                  CallbackInfoReturnable<Boolean> result) {
        if(kind!=16)return;
        System.out.printf("COPIMINE_TRIAL_NATIVE SPEAR_PLAN tick=%d caster=%s target=%s d=%.2f sight=%s accepted=%s%n",
                tick,owner.position(),target.position(),owner.distanceTo(target),owner.hasLineOfSight(target),result.getReturnValue());
    }
}
