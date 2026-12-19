package me.copimine.fabric.mixin;

import me.copimine.fabric.platform.SitModule;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerSeatServerMixin {
    @Inject(method="updatePlayerPose",at=@At("HEAD"),cancellable=true,require=1)
    private void copimine$keepOwnedSeat(CallbackInfo cb) {
        if((Object)this instanceof ServerPlayer player && SitModule.holdPose(player)){
            player.setPose(Pose.SITTING);
            cb.cancel();
        }
    }
}
