package me.copimine.fabric.event.mixin;

import java.util.Map;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SealTentacleStrikePose;
import me.copimine.fabric.SealBodySweepPose;
import me.copimine.fabric.event.SealBodySweepController;
import me.copimine.fabric.event.LastSealController;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.event.SealTentacleStrikeController;
import me.copimine.fabric.event.SealTentacleStrikeCheckpoint;
import me.copimine.fabric.event.SealTentacleStrikeWatch;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LastSealController.class, remap = false)
abstract class SealTentacleStrikeSlotMixin implements SealTentacleStrikeWatch {
    @Shadow @Final private RiftService service;
    @Shadow private long nextReady;
    @Unique private SealTentacleStrikeController copimine$tentacleStrike;
    @Unique private SealBodySweepController copimine$bodySweep;

    @Inject(method="tick",at=@At("HEAD"),cancellable=true,require=1)
    private void copimine$tickCommittedStrike(ServerLevel level,RiftMobs.Guardian boss,CallbackInfoReturnable<Boolean> ci) {
        if(copimine$tentacleStrike!=null&&copimine$tentacleStrike.holdActive(service,level,boss)){ci.setReturnValue(true);return;}
        if(copimine$bodySweep!=null&&copimine$bodySweep.holdActive(service,level,boss))ci.setReturnValue(true);
    }

    /** At this single exact seam the native controller is open, free, and already inside its scheduling cadence. */
    @Inject(method="tick",at=@At(value="INVOKE",target="Ljava/util/EnumSet;noneOf(Ljava/lang/Class;)Ljava/util/EnumSet;"),
        cancellable=true,require=1,allow=1)
    private void copimine$tryRareStrike(ServerLevel level,RiftMobs.Guardian boss,CallbackInfoReturnable<Boolean> ci) {
        if(copimine$tentacleStrike==null)copimine$tentacleStrike=new SealTentacleStrikeController();
        if(copimine$tentacleStrike.tryBegin(service,level,boss)) {
            nextReady=Math.max(nextReady,service.bossTick()+SealTentacleStrikePose.LIFE+SealTentacleStrikeController.POST_GAP);
            // Persistence call belongs to RiftService; the original cursor is intentionally untouched.
            ((SealTentacleStrikeCheckpoint)(Object)service).copimine$checkpointTentacleStrike();
            ci.setReturnValue(true);
            return; // the previously approved rare strike has first claim on a free stock slot
        }
        if(copimine$bodySweep==null)copimine$bodySweep=new SealBodySweepController();
        if(copimine$bodySweep.tryBegin(service,level,boss)) {
            nextReady=Math.max(nextReady,service.bossTick()+SealBodySweepPose.LIFE+SealBodySweepController.POST_GAP);
            ((SealTentacleStrikeCheckpoint)(Object)service).copimine$checkpointTentacleStrike();
            ci.setReturnValue(true);
        }
    }

    @Inject(method="opening",at=@At("HEAD"),require=1)
    private void copimine$openingInterrupt(CallbackInfo ci) {
        if(copimine$tentacleStrike!=null)copimine$tentacleStrike.stop(service);
        if(copimine$bodySweep!=null)copimine$bodySweep.stop(service);
    }

    @Inject(method="cleanup",at=@At("HEAD"),require=1)
    private void copimine$clearStrike(CallbackInfo ci) {
        if(copimine$tentacleStrike!=null)copimine$tentacleStrike.reset(service);
        if(copimine$bodySweep!=null)copimine$bodySweep.reset(service);
    }

    @Inject(method="snapshot(Ljava/util/Map;)V",at=@At("RETURN"),require=1)
    private void copimine$writeStrikeCooldown(Map<String,Long> values,CallbackInfo ci) {
        if(copimine$tentacleStrike!=null)copimine$tentacleStrike.snapshot(service,values);
        if(copimine$bodySweep!=null)copimine$bodySweep.snapshot(service,values);
    }

    @Inject(method="restore(Ljava/util/Map;)V",at=@At("RETURN"),require=1)
    private void copimine$restoreStrikeCooldown(Map<String,Long> values,CallbackInfo ci) {
        if(copimine$tentacleStrike==null)copimine$tentacleStrike=new SealTentacleStrikeController();
        copimine$tentacleStrike.restore(service,values);
        if(copimine$bodySweep==null)copimine$bodySweep=new SealBodySweepController();
        copimine$bodySweep.restore(service,values);
    }

    @Override public void copimine$watchTentacleStrike() {
        if(copimine$tentacleStrike!=null)copimine$tentacleStrike.watchdog(service);
        if(copimine$bodySweep!=null)copimine$bodySweep.watchdog(service);
    }
}
