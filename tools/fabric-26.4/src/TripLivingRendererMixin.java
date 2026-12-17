package me.copimine.client.input;

import me.copimine.client.TripVisuals;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Applies the animated trip colour through the normal living-entity tint. */
@Mixin(LivingEntityRenderer.class)
abstract class TripLivingRendererMixin {
    @Inject(method="getModelTint",at=@At("HEAD"),cancellable=true)
    private void copimine$tripTint(LivingEntityRenderState state,CallbackInfoReturnable<Integer> cir){
        if(state instanceof AvatarRenderState avatar){
            int tint=TripVisuals.tint(avatar.id);
            if(tint!=0)cir.setReturnValue(tint);
        }
    }
}