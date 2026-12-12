package me.copimine.client.mixin;

import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep the original instance ID for server stop packets and fog gain. Only
 * substitute the sample bank, falling back to the pack if audio is missing. */
@Mixin(SoundManager.class)
public abstract class RiftScoreMixin {
    @Shadow public abstract WeighedSoundEvents getSoundEvent(Identifier id);

    @Inject(method = "getSoundEvent", at = @At("HEAD"), cancellable = true)
    private void copimine$score(Identifier id, CallbackInfoReturnable<WeighedSoundEvents> result) {
        if (id == null || !"copimine".equals(id.getNamespace()) || !id.getPath().startsWith("end_rift/")) return;
        String key = id.getPath().substring("end_rift/".length());
        if (!key.startsWith("wave_") && !key.startsWith("boss_")) return;
        var replacement = getSoundEvent(Identifier.fromNamespaceAndPath("copimineclient", "score/" + key));
        if (replacement != null) result.setReturnValue(replacement);
    }
}
