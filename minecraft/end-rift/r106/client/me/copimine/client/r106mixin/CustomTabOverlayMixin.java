package me.copimine.client.r106mixin;

import java.util.List;
import me.copimine.client.CustomTabOverlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the vanilla TAB overlay with CopiMine's branded server panel when connected to CopiMine. */
@Mixin(PlayerTabOverlay.class)
public abstract class CustomTabOverlayMixin {
    @Shadow
    protected abstract List<PlayerInfo> getPlayerInfos();

    @Inject(
        method = "extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void copimine$renderCustomTab(GuiGraphicsExtractor g, int width, Scoreboard scoreboard,
                                          Objective objective, CallbackInfo ci) {
        if (!CustomTabOverlay.hasServerStatus()) {
            return;
        }
        CustomTabOverlay.render((PlayerTabOverlay) (Object) this, g, width, this.getPlayerInfos());
        ci.cancel();
    }
}
