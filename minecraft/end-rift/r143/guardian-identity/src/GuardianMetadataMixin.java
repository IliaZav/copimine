package me.copimine.fabric.anticheat.riftlingmixin;
import java.util.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.latency.CompensatedEntities;
import me.copimine.fabric.anticheat.GuardianPacketState;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
/** Invoked only after Grim applies the real deferred entity metadata update. */
@Mixin(CompensatedEntities.class)
abstract class GuardianMetadataMixin {
 @Shadow public abstract PacketEntity getEntity(int id);
 @Inject(method="updateEntityMetadata",at=@At("TAIL"))
 private void copimine$mirrorGuardian(int id,List<EntityData<?>> data,CallbackInfo ci){
  GuardianPacketState.applied(getEntity(id),data);
 }
}
