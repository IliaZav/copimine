package me.copimine.client.input;

import me.copimine.fabric.skins.SiteSkinClient;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerInfo.class)
abstract class SiteSkinMixin {
    @Inject(method="getSkin", at=@At("RETURN"), cancellable=true)
    private void copimine$siteSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerInfo self = (PlayerInfo)(Object)this;
        PlayerSkin original = cir.getReturnValue();
        PlayerSkin custom = SiteSkinClient.apply(self.getProfile().id(), original);
        if (original != custom) cir.setReturnValue(custom);
    }
}
