package me.copimine.client.r106mixin;

import me.copimine.client.EventMusicClient;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.sounds.Music;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps vanilla Minecraft background music silent while CopiMine's End Rift soundtrack is playing. */
@Mixin(MusicManager.class)
public abstract class EventMusicVanillaGuardMixin {
    @Inject(method = "startPlaying(Lnet/minecraft/sounds/Music;)V", at = @At("HEAD"), cancellable = true)
    private void copimine$blockVanillaMusic(Music music, CallbackInfo ci) {
        if (EventMusicClient.isEventMusicPlaying()) {
            ci.cancel();
        }
    }
}
