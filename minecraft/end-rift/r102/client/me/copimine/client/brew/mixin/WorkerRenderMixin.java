package me.copimine.client.brew.mixin;
import me.copimine.client.brew.WorkerMotion;import net.minecraft.client.renderer.entity.CopperGolemRenderer;import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;import net.minecraft.world.entity.animal.golem.CopperGolem;import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(CopperGolemRenderer.class) abstract class WorkerRenderMixin{
 @SuppressWarnings("unchecked")
 @Inject(method="<init>",at=@At("TAIL"))private void cm$soot(net.minecraft.client.renderer.entity.EntityRendererProvider.Context c,CallbackInfo ci){
   var parent=(net.minecraft.client.renderer.entity.RenderLayerParent<CopperGolemRenderState,net.minecraft.client.model.animal.golem.CopperGolemModel>)(Object)this;
   ((WorkerLayerAccess)(Object)this).cm$addWorkerLayer(new me.copimine.client.brew.WorkerSootLayer(parent));
 }
 @Inject(method="extractRenderState(Lnet/minecraft/world/entity/animal/golem/CopperGolem;Lnet/minecraft/client/renderer/entity/state/CopperGolemRenderState;F)V",at=@At("TAIL"))
 private void cm$work(CopperGolem g,CopperGolemRenderState s,float partial,CallbackInfo ci){WorkerMotion.extract(g,s,partial);me.copimine.client.brew.WorkerSootLayer.extract(g,s);}
}
