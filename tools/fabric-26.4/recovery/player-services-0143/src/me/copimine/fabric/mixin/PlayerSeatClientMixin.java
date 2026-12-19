package me.copimine.fabric.mixin;

import me.copimine.fabric.platform.PlayerHubClient;
import me.copimine.fabric.platform.PlayerHubWire;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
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
        }else if((Object)this instanceof RemotePlayer remote && remote.getPose()==Pose.SITTING
                && ClientPlayNetworking.canSend(PlayerHubWire.Request.ID)){
            // Preserve only tracked server metadata. Metadata for standing, death, or a new entity clears it.
            cb.cancel();
        }
    }
}
