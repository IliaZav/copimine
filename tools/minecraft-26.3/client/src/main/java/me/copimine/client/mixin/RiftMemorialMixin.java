package me.copimine.client.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class RiftMemorialMixin {
    @Shadow public abstract Identifier getTextureLocation(LivingEntityRenderState state);
    @Unique private static boolean copimine$winner(LivingEntityRenderState state) {
        return state.entityType == EntityTypes.MANNEQUIN && !state.isInvisible
                && state.nameTag != null && state.nameTag.getString().contains("◈ ");
    }

    @Inject(method="getModelTint", at=@At("RETURN"), cancellable=true)
    private void copimine$stoneTint(LivingEntityRenderState state, CallbackInfoReturnable<Integer> result) {
        if (copimine$winner(state)) result.setReturnValue(0xABB9EFFF);
    }

    @Inject(method="getRenderType", at=@At("RETURN"), cancellable=true)
    private void copimine$glass(LivingEntityRenderState state, boolean visible, boolean translucent, boolean glowing,
                               CallbackInfoReturnable<RenderType> result) {
        if (visible && copimine$winner(state))
            result.setReturnValue(RenderTypes.entityTranslucent(getTextureLocation(state)));
    }
}
