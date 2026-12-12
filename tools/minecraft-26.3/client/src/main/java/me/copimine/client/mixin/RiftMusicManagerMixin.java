package me.copimine.client.mixin;

import me.copimine.client.WaveMusicMix;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MusicManager.class)
public abstract class RiftMusicManagerMixin {
    @Shadow public abstract void stopPlaying();
    @Unique private boolean copimine$held;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void copimine$holdVanilla(CallbackInfo ci) {
        boolean hold = WaveMusicMix.scoreActive();
        if (hold && !copimine$held) stopPlaying();
        copimine$held = hold;
        if (hold) ci.cancel();
    }
}
