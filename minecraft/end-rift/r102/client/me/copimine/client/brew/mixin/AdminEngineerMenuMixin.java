package me.copimine.client.brew.mixin;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.gen.Invoker;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** One action in an unused slot of Services > In-game services > Blocks. No upstream menu replacement. */
@Mixin(targets="me.copimine.client.AdminScreen",remap=false) abstract class AdminEngineerMenuMixin{
 @Shadow private int servicePage;
 @Invoker("action") abstract void cm$engineeringAction(int n,int top,String label,String command);
 @Inject(method="services",at=@At("TAIL"),require=1) private void cm$engineer(CallbackInfo ci){if(servicePage==3)cm$engineeringAction(4,103,"Инженерный визир","cmbrew engineer");}
}
