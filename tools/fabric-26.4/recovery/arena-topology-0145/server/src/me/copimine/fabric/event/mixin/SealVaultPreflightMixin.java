package me.copimine.fabric.event.mixin;

import me.copimine.fabric.event.BlockJournal;
import me.copimine.fabric.event.SealVaultRibCells;

import java.util.List;
import me.copimine.fabric.SealSceneFractureFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "me.copimine.fabric.event.SealVault", remap = false)
abstract class SealVaultPreflightMixin {
    @Shadow @Final private List<?> ribs;
    @Shadow private int broken;

    @Inject(method = "breakTo", at = @At("HEAD"), require = 1)
    private void copimine$verifyLoadedOwnership(ServerLevel world, BlockJournal journal, int count,
        boolean cues, CallbackInfoReturnable<List<SealSceneFractureFrame.Anchor>> result) {
        // Do not advance the old broken counter, read chunks, or peel ANY cell unless the batch's
        // spatial and journal boundary is known. The existing caller routes this to Rift recovery.
        int end = Math.min(count, ribs.size());
        for (int i = broken; i < end; i++) {
            for (BlockPos pos : ((SealVaultRibCells) ribs.get(i)).copimine$cells()) {
                if (!world.hasChunkAt(pos) || world.isOutsideBuildHeight(pos)
                    || !world.getWorldBorder().isWithinBounds(pos) || !journal.owns(world, pos)) {
                    throw new IllegalStateException("Rift vault fracture batch outside loaded journal");
                }
            }
        }
        // Actual peel still compares the recorded state and leaves replacement blocks intact.
    }
}
