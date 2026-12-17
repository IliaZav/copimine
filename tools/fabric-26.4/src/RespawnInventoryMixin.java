package me.copimine.fabric.mixin;

import me.copimine.fabric.event.PlayerProtection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gamerules.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class RespawnInventoryMixin {
    @Redirect(method="restoreFrom",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;"))
    private Object copimine$restore(GameRules rules,GameRule<?> rule,ServerPlayer old,boolean alive) {
        if(rule==GameRules.KEEP_INVENTORY && old.entityTags().contains(PlayerProtection.KEEP))return true;
        return rules.get(rule);
    }

    @Inject(method="restoreFrom",at=@At("RETURN"))
    private void copimine$clear(ServerPlayer old,boolean alive,CallbackInfo ci) {
        old.removeTag(PlayerProtection.KEEP);
        ((ServerPlayer)(Object)this).removeTag(PlayerProtection.KEEP);
    }
}
