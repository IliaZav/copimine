package me.copimine.fabric.anticheat.riftlingmixin;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.nmsutil.BoundingBoxSize;
import me.copimine.fabric.anticheat.RiftlingTypeMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/**
 * Supply real base geometry for the exact native riftling. Grim applies its ordinary compensated
 * interpolation and synchronized SCALE afterward. No check, flag, packet or movement is skipped.
 */
@Mixin(value=BoundingBoxSize.class,remap=false)
public abstract class RiftlingDimensionsMixin {
 @Inject(method="getWidthMinusBaby",at=@At("HEAD"),cancellable=true,require=1,remap=false)
 private static void copimine$riftlingWidth(GrimPlayer player,PacketEntity entity,CallbackInfoReturnable<Float> result){
  var row=RiftlingTypeMapping.geometry(entity.getType(),player.getClientVersion());
  if(row!=null)result.setReturnValue(row.baseWidth());
 }
 @Inject(method="getHeightMinusBaby",at=@At("HEAD"),cancellable=true,require=1,remap=false)
 private static void copimine$riftlingHeight(GrimPlayer player,PacketEntity entity,CallbackInfoReturnable<Float> result){
  var row=RiftlingTypeMapping.geometry(entity.getType(),player.getClientVersion());
  if(row!=null)result.setReturnValue(row.baseHeight());
 }
}
