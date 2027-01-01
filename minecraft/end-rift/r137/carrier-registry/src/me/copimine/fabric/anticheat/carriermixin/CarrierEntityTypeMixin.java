package me.copimine.fabric.anticheat.carriermixin;
import com.github.retrooper.packetevents.protocol.entity.type.*;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import me.copimine.fabric.anticheat.CarrierRegistrySnapshot;
import me.copimine.fabric.anticheat.CarrierTypeMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Native carrier lookup only; normal vanilla and all other custom entries untouched. */
@Mixin(value=EntityTypes.class,remap=false)
public abstract class CarrierEntityTypeMixin {
 @Inject(method="getById",at=@At("RETURN"),cancellable=true,require=1,remap=false)
 private static void copimine$carrierById(ClientVersion version,int id,CallbackInfoReturnable<EntityType> result){
  var row=CarrierRegistrySnapshot.current();
  if(result.getReturnValue()==null&&row!=null&&version==ClientVersion.V_26_4&&row.rawId()==id)
   result.setReturnValue(CarrierTypeMapping.type());
 }
 @Inject(method="getByName",at=@At("RETURN"),cancellable=true,require=1,remap=false)
 private static void copimine$carrierByName(String name,CallbackInfoReturnable<EntityType> result){
  if(result.getReturnValue()==null&&CarrierRegistrySnapshot.NAME.equals(name))result.setReturnValue(CarrierTypeMapping.type());
 }
}
