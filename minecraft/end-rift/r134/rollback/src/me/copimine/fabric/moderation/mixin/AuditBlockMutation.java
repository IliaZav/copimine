package me.copimine.fabric.moderation.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.copimine.fabric.moderation.BlockAudit;
import me.copimine.fabric.moderation.GriefRollbackEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Level.class)
abstract class AuditBlockMutation {
    @WrapMethod(method="setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z")
    private boolean copimineModeration$observe(BlockPos pos, BlockState state, int flags, int recursion, Operation<Boolean> original) {
        if (!((Object)this instanceof ServerLevel level)) return original.call(pos,state,flags,recursion);
        GriefRollbackEngine.captureMutation(level,pos);
        BlockState before=BlockAudit.observe(level,pos);
        try {
            return original.call(pos,state,flags,recursion);
        } finally {
            BlockAudit.observed(level,pos,before);
        }
    }
}
