package me.copimine.fabric.mixin;

import me.copimine.fabric.platform.PlayerSeatRenderTag;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
public abstract class PlayerSeatStateMixin implements PlayerSeatRenderTag {
    @Unique private boolean copimine$seatPresentation;
    @Override public void copimine$seatPresentation(boolean value) { copimine$seatPresentation=value; }
    @Override public boolean copimine$seatPresentation() { return copimine$seatPresentation; }
}
