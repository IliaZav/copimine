package me.copimine.client.mixin;

import me.copimine.client.LastSealLimbRender;
import me.copimine.client.RiftStructures;
import me.copimine.fabric.RiftMobs;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="me.copimine.client.RiftStructures$Base",remap=false)
abstract class LastSealLimbClockMixin {
    @Inject(method="extractRenderState(Lnet/minecraft/world/entity/Entity;Lme/copimine/client/RiftStructures$StructureState;F)V",
            at=@At("TAIL"),require=1,allow=1,remap=false)
    private void copimineKaguneClock(Entity e,RiftStructures.StructureState s,float partial,CallbackInfo ci){
        if(e instanceof RiftMobs.Tentacle t&&t.role()>=20&&t.role()<=23)
            LastSealLimbRender.authorClock(s,t.gripStage(),t.elapsed()+partial,t.gripAge()+partial);
    }
}
