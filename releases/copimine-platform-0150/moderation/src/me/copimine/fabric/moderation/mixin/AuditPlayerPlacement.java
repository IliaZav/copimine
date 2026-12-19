package me.copimine.fabric.moderation.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.copimine.fabric.moderation.BlockAudit;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BlockItem.class)
abstract class AuditPlayerPlacement {
    @WrapMethod(method="place")
    private InteractionResult copimineModeration$place(BlockPlaceContext context,Operation<InteractionResult> original){
        if(!(context.getLevel() instanceof ServerLevel level)||!(context.getPlayer() instanceof ServerPlayer player))
            return original.call(context);
        var scope=BlockAudit.playerPlace(level,player);
        boolean accepted=false;
        try{var result=original.call(context);accepted=result.consumesAction();return result;}
        finally{BlockAudit.finish(scope,accepted);}
    }
    @WrapMethod(method="placeBlock")
    private boolean copimineModeration$position(BlockPlaceContext context,BlockState state,Operation<Boolean> original) {
        if(context.getLevel() instanceof ServerLevel level)BlockAudit.select(level,context.getClickedPos());
        return original.call(context,state);
    }
}
