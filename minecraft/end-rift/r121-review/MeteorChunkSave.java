package me.copimine.fabric.meteor;import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.gen.Invoker;import net.minecraft.server.level.ChunkMap;import net.minecraft.world.level.chunk.ChunkAccess;
@Mixin(ChunkMap.class) public interface MeteorChunkSave{@Invoker("save") boolean pool$save(ChunkAccess c);}
