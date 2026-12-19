package me.copimine.fabric.mixin;

import me.copimine.fabric.event.GuardianGeyserController;
import me.copimine.fabric.event.RiftService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pinned Fabric 26.4 host seam: never replaces RiftService's ordinary lifecycle or an active cast. */
@Mixin(RiftService.class)
abstract class GuardianGeyserSlotMixin {
    @Unique private GuardianGeyserController copimine$guardianGeysers;

    @Shadow private boolean save(){throw new AssertionError("Mixin shadow");}

    @Inject(method="tickBoss",at=@At(value="INVOKE",
        target="Lme/copimine/fabric/event/RiftService;selectTarget(Lme/copimine/fabric/RiftMobs$Guardian;)Lnet/minecraft/server/level/ServerPlayer;"),
        cancellable=true,require=1,allow=1)
    private void copimine$phaseTwoSlot(ServerLevel world,CallbackInfo ci){
        if(copimine$guardianGeysers==null)copimine$guardianGeysers=new GuardianGeyserController();
        if(copimine$guardianGeysers.takeSlot((RiftService)(Object)this,world,this::save))ci.cancel();
    }

    @Inject(method="tick",at=@At("RETURN"),require=1)
    private void copimine$geyserLifecycle(MinecraftServer server,CallbackInfo ci){
        if(copimine$guardianGeysers!=null)copimine$guardianGeysers.syncLifecycle((RiftService)(Object)this);
    }
}
