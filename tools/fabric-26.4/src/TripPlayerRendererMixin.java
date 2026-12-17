package me.copimine.client.input;

import com.mojang.blaze3d.vertex.PoseStack;
import me.copimine.client.TripVisuals;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client-only cosmetic trip scaling and rainbow/soul/void/ash skin selection. */
@Mixin(AvatarRenderer.class)
abstract class TripPlayerRendererMixin {
    @Inject(method="scale",at=@At("TAIL"))
    private void copimine$tripScale(AvatarRenderState state,PoseStack pose,CallbackInfo ci){
        float scale=TripVisuals.scale(state.id);
        if(scale!=1f)pose.scale(scale,scale,scale);
    }
    @Inject(method="getTextureLocation",at=@At("HEAD"),cancellable=true)
    private void copimine$tripTexture(AvatarRenderState state,CallbackInfoReturnable<Identifier> cir){
        var texture=TripVisuals.texture(state.id);
        if(texture!=null)cir.setReturnValue(texture);
    }
}