package me.copimine.client.input;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Reuse the game's own legacy arm/leg conversion and opaque base-layer handling. */
@Mixin(SkinTextureDownloader.class)
public interface SiteSkinLegacyInvoker {
    @Invoker("processLegacySkin")
    static NativeImage copimine$legacy(NativeImage pixels, String name) {
        throw new AssertionError("Minecraft skin conversion invoker not transformed");
    }
}
