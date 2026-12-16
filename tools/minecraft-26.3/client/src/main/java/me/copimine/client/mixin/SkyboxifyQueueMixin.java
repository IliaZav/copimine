package me.copimine.client.mixin;

import java.util.List;
import me.copimine.client.SkyFrameQueue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Pseudo
@Mixin(targets = "btw.lowercase.skyboxify.skybox.renderer.FeatureRenderer", remap = false)
public abstract class SkyboxifyQueueMixin implements SkyFrameQueue {
    @Shadow @Final protected List<?> submits;
    @Unique private long copimine$skipped;
    @Unique private long copimine$nextLog;

    @Override public void copimine$beginSky() {
        int stale = SkyFrameQueue.discardPrevious(submits);
        if (stale == 0) return;
        copimine$skipped += stale;
        if (copimine$skipped >= 128 && System.currentTimeMillis() >= copimine$nextLog) {
            org.slf4j.LoggerFactory.getLogger("CopiMine").warn(
                    "SKY_FRAME_BACKLOG prevented={} previousLayers={}", copimine$skipped, stale);
            copimine$nextLog = System.currentTimeMillis()+30000;
            copimine$skipped = 0;
        }
    }
}
