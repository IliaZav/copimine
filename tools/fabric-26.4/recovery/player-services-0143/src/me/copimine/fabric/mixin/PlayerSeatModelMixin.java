package me.copimine.fabric.mixin;

import me.copimine.fabric.platform.PlayerHubWire;
import me.copimine.fabric.platform.PlayerSeatRenderTag;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Reuse the vanilla seated limbs. This changes presentation only, not dimensions or position. */
@Mixin(AvatarRenderer.class)
public abstract class PlayerSeatModelMixin {
    @Inject(method="extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at=@At("TAIL"),require=1)
    private void copimine$seatLimbs(Avatar avatar,AvatarRenderState state,float partial,CallbackInfo cb){
        // RemotePlayer already preserves authoritative pose metadata; only this visual embellishment is custom.
        boolean copimineSeat=(avatar instanceof LocalPlayer || avatar instanceof RemotePlayer) && !avatar.isPassenger()
            && state.hasPose(Pose.SITTING) && ClientPlayNetworking.canSend(PlayerHubWire.Request.ID);
        ((PlayerSeatRenderTag)(Object)state).copimine$seatPresentation(copimineSeat);
        if(copimineSeat)state.isPassenger=true;
    }

    @Inject(method="getRenderOffset(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)Lnet/minecraft/world/phys/Vec3;",at=@At("RETURN"),cancellable=true,require=1)
    private void copimine$alignSeatWithFloor(AvatarRenderState state,CallbackInfoReturnable<Vec3> cb){
        if(((PlayerSeatRenderTag)(Object)state).copimine$seatPresentation()){
            // Vanilla 12px limbs, -1.414 rad pitch, avatar scale 15/16; place the leg volume at floor height.
            cb.setReturnValue(cb.getReturnValue().add(0,-0.477,0));
        }
    }
}
