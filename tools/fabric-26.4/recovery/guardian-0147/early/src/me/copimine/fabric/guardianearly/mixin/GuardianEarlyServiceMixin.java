package me.copimine.fabric.guardianearly.mixin;

import java.util.UUID;
import me.copimine.fabric.event.GuardianDirector;
import me.copimine.fabric.event.GuardianEarlyContactSink;
import me.copimine.fabric.event.RiftService;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = RiftService.class, remap = false)
abstract class GuardianEarlyServiceMixin implements GuardianEarlyContactSink {
    @Shadow @Final private GuardianDirector director;

    @Override public void copimine$recordEarlyGuardianContact(GuardianDirector.Cast cast, UUID target) {
        ((GuardianEarlyContactSink) (Object) director).copimine$recordEarlyGuardianContact(cast, target);
    }
}
