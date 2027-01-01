package me.copimine.fabric.moderation.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.copimine.fabric.moderation.BlockAudit;
import me.copimine.fabric.moderation.GriefRollbackEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ServerPlayerGameMode.class)
abstract class AuditPlayerBreak {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;

    @WrapMethod(method="destroyBlock")
    private boolean copimineModeration$break(BlockPos pos, Operation<Boolean> original) {
        var scope=BlockAudit.playerBreak(level,player,pos);
        var capture=GriefRollbackEngine.beginPlayerMutation(level,player,player.getMainHandItem(),pos,true);
        boolean result=false;
        try {
            result=original.call(pos);
            return result;
        } finally {
            try {
                GriefRollbackEngine.finishMutation(capture);
            } finally {
                BlockAudit.finish(scope,result);
            }
        }
    }

    @WrapMethod(method="useItemOn")
    private InteractionResult copimineModeration$useOn(ServerPlayer p, Level world, ItemStack held,
            InteractionHand hand, BlockHitResult hit, Operation<InteractionResult> original) {
        if (!(world instanceof ServerLevel lvl)) return original.call(p,world,held,hand,hit);
        var capture=GriefRollbackEngine.beginPlayerMutation(lvl,p,held,hit.getBlockPos(),false);
        try {
            return original.call(p,world,held,hand,hit);
        } finally {
            GriefRollbackEngine.finishMutation(capture);
        }
    }

    @WrapMethod(method="useItem")
    private InteractionResult copimineModeration$use(ServerPlayer p, Level world, ItemStack held,
            InteractionHand hand, Operation<InteractionResult> original) {
        if (!(world instanceof ServerLevel lvl)) return original.call(p,world,held,hand);
        var capture=GriefRollbackEngine.beginPlayerMutation(lvl,p,held,null,false);
        try {
            return original.call(p,world,held,hand);
        } finally {
            GriefRollbackEngine.finishMutation(capture);
        }
    }
}
