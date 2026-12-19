package me.copimine.fabric.event;

import java.util.List;
import net.minecraft.core.BlockPos;

/** Read-only bridge to the immutable structure of a package-private vault rib. */
public interface SealVaultRibCells {
    List<BlockPos> copimine$cells();
}
