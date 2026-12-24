package me.copimine.fabric.dungeon.progression;
import me.copimine.fabric.dungeon.DungeonProgression;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(Projectile.class)
abstract class DungeonProjectileMixin {
 @Inject(method="canHitEntity",at=@At("HEAD"),cancellable=true)
 private void dungeonTarget(Entity victim,CallbackInfoReturnable<Boolean> ci){
  if(!DungeonProgression.allowedProjectile((Entity)(Object)this,victim))ci.setReturnValue(false);
 }
}
