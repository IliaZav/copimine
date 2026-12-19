package me.copimine.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import me.copimine.client.LastSealLimbRender;
import me.copimine.client.RiftStructures;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="me.copimine.client.RiftStructures$TentacleRenderer",remap=false)
abstract class LastSealLimbRendererMixin {
    @Inject(method="submit(Lme/copimine/client/RiftStructures$StructureState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at=@At("HEAD"),cancellable=true,require=1,allow=1,remap=false)
    private void copimineLastSealOnly(RiftStructures.StructureState state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera,CallbackInfo ci){
        if(LastSealLimbRender.submit(state,pose,collector))ci.cancel();
    }
}
