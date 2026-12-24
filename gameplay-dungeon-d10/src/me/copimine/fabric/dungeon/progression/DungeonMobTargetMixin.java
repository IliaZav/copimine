package me.copimine.fabric.dungeon.progression;
import me.copimine.fabric.dungeon.DungeonProgression;
import net.minecraft.world.entity.*;import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(Mob.class)
abstract class DungeonMobTargetMixin {
 @Inject(method="canAttack",at=@At("HEAD"),cancellable=true)
 private void onlyParty(LivingEntity victim,CallbackInfoReturnable<Boolean> ci){
  if(!DungeonProgression.allowedDungeonTarget((Entity)(Object)this,victim))ci.setReturnValue(false);
 }
}
