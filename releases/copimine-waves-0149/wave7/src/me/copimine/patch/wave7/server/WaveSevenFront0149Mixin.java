package me.copimine.patch.wave7.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.event.WaveSevenFrontFootprint;
import me.copimine.fabric.WaveSevenCastFrame;
import me.copimine.fabric.WaveSevenCastFrame.Trace;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "me.copimine.fabric.event.WaveSevenWardenCombat", remap = false)
abstract class WaveSevenFront0149Mixin {
    @Unique private long cm0149$frontId;
    @Unique private List<Trace> cm0149$warning = List.of();
    @Unique private List<Trace> cm0149$contact = List.of();
    @Unique private boolean cm0149$frontRelease;

    @WrapOperation(method = "prepare", at = @At(value = "INVOKE", target =
            "Lme/copimine/fabric/event/RiftService;waveSevenTell(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/server/level/ServerPlayer;IILjava/util/List;)J"))
    private long cm0149$remember(RiftService service, Mob actor, ServerPlayer recipient, int kind,
                                 int duration, List<Trace> traces, Operation<Long> original) {
        long id = original.call(service, actor, recipient, kind, duration, traces);
        if (kind == WaveSevenCastFrame.WARDEN_FRONT && id > 0) {
            cm0149$frontId = id;
            cm0149$warning = List.copyOf(traces);
        }
        return id;
    }

    @WrapOperation(method = "release", at = @At(value = "INVOKE", target =
            "Lme/copimine/fabric/event/RiftService;waveSevenAct(Lnet/minecraft/world/entity/Mob;JIILjava/util/List;)V"))
    private void cm0149$publish(RiftService service, Mob actor, long id, int kind, int duration,
                                List<Trace> traces, Operation<Void> original) {
        if (kind != WaveSevenCastFrame.WARDEN_FRONT) {
            original.call(service, actor, id, kind, duration, traces);
            return;
        }
        cm0149$frontRelease = true;
        cm0149$contact = id == cm0149$frontId
                ? WaveSevenFrontFootprint.intersection(cm0149$warning, traces) : List.of();
        if (cm0149$contact.isEmpty()) service.waveSevenCancel(actor, id);
        else original.call(service, actor, id, kind, duration, cm0149$contact);
    }

    @WrapOperation(method = "release", at = @At(value = "INVOKE", target =
            "Lme/copimine/fabric/event/RiftService;waveSevenHit(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/server/level/ServerPlayer;DDLnet/minecraft/world/phys/Vec3;)Z"))
    private boolean cm0149$contact(RiftService service, Mob actor, ServerPlayer target, double damage,
                                   double knockback, Vec3 origin, Operation<Boolean> original) {
        if (cm0149$frontRelease && (!WaveSevenFrontFootprint.contains(cm0149$contact, target.getX(), target.getZ())
                || !(actor.level() instanceof ServerLevel level)
                || !WaveSevenFrontFootprint.sameDeck(level, service.bossArena(), actor.position(), target.position()))) return false;
        return original.call(service, actor, target, damage, knockback, origin);
    }

    @Inject(method = "release", at = @At("RETURN"))
    private void cm0149$released(CallbackInfo ci) { cm0149$clear(); }

    @Inject(method = {"clear", "cancel"}, at = @At("HEAD"))
    private void cm0149$cancelled(CallbackInfo ci) { cm0149$clear(); }

    @Unique private void cm0149$clear() {
        cm0149$frontId = 0;
        cm0149$warning = List.of();
        cm0149$contact = List.of();
        cm0149$frontRelease = false;
    }
}
