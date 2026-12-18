package me.copimine.client.input;

import com.mojang.blaze3d.vertex.PoseStack;
import me.copimine.client.SiegeMunitionRenderer;
import me.copimine.fabric.SiegeArrowVisual;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces only an explicitly marked vanilla Wave 6 arrow; all other renderers run untouched. */
@Mixin(ArrowRenderer.class)
abstract class SiegeArrowRendererMixin {
    @Inject(method="extractRenderState(Lnet/minecraft/world/entity/projectile/arrow/AbstractArrow;Lnet/minecraft/client/renderer/entity/state/ArrowRenderState;F)V",at=@At("TAIL"))
    private void copimine$extractArrow(AbstractArrow actor,ArrowRenderState state,float partial,CallbackInfo ci){
        var access=(SiegeMunitionRenderer.ArrowFrameAccess)state;
        if(!(actor instanceof Arrow arrow)){
            access.copimine$munitionFrame(null);return;
        }
        var style=SiegeArrowVisual.decode(arrow.getCustomName());
        access.copimine$munitionFrame(style==null?null:SiegeMunitionRenderer.extract(arrow,state,style,
                ((SiegeArrowGroundAccess)(Object)actor).copimine$grounded()));
    }

    @Inject(method="submit(Lnet/minecraft/client/renderer/entity/state/ArrowRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at=@At("HEAD"),cancellable=true)
    private void copimine$submitArrow(ArrowRenderState state,PoseStack pose,SubmitNodeCollector out,
                                      CameraRenderState camera,CallbackInfo ci){
        var result=((SiegeMunitionRenderer.ArrowFrameAccess)state).copimine$munitionFrame();
        if(result==null)return;
        SiegeMunitionRenderer.submitArrow(result,state,pose,out);
        ci.cancel();
    }
}
