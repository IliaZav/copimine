package me.copimine.fabric.mixin;

import me.copimine.fabric.event.PlayerProtection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gamerules.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(Player.class)
abstract class KeepInventoryMixin {
    @Redirect(method="dropEquipment",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;"))
    private Object copimine$keep(GameRules rules,GameRule<?> rule) {
        if(rule==GameRules.KEEP_INVENTORY && (Object)this instanceof ServerPlayer p && PlayerProtection.eligible(p)) {
            if(p.entityTags().contains(PlayerProtection.KEEP) || p.addTag(PlayerProtection.KEEP))return true;
        }
        return rules.get(rule);
    }

    @Redirect(method="getBaseExperienceReward",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;"))
    private Object copimine$keepXp(GameRules rules,GameRule<?> rule) {
        if(rule==GameRules.KEEP_INVENTORY && (Object)this instanceof ServerPlayer p
                && p.entityTags().contains(PlayerProtection.KEEP))return true;
        return rules.get(rule);
    }
}
