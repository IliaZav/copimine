package me.copimine.fabric.dungeon.studio;
import me.copimine.fabric.dungeon.StudioClient;
import net.minecraft.client.gui.screens.Screen;import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="me.copimine.fabric.dungeon.BuilderScreen",remap=false)
abstract class BuilderStudioMixin extends Screen {
 protected BuilderStudioMixin(Component c){super(c);}
 @Inject(method="init",at=@At("TAIL"),require=1)
 private void openStudio(CallbackInfo ci){
   var g=me.copimine.client.StoneToolPanel.fit(width,height);
   // Above the existing panel on large screens; in compact mode the right header does not cover its title.
   addRenderableWidget(new me.copimine.client.StoneToolPanel.ToolButton(font,g.left()+g.width()-117,g.top()+3,108,18,"Маршруты и мобы",me.copimine.client.StoneToolPanel.GOLD,false,()->{
     onClose();StudioClient.command("studio");
   }));
 }
}
