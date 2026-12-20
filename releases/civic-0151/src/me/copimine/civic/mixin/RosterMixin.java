package me.copimine.civic.mixin;
import me.copimine.fabric.election.CivicRoles;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
abstract class RosterMixin {
    @Inject(method="getTabListDisplayName", at=@At("HEAD"), cancellable=true)
    private void civicName(CallbackInfoReturnable<Component> result) {
        ServerPlayer player=(ServerPlayer)(Object)this;
        if (CivicRoles.ready(player)) result.setReturnValue(CivicRoles.name(player));
    }

    @Inject(method="getTabListOrder", at=@At("HEAD"), cancellable=true)
    private void civicOrder(CallbackInfoReturnable<Integer> result) {
        ServerPlayer player=(ServerPlayer)(Object)this;
        if (CivicRoles.ready(player)) result.setReturnValue(CivicRoles.rank(player));
    }
}
