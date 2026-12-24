package me.copimine.waves.echoeyes.mixin;
import me.copimine.waves.echoeyes.*;
import net.minecraft.client.model.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentClientInfo.LayerType;
import net.minecraft.resources.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(EquipmentLayerRenderer.class)
abstract class EchoArmorInk {
 @SuppressWarnings({"rawtypes","unchecked"})
 @Inject(method="renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)I",at=@At("RETURN"))
 private void vii$coat(LayerType t,ResourceKey<EquipmentAsset> key,Model<?> model,Object state,ItemStack item,PoseStack pose,SubmitNodeCollector out,int light,Identifier tex,int outline,int initialOrder,CallbackInfoReturnable<Integer> ci){
  if(!(state instanceof HumanoidRenderState s)||!(model instanceof HumanoidModel<?> a))return;
  float g=EchoArmorForm.progress(a,s);if(g>=1)return;
  out.order(ci.getReturnValue()+1).submitModel((Model)a,s,pose,RenderTypes.entityCutoutZOffset(EchoMaterial.armor(g),false),light,OverlayTexture.NO_OVERLAY,-1);
 }
}
