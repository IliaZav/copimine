package me.copimine.fabric.dungeon.progression;
import me.copimine.fabric.dungeon.DungeonProgression;
import net.minecraft.world.entity.LivingEntity;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;
@Mixin(LivingEntity.class)
abstract class DungeonDamageMixin {
 @ModifyVariable(method="hurtServer",at=@At("HEAD"),argsOnly=true,ordinal=0)
 private float dungeonConfiguredDamage(float n,ServerLevel level,DamageSource src,float raw){
  return DungeonProgression.ownedDamage((LivingEntity)(Object)this,src,n);
 }
}
