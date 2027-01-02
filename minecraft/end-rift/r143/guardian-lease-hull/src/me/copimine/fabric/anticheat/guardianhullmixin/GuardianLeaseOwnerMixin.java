package me.copimine.fabric.anticheat.guardianhullmixin;
import ac.grim.grimac.player.GrimPlayer;
import me.copimine.fabric.anticheat.GuardianLeaseAccess;
import me.copimine.fabric.anticheat.GuardianLeaseState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
@Mixin(value=GrimPlayer.class,remap=false)
public abstract class GuardianLeaseOwnerMixin implements GuardianLeaseAccess {
    @Unique private final GuardianLeaseState copimine$bodyLease=new GuardianLeaseState();
    @Override public GuardianLeaseState copimine$guardianLease(){return copimine$bodyLease;}
}
