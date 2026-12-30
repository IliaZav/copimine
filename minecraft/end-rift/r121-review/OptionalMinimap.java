package me.copimine.fabric.packmixin;
import me.copimine.client.*;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Optional client-only integration: never modifies JourneyMap settings or installs the mod. */
@Pseudo @Mixin(targets="journeymap.client.ui.UIManager",remap=false)
public abstract class OptionalMinimap {
 @Inject(method="drawMiniMap(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",at=@At("HEAD"),cancellable=true,require=0,remap=false)
 private void copimine$hideInOwnedShot(net.minecraft.client.gui.GuiGraphicsExtractor graphics,CallbackInfo ci){
  if(SealSceneCamera.hideHud()||SceneFraming.tookVictoryView())ci.cancel();
 }
}
