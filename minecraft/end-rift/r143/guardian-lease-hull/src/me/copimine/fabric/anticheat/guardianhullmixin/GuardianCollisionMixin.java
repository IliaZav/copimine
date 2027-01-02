package me.copimine.fabric.anticheat.guardianhullmixin;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.nmsutil.Collisions;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import me.copimine.fabric.anticheat.GuardianHardHull;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(value=Collisions.class,remap=false)
public abstract class GuardianCollisionMixin {
    @Inject(method="getCollisionBoxes",at=@At("HEAD"),cancellable=true)
    private static void copimine$guardianHardBody(GrimPlayer p,SimpleCollisionBox query,List<SimpleCollisionBox> boxes,boolean queryOnly,CallbackInfoReturnable<Boolean> cir){
        if(GuardianHardHull.add(p,query,boxes,queryOnly))cir.setReturnValue(true);
    }
}
