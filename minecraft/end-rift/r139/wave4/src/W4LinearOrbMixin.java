package me.copimine.w4.clientmixin;
import me.copimine.fabric.event.ObeliskBallMotion;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractHurtingProjectile.class)
public abstract class W4LinearOrbMixin {
    @Inject(method="tick",at=@At("HEAD"),cancellable=true,require=1)
    private void copimine$predictLinearReturn(CallbackInfo ci){if(ObeliskBallMotion.clientStep(this))ci.cancel();}
}
