package me.copimine.fabric.anticheat.riftlingmixin;
import com.github.retrooper.packetevents.protocol.entity.type.*;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import me.copimine.fabric.anticheat.RiftlingTypeMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(value=EntityTypes.class,remap=false)
public abstract class RiftlingEntityTypeMixin {
 @Inject(method="getById",at=@At("RETURN"),cancellable=true,require=1,remap=false)
 private static void copimine$riftlingById(ClientVersion version,int id,CallbackInfoReturnable<EntityType> result){
  if(result.getReturnValue()!=null)return;var t=RiftlingTypeMapping.byId(version,id);if(t!=null)result.setReturnValue(t);
 }
 @Inject(method="getByName",at=@At("RETURN"),cancellable=true,require=1,remap=false)
 private static void copimine$riftlingByName(String name,CallbackInfoReturnable<EntityType> result){
  if(result.getReturnValue()!=null)return;var t=RiftlingTypeMapping.byName(name);if(t!=null)result.setReturnValue(t);
 }
}
