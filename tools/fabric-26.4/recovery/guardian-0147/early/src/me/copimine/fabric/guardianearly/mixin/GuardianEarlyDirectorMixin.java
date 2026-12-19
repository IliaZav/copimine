package me.copimine.fabric.guardianearly.mixin;

import java.util.UUID;
import me.copimine.fabric.event.GuardianDirector;
import me.copimine.fabric.event.GuardianDirector.Cast;
import me.copimine.fabric.event.GuardianDirector.Skill;
import me.copimine.fabric.event.GuardianEarlyContactSink;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GuardianDirector.class, remap = false)
abstract class GuardianEarlyDirectorMixin implements GuardianEarlyContactSink {
    @Shadow private int form;
    @Shadow private Cast cast;
    @Shadow private long ready;
    @Shadow private UUID riftFollowUp;
    @Shadow private long riftFollowUpUntil;

    @Unique private Cast copimine$earlyLandedCast;
    @Unique private boolean copimine$earlyLandedTarget;
    @Unique private int copimine$earlyRecoveryTicks;

    @Override public void copimine$recordEarlyGuardianContact(Cast strike, UUID target) {
        if (form < 0 || form > 2 || cast != strike || !strike.skill().physical()) return;
        copimine$earlyLandedCast = strike;
        copimine$earlyLandedTarget |= target.equals(strike.target());
    }

    @Inject(method = "enter(IJI)V", at = @At("HEAD"), require = 1, allow = 1)
    private void copimine$resetEarlyReceipts(int nextForm, long now, int transition, CallbackInfo ci) {
        copimine$earlyLandedCast = null;
        copimine$earlyLandedTarget = false;
        copimine$earlyRecoveryTicks = 0;
    }

    @Inject(method = "recover(J)V", at = @At("HEAD"), require = 1, allow = 1)
    private void copimine$finishEarlyStrike(long now, CallbackInfo ci) {
        final Cast strike = cast;
        final boolean landed = strike != null && copimine$earlyLandedCast == strike;
        final boolean hitTarget = landed && copimine$earlyLandedTarget;
        copimine$earlyLandedCast = null;
        copimine$earlyLandedTarget = false;
        copimine$earlyRecoveryTicks = 0;
        if (form < 0 || form > 2 || strike == null || !strike.skill().physical()) return;

        if (form == 1 && strike.skill() == Skill.SHOVE && !hitTarget
                && strike.target().equals(riftFollowUp)
                && riftFollowUpUntil == strike.start() + strike.skill().ticks + 64L) {
            riftFollowUp = null;
            riftFollowUpUntil = 0;
        }
        if (landed || now - strike.start() < strike.skill().ticks) return;
        copimine$earlyRecoveryTicks = switch (form) {
            case 0 -> switch (strike.skill()) {
                case CRUSH -> 10;
                case SHOVE -> 7;
                case SWIPE -> 6;
                default -> 5;
            };
            case 1 -> strike.skill() == Skill.CRUSH || strike.skill() == Skill.SHOVE ? 8 : 4;
            default -> strike.skill() == Skill.CRUSH ? 7 : 4;
        };
    }

    @Inject(method = "recover(J)V", at = @At("RETURN"), require = 1, allow = 1)
    private void copimine$grantEarlyCounterWindow(long now, CallbackInfo ci) {
        ready += copimine$earlyRecoveryTicks;
        copimine$earlyRecoveryTicks = 0;
    }
}
