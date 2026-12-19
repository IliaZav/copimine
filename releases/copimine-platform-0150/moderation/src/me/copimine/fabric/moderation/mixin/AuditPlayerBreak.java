package me.copimine.fabric.moderation.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.copimine.fabric.moderation.BlockAudit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import org.spongepowered.asm.mixin.*;

@Mixin(ServerPlayerGameMode.class)
abstract class AuditPlayerBreak {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;
    @WrapMethod(method="destroyBlock")
    private boolean copimineModeration$break(BlockPos at,Operation<Boolean> original){
        var scope=BlockAudit.playerBreak(level,player,at);
        boolean accepted=false;
        try{accepted=original.call(at);return accepted;}
        finally{BlockAudit.finish(scope,accepted);}
    }
}
