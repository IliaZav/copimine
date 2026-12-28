package me.copimine.fabric.packmixin;

import me.copimine.fabric.brew.BrewLabModule;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CopperGolem.class)
abstract class WorkerBrainMixin {
    @Inject(method="customServerAiStep",at=@At("HEAD"),cancellable=true,require=1)
    private void copimine$operate(ServerLevel world,CallbackInfo ci){
        var lab=BrewLabModule.instance();
        if(lab!=null&&lab.golemManager().busy((CopperGolem)(Object)this))ci.cancel();
    }
}
