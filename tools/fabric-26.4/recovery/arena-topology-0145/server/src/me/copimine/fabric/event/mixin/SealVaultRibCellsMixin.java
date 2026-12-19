package me.copimine.fabric.event.mixin;

import java.util.List;
import me.copimine.fabric.event.SealVaultRibCells;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "me.copimine.fabric.event.SealVault$Rib", remap = false)
abstract class SealVaultRibCellsMixin implements SealVaultRibCells {
    @Shadow public abstract List<BlockPos> blocks();

    @Override public List<BlockPos> copimine$cells() { return blocks(); }
}
