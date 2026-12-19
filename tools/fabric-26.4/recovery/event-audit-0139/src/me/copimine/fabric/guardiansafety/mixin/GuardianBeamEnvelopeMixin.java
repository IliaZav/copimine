package me.copimine.fabric.guardiansafety.mixin;

import me.copimine.fabric.event.GuardianHazardSafety;
import me.copimine.fabric.event.RiftService;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Exactly one native charged-beam impact call; does not affect Ember/Fan or Last Seal. */
@Mixin(RiftService.class)
abstract class GuardianBeamEnvelopeMixin {
    @ModifyArgs(
        method="castBossAbility(Lnet/minecraft/server/level/ServerLevel;Lme/copimine/fabric/RiftMobs$Guardian;Lme/copimine/fabric/event/GuardianDirector$Cast;)V",
        at=@At(value="INVOKE",target="Lme/copimine/fabric/event/RiftService;strikeLine(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Mob;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;DDI)V"),
        require=1,allow=1)
    private void copimine$onlyAnnouncedBeam(Args args){
        Vec3 origin=args.get(2);
        args.set(3,GuardianHazardSafety.warnedBeamEnd((RiftService)(Object)this,origin));
    }
}
