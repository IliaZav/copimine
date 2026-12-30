package me.copimine.fabric.ambient;
import me.copimine.fabric.event.ArenaAmbient;import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;import net.minecraft.world.DifficultyInstance;import net.minecraft.world.entity.*;import net.minecraft.world.level.*;import net.minecraft.world.level.biome.MobSpawnSettings;import net.minecraft.world.level.chunk.ChunkGenerator;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(NaturalSpawner.class) abstract class ScopedSpawns {
 @Inject(method="isValidSpawnPostitionForType",at=@At("HEAD"),cancellable=true)
 private static void cm$at(ServerLevel w,MobCategory cat,StructureManager structures,ChunkGenerator terrain,MobSpawnSettings.SpawnerData species,BlockPos.MutableBlockPos pos,double dist,CallbackInfoReturnable<Boolean> ci){if(ArenaAmbient.blocked(w,pos))ci.setReturnValue(false);}
}
@Mixin(Mob.class) abstract class AmbientOrigin{
 @Inject(method="finalizeSpawn",at=@At("RETURN"))
 private void cm$born(ServerLevelAccessor w,DifficultyInstance difficulty,EntitySpawnReason reason,SpawnGroupData group,CallbackInfoReturnable<SpawnGroupData> ci){ArenaAmbient.born((Mob)(Object)this,reason);}
}