package me.copimine.client.brew.mixin;
import me.copimine.client.brew.WorkerMotion;import net.minecraft.client.model.animal.golem.CopperGolemModel;import net.minecraft.client.model.geom.ModelPart;import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(CopperGolemModel.class) abstract class WorkerModelMixin{
 @Shadow @Final private ModelPart leftArm;@Shadow @Final private ModelPart rightArm;@Shadow @Final private ModelPart head;@Shadow @Final private ModelPart body;
 @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/CopperGolemRenderState;)V",at=@At("TAIL"))
 private void cm$pose(CopperGolemRenderState s,CallbackInfo ci){WorkerMotion.pose(s,leftArm,rightArm,head,body);}
}
