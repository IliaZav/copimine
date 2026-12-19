package me.copimine.defense.mixin;

import java.util.Set;
import me.copimine.defense.MovementAuditModule;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class MovementGraceMixin {
    @Shadow public ServerPlayer player;
    @Inject(method="teleport(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)V",at=@At("HEAD"))
    private void copimine$observationGrace(PositionMoveRotation position,Set<Relative> flags,CallbackInfo ci) {
        MovementAuditModule.onTeleport(player);
    }
}
