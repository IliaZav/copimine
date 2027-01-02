package me.copimine.fabric.anticheat.riftlingmixin;
import ac.grim.grimac.utils.data.interpolation.EntityInterpolations;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import me.copimine.fabric.anticheat.RiftlingTypeMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Supply native update cadence to Grim's ordinary stepped interpolation. */
@Mixin(value=EntityInterpolations.class,remap=false)
public abstract class RiftlingInterpolationMixin {
 @Inject(method="updateInterval",at=@At("HEAD"),cancellable=true,require=1,remap=false)
 private static void copimine$riftlingInterval(EntityType type,CallbackInfoReturnable<Integer> result){
  var row=RiftlingTypeMapping.geometry(type,ClientVersion.V_26_4);
  if(row!=null)result.setReturnValue(row.updateInterval());
 }
}
