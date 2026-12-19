package me.copimine.fabric.mixin;

import me.copimine.fabric.platform.PlayerHubClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerSeatClientMixin {
    @Inject(method="updatePlayerPose",at=@At("HEAD"),cancellable=true,require=1)
    private void copimine$keepCurrentSeat(CallbackInfo cb) {
        if((Object)this instanceof LocalPlayer player&&PlayerHubClient.holdLocalSeat(player)){
            player.setPose(Pose.SITTING);
            cb.cancel();

        }
    }
}
