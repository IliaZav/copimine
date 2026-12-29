package me.copimine.fabric.r106mixin;

import me.copimine.fabric.anticheat.SupremeAdmins;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanList;
import net.minecraft.server.players.UserBanListEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Guarantees Supreme Admins can NEVER be added to or treated as banned by UserBanList. */
@Mixin(UserBanList.class)
public abstract class SupremeAdminBanGuardMixin {
    @Inject(method = "add(Lnet/minecraft/server/players/UserBanListEntry;)Z", at = @At("HEAD"), cancellable = true)
    private void copimine$blockSupremeBan(UserBanListEntry entry, CallbackInfoReturnable<Boolean> cir) {
        if (entry != null && SupremeAdmins.isSupreme(entry.getUser())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isBanned(Lnet/minecraft/server/players/NameAndId;)Z", at = @At("HEAD"), cancellable = true)
    private void copimine$neverBannedSupreme(NameAndId user, CallbackInfoReturnable<Boolean> cir) {
        if (SupremeAdmins.isSupreme(user)) {
            cir.setReturnValue(false);
        }
    }
}
