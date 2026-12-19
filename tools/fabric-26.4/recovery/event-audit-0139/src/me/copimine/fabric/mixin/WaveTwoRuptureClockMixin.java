package me.copimine.fabric.mixin;

import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Observer rupture packets, lift, burst and cleanup use the same world clock. */
@Mixin(targets="me.copimine.fabric.event.WaveTwoSpectres")
abstract class WaveTwoRuptureClockMixin {
    @Shadow private ServerLevel level;

    @ModifyVariable(method="defeated(Lme/copimine/fabric/RiftMobs$Riftling;JLjava/util/List;)V",
        at=@At("HEAD"),ordinal=0,argsOnly=true,require=1,allow=1)
    private long copimine$ruptureWorldStart(long eventTick) {
        return level==null ? eventTick : level.getGameTime();
    }

    @ModifyVariable(method="updateRuptures(JLjava/util/List;)V",
        at=@At("HEAD"),ordinal=0,argsOnly=true,require=1,allow=1)
    private long copimine$ruptureWorldAdvance(long eventTick) {
        return level==null ? eventTick : level.getGameTime();
    }
}
