package me.copimine.client.hud.mixin;

import java.util.Map;
import java.util.UUID;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=BossHealthOverlay.class,remap=false)
public interface VanillaBossRowsAccessor {
    @Accessor(value="events",remap=false)
    Map<UUID,LerpingBossEvent> copimine$guardianRows();
}
