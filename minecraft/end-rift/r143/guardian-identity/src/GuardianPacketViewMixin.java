package me.copimine.fabric.anticheat.riftlingmixin;
import org.spongepowered.asm.mixin.*;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import me.copimine.fabric.anticheat.GuardianPacketState;
@Mixin(PacketEntity.class)
abstract class GuardianPacketViewMixin implements GuardianPacketState.Access {
 @Unique private GuardianPacketState.State copimine$guardianView=GuardianPacketState.State.DEFAULT;
 @Override public GuardianPacketState.State copimine$guardianState(){return copimine$guardianView;}
 @Override public void copimine$guardianState(GuardianPacketState.State s){copimine$guardianView=s;}
}
