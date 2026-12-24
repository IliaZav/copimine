package me.copimine.fabric.dungeon.progression;
import net.minecraft.world.entity.LivingEntity;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(LivingEntity.class)
abstract class DungeonLootMixin {
 @Inject(method="dropAllDeathLoot",at=@At("HEAD"),cancellable=true)
 private void noExtraLoot(ServerLevel w,DamageSource source,CallbackInfo ci){
   if(((LivingEntity)(Object)this).entityTags().contains("copimine.dungeon.progression.owned"))ci.cancel();
 }
}
