package me.copimine.client.input;

import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractArrow.class)
public interface SiegeArrowGroundAccess {
    @Invoker("isInGround") boolean copimine$grounded();
}
