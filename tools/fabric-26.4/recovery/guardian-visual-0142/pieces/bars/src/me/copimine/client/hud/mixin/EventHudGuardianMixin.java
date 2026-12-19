package me.copimine.client.hud.mixin;

import me.copimine.client.EventHud;
import me.copimine.client.hud.GuardianHud;
import me.copimine.fabric.Protocol;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=EventHud.class,remap=false)
abstract class EventHudGuardianMixin {
    // At 0.14.1 only the third flags() read gates the ordinary boss bar.
    // The global, objective, Wave VII and cinematic portions remain unchanged.
    @Redirect(method="extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
      at=@At(value="INVOKE",target="Lme/copimine/fabric/Protocol$State;flags()I",ordinal=2),
      require=1,allow=1)
    private int copimine$guardianDraw(Protocol.State state,GuiGraphicsExtractor g){
        int flags=state.flags();
        if(state.wave()!=8||(flags&Protocol.State.FLAG_BOSS)==0||GuardianHud.phaseOf(state.bossPhase())<0)
            return flags;
        GuardianHud.draw(g,state);
        return flags&~Protocol.State.FLAG_BOSS;
    }
    @Inject(method="reset()V",at=@At("HEAD"),require=1,allow=1)
    private static void copimine$guardianReset(CallbackInfo ci){GuardianHud.reset();}
}
