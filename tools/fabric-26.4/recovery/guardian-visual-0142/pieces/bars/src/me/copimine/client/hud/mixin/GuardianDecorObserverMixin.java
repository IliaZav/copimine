package me.copimine.client.hud.mixin;

import me.copimine.client.SealArenaRevealRenderer;
import me.copimine.client.hud.GuardianHud;
import me.copimine.fabric.SealSceneFractureFrame;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=SealArenaRevealRenderer.class,remap=false)
abstract class GuardianDecorObserverMixin {
    // Successful accepted DECOR refresh/install or CLEAR. Early validation returns
    // must not change the HUD; a decorative anchor is never a combat shield.
    @Inject(method="accept(Lme/copimine/fabric/SealSceneFractureFrame;)V",
      at=@At(value="FIELD",target="Lme/copimine/client/SealArenaRevealRenderer;decor:Lme/copimine/client/SealArenaRevealRenderer$Decor;",
             opcode=Opcodes.PUTSTATIC,shift=At.Shift.AFTER),require=3,allow=3)
    private static void copimine$guardianDecorAccepted(SealSceneFractureFrame frame,CallbackInfo ci){
        GuardianHud.acceptedDecor(frame);
    }
    @Inject(method="clear()V",at=@At("HEAD"),require=1,allow=1)
    private static void copimine$guardianDecorClear(CallbackInfo ci){GuardianHud.resetDecor();}
}
