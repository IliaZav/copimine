package me.copimine.civic.mixin;

import me.copimine.fabric.SiegeEncounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(SiegeEncounter.class)
public interface DiagnosticSiege {
    @Invoker("raise") boolean civicRaise(int stage);
}
