package qa.copimine.r104;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
/** Pure observability on a test-only peer fixture, not the mod. Does not cancel or alter any hit. */
@Mixin(targets="me.copimine.fabric.event.LastSealController",remap=false)
public class GripObservations{
 @Unique private boolean qa$hadPlan;
 @Inject(method="throwHeld",at=@At("HEAD"))private void qa$begin(CallbackInfoReturnable<Boolean> ci){qa$hadPlan=false;}
 @Inject(method="throwHeld",at=@At(value="INVOKE",target="Lme/copimine/fabric/event/RiftService;bossDamage(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/Entity;D)Z"))private void qa$plan(CallbackInfoReturnable<Boolean> ci){qa$hadPlan=true;}
 @Inject(method="throwHeld",at=@At("RETURN"))private void qa$end(CallbackInfoReturnable<Boolean> ci){if(!ci.getReturnValue())System.out.println("R121_GRIP_TRACE "+(qa$hadPlan?"existing-damage-rejected":"no-safe-throw-plan"));}
 @Inject(method="tickHeld",at=@At(value="INVOKE",target="Lme/copimine/fabric/event/LastSealController;recoverGrab(Lme/copimine/fabric/event/LastSealController$Cast;)V",ordinal=0))private void qa$expired(CallbackInfo ci){System.out.println("R121_GRIP_TRACE invalid-or-expired-target");}
 @Inject(method="tickHeld",at=@At(value="INVOKE",target="Lme/copimine/fabric/event/LastSealController;recoverGrab(Lme/copimine/fabric/event/LastSealController$Cast;)V",ordinal=1))private void qa$obstructed(CallbackInfo ci){System.out.println("R121_GRIP_TRACE held-motion-refused");}
}
