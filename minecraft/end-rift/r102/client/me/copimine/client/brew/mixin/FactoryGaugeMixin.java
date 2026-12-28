package me.copimine.client.brew.mixin;
import net.minecraft.client.renderer.entity.ItemFrameRenderer;import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;import net.minecraft.world.entity.decoration.ItemFrame;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ItemFrameRenderer.class) abstract class FactoryGaugeMixin{
 @Inject(method="extractRenderState(Lnet/minecraft/world/entity/decoration/ItemFrame;Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;F)V",at=@At("TAIL"))
 private void copimine$facade(ItemFrame entity,ItemFrameRenderState out,float delta,CallbackInfo cb){if(me.copimine.client.brew.FactorySkin.gauge(entity.getId())){out.isInvisible=true;out.item.clear();out.frameModel.clear();out.mapId=null;}}
}