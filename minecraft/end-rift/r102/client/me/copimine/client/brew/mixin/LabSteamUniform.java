package me.copimine.client.brew.mixin;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.resource.ResourceHandle;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import java.util.Map;
import me.copimine.client.brew.BrewSteamState;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.PostPass;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PostPass.class, remap = false)
public abstract class LabSteamUniform {
    @Shadow @Final
    private Map<String, GpuBuffer> customUniforms;

    @Unique private MappableRingBuffer cmBrew$ring;
    @Unique private GpuBuffer cmBrew$original;

    @Inject(method = "lambda$addToFrame$1", at = @At("HEAD"), require = 1)
    private void cmBrew$prepare(ResourceHandle<?> target, GpuBufferSlice ubo, Map<?, ?> tex, CallbackInfo ci) {
        if (!this.customUniforms.containsKey("CopiMineLabSteam")) return;
        if (this.cmBrew$original == null) {
            this.cmBrew$original = this.customUniforms.get("CopiMineLabSteam");
        }
        if (this.cmBrew$ring == null) {
            this.cmBrew$ring = new MappableRingBuffer(() -> "CopiMine lab steam haze", 130, 32);
        }
        GpuBuffer buf = this.cmBrew$ring.currentBuffer();
        try (GpuBufferSlice.MappedView view = buf.map(false, true)) {
            Std140Builder.intoBuffer(view.data())
                .putVec4(BrewSteamState.shaderDensity, BrewSteamState.shaderTime, BrewSteamState.industrialAir, 0f)
                .putVec4(BrewSteamState.shaderTintR, BrewSteamState.shaderTintG, BrewSteamState.shaderTintB, 1f);
        }
        this.customUniforms.put("CopiMineLabSteam", buf);
    }

    @Inject(method = "lambda$addToFrame$1", at = @At("TAIL"), require = 1)
    private void cmBrew$finish(ResourceHandle<?> target, GpuBufferSlice ubo, Map<?, ?> tex, CallbackInfo ci) {
        if (this.cmBrew$original != null && this.cmBrew$ring != null) {
            this.customUniforms.put("CopiMineLabSteam", this.cmBrew$original);
            this.cmBrew$ring.rotate();
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void cmBrew$close(CallbackInfo ci) {
        if (this.cmBrew$original != null) {
            this.customUniforms.put("CopiMineLabSteam", this.cmBrew$original);
        }
        if (this.cmBrew$ring != null) {
            this.cmBrew$ring.close();
            this.cmBrew$ring = null;
        }
        this.cmBrew$original = null;
    }
}
