package me.copimine.client.input;

import me.copimine.client.SiegeMunitionRenderer;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ArrowRenderState.class)
abstract class SiegeArrowStateMixin implements SiegeMunitionRenderer.ArrowFrameAccess {
    @Unique private SiegeMunitionRenderer.ArrowFrame copimine$siegeMunitionFrame;
    @Override public void copimine$munitionFrame(SiegeMunitionRenderer.ArrowFrame frame){copimine$siegeMunitionFrame=frame;}
    @Override public SiegeMunitionRenderer.ArrowFrame copimine$munitionFrame(){return copimine$siegeMunitionFrame;}
}
