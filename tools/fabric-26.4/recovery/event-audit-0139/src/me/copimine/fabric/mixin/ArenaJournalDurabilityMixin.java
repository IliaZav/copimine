package me.copimine.fabric.mixin;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import me.copimine.fabric.event.BlockJournal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

/**
 * Do not retire a journal until the restored blocks are durable.
 * The original recovery code still owns parsing, validation and which blocks may change.
 */
@Mixin(BlockJournal.class)
abstract class ArenaJournalDurabilityMixin {
    @Inject(method="recoverAir", at=@At(value="INVOKE", target="Ljava/nio/file/Files;delete(Ljava/nio/file/Path;)V"),
            locals=LocalCapture.CAPTURE_FAILHARD, require=1, allow=1)
    private static void copimine$persistArenaThenForget(ServerLevel world, Path path, CallbackInfo ci,
            List<String> validatedLines, LinkedHashMap<BlockPos, Block> validatedCells) {
        if (validatedCells.isEmpty()) return;
        if (!world.getServer().isSameThread() || world.noSave()) {
            throw new IllegalStateException("Rift arena journal retained: world saves are unavailable");
        }
        try {
            var source=world.getChunkSource();
            var map=source.chunkMap;
            var chunks=new LinkedHashMap<ChunkPos, LevelChunk>();
            for (BlockPos cell : validatedCells.keySet()) {
                int x=SectionPos.blockToSectionCoord(cell.getX());
                int z=SectionPos.blockToSectionCoord(cell.getZ());
                var pos=new ChunkPos(x,z);
                if (chunks.containsKey(pos)) continue;
                var chunk=source.getChunkNow(x,z);
                if (chunk==null) throw new IllegalStateException("Rift arena journal retained: a recorded chunk is not loaded");
                chunks.put(pos,chunk);
            }
            // Prevent an older already queued asynchronous snapshot from becoming the last write.
            copimine$journalAwait(map.synchronize(false));
            var writes=new ArrayList<CompletableFuture<Void>>(chunks.size());
            for (var entry : chunks.entrySet()) {
                var snapshot=SerializableChunkData.copyOf(world,entry.getValue());
                writes.add(map.write(entry.getKey(),snapshot::write));
            }
            copimine$journalAwait(CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new)));
            // Flush the actual region files. Do not flush unrelated levels or player inventories.
            copimine$journalAwait(map.synchronize(true));
        } catch (CompletionException failure) {
            // RiftService converts this into recovery-required without deleting the original journal.
            throw new IllegalStateException("Rift arena journal retained: restored chunks did not reach storage",failure);
        }
    }

    @Unique
    private static void copimine$journalAwait(CompletableFuture<Void> task) {
        task.orTimeout(10,TimeUnit.SECONDS).join();
    }
}
