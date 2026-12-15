package me.copimine.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import java.util.HashMap;
import java.util.Map;
import me.copimine.client.ClientBridgeProtocol;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.DynamicGpuData.Transform;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla remembers only the last transform. Interleaved materials can alternate
 * the same uniforms many times. Never share slices between GPU frames. */
@Mixin(DynamicGpuData.class)
public abstract class RiftTransformMixin {
    @Unique private final Map<Transform, GpuBufferSlice> copimine$slices = new HashMap<>();
    @Unique private int copimine$calls;
    @Unique private int copimine$misses;
    @Unique private GpuBufferSlice copimine$culled;
    @Unique private boolean copimine$writingFallback;
    @Unique private boolean copimine$rift;
    @Unique private long copimine$nextReport;

    @Inject(method = "reset", at = @At("HEAD"))
    private void copimine$reset(CallbackInfo ci) {
        copimine$slices.clear();
        copimine$calls = 0;
        copimine$misses = 0;
        copimine$culled = null;
        copimine$rift = false;
    }

    @Inject(method = "writeTransform(Lnet/minecraft/client/renderer/DynamicGpuData$Transform;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;", at = @At("HEAD"), cancellable = true)
    private void copimine$lookup(Transform value, CallbackInfoReturnable<GpuBufferSlice> ci) {
        if (copimine$writingFallback) return;
        if (++copimine$calls == 128) {
            var state = ClientBridgeProtocol.endEventState();
            copimine$rift = me.copimine.client.EchoVanillaRenderer.hasProjectedEcho()
                    || state.hasActiveBossBar() || !state.eventVisualEntityIds().isEmpty();
        }
        if (!copimine$rift) return;
        if (copimine$calls == 1024 && System.currentTimeMillis() >= copimine$nextReport) {
            copimine$nextReport = System.currentTimeMillis() + 30000;
            org.slf4j.LoggerFactory.getLogger("CopiMine").warn(
                    "RIFT_FRAME_PRESSURE calls=1024 cached=" + copimine$slices.size(),
                    new Throwable("Dynamic transform producer"));
        }
        var slice = copimine$slices.get(value);
        if (slice != null) {
            ci.setReturnValue(slice);
            return;
        }
        // Pathological frame only. Reuse one valid frame-local uniform with all
        // vertices collapsed to a single point instead of growing the GPU arena.
        if (++copimine$misses <= 1920) return;
        if (copimine$culled == null) {
            copimine$writingFallback = true;
            try {
                copimine$culled = ((DynamicGpuData)(Object)this).writeTransform(new Transform(
                        new Matrix4f().translation(0,0,-1).scale(0F), new Vector4f(), new Vector3f(), new Matrix4f()));
            } finally {
                copimine$writingFallback = false;
            }
        }
        ci.setReturnValue(copimine$culled);
    }

    @Inject(method = "writeTransform(Lnet/minecraft/client/renderer/DynamicGpuData$Transform;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;", at = @At("RETURN"))
    private void copimine$remember(Transform value, CallbackInfoReturnable<GpuBufferSlice> ci) {
        if (copimine$writingFallback || !copimine$rift || copimine$misses > 1920 || copimine$slices.size() >= 512) return;
        // JOML components may be mutable, even inside a record.
        Transform key = new Transform(new Matrix4f(value.modelView()), new Vector4f(value.colorModulator()),
                new Vector3f(value.modelOffset()), new Matrix4f(value.textureMatrix()));
        copimine$slices.put(key, ci.getReturnValue());
    }
}
