package me.copimine.fabric.event.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.event.SealCollapseSchedule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = RiftService.class, remap = false)
abstract class SealCollapsePacingMixin {
    // Change the single count operand only; the synchronized scene clock stays untouched.
    @ModifyExpressionValue(method = "tickBoss", at = @At(value = "INVOKE",
        target = "Lme/copimine/fabric/event/SealSceneDirector;age()I"), remap = false, require = 1, allow = 1)
    private int copimine$paceJournalRibs(int sceneAge) {
        return SealCollapseSchedule.countInputAge(sceneAge);
    }
}
