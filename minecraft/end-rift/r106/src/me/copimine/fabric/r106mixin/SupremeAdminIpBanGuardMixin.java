package me.copimine.fabric.r106mixin;

import me.copimine.fabric.anticheat.SupremeAdmins;
import net.minecraft.server.players.IpBanList;
import net.minecraft.server.players.IpBanListEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Prevents IP-banning a Supreme Admin's active IP address. */
@Mixin(IpBanList.class)
public abstract class SupremeAdminIpBanGuardMixin {
    @Inject(method = "add(Lnet/minecraft/server/players/IpBanListEntry;)Z", at = @At("HEAD"), cancellable = true)
    private void copimine$blockSupremeIpBan(IpBanListEntry entry, CallbackInfoReturnable<Boolean> cir) {
        if (entry != null && SupremeAdmins.isProtectedIp(entry.getUser())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isBanned(Ljava/lang/String;)Z", at = @At("HEAD"), cancellable = true)
    private void copimine$neverIpBannedSupreme(String ip, CallbackInfoReturnable<Boolean> cir) {
        if (SupremeAdmins.isProtectedIp(ip)) {
            cir.setReturnValue(false);
        }
    }
}
