package me.copimine.fabric.mixin;

import java.util.Set;
import me.copimine.fabric.world.WorldModule;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
abstract class WorldTeleportMixin {
    @Inject(method="teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/server/level/ServerPlayer;",at=@At("HEAD"),cancellable=true)
    private void copimine$portal(TeleportTransition transition,CallbackInfoReturnable<ServerPlayer> result) {
        if(WorldModule.locked(transition.newLevel())) result.setReturnValue(null);
    }
    @Inject(method="teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FFZ)Z",at=@At("HEAD"),cancellable=true)
    private void copimine$command(ServerLevel world,double x,double y,double z,Set<Relative> relative,
            float yaw,float pitch,boolean camera,CallbackInfoReturnable<Boolean> result) {
        if(WorldModule.locked(world))result.setReturnValue(false);
    }
}
