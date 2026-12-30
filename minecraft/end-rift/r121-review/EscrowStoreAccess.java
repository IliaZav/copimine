package me.copimine.fabric.packmixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.PlayerDataStorage;
@Mixin(PlayerList.class)
public interface EscrowStoreAccess {
 @Accessor("playerIo") PlayerDataStorage copimine$escrowPlayerStore();
}
