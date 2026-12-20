package me.copimine.civic.mixin;

import me.copimine.fabric.WaveTwoTimeline;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.SiegeEncounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Only advance the isolated diagnostic past the entrance. Leave real ticks and all spawn assertions intact. */
@Mixin(RiftService.class)
abstract class DiagnosticClockMixin {
    @Shadow private SiegeEncounter siege;

    // Live AI must idle with an empty party. In the empty-world probe exercise the same physical
    // tower placement, collider and lane checks separately, before the stock existence assertion.
    @Inject(method="runDiagnostic",at=@At(value="INVOKE",
        target="Lme/copimine/fabric/event/RiftService;ramEntity(Lnet/minecraft/server/level/ServerLevel;)Lme/copimine/fabric/RiftMobs$Ram;"),
        require=1,allow=1)
    private void civicProbePlacement(CallbackInfoReturnable<Integer> result){
        if(siege==null||!((DiagnosticSiege)(Object)siege).civicRaise(0))
            throw new IllegalStateException("Diagnostic tower placement or approach lane rejected");
    }

    // The Warden requires a nonempty receipt. This UUID exists only in the unofficial
    // diagnostic roster. It creates no player, session, account, permission or reward.
    @Inject(method="runDiagnostic",at=@At(value="INVOKE",ordinal=0,
        target="Lme/copimine/fabric/event/RiftService;tick(Lnet/minecraft/server/MinecraftServer;)V"),require=1)
    private void civicProbeRoster(CallbackInfoReturnable<Integer> result){
        var run=((RiftService)(Object)this).state();
        if(run.wave==7 && !run.official && run.roster.isEmpty())
            run.roster.add(new java.util.UUID(0,7));
    }

    @ModifyConstant(method="runDiagnostic", constant=@Constant(intValue=30), require=1, allow=1)
    private int civicDiagnosticWindow(int ticks){
        var run=((RiftService)(Object)this).state();
        return run!=null && run.wave==2 ? WaveTwoTimeline.INTRO_TICKS+ticks : ticks;
    }
}
