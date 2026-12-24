package me.copimine.waves.echo.mixin;
import me.copimine.fabric.RiftMobs;import me.copimine.waves.echo.EchoCoverPlay;import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="me.copimine.fabric.event.EchoDuel",remap=false) abstract class EchoDuelHook{
 @Inject(method="tick(Lme/copimine/fabric/RiftMobs$Echo;Lnet/minecraft/server/level/ServerPlayer;)V",at=@At("TAIL"),require=1,allow=1)
 private void waveplay$temporaryCover(RiftMobs.Echo echo,ServerPlayer owner,CallbackInfo ci){if(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("copimine_wave_flow"))EchoCoverPlay.tick(echo,owner);}
}
