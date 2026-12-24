package me.copimine.fabric.dungeon.progression;
import net.minecraft.world.entity.Entity;import net.minecraft.world.entity.monster.warden.Warden;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(Warden.class)
abstract class DungeonDarknessMixin {
 @Inject(method="canTargetEntity",at=@At("HEAD"),cancellable=true)
 private void dungeonTarget(Entity victim,CallbackInfoReturnable<Boolean> ci){
   if(!me.copimine.fabric.dungeon.DungeonProgression.allowedDungeonTarget((Entity)(Object)this,victim))ci.setReturnValue(false);
 }
 @Inject(method="applyDarknessAround",at=@At("HEAD"),cancellable=true)
 private static void notOutsideDungeon(ServerLevel level,Vec3 at,Entity actor,int ticks,CallbackInfo ci){
  if(actor!=null&&actor.entityTags().contains("copimine.dungeon.progression.owned")){me.copimine.fabric.dungeon.DungeonProgression.dungeonDarkness(actor,at,ticks);ci.cancel();}
 }
}
