package me.copimine.fabric.r106mixin;

import me.copimine.fabric.anticheat.ServerAntiCheat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * R113 Authoritative GameMode transition hook:
 * Captures every /gamemode, /admin hub switch, /spectate, or plugin GameType transition
 * so players switched into or out of Creative/Spectator mid-air NEVER receive false Fly/NoFall flags.
 */
@Mixin(ServerPlayerGameMode.class)
public abstract class AntiCheatGameModeMixin {
    @Shadow @Final protected ServerPlayer player;
    @Shadow private GameType gameModeForPlayer;

    @Unique private GameType copimine$prevMode;

    @Inject(method = "changeGameModeForPlayer", at = @At("HEAD"))
    private void copimine$acCapturePrevMode(GameType newMode, CallbackInfoReturnable<Boolean> cir) {
        this.copimine$prevMode = this.gameModeForPlayer;
    }

    @Inject(method = "changeGameModeForPlayer", at = @At("RETURN"))
    private void copimine$acAfterModeChange(GameType newMode, CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            ServerAntiCheat.onGameModeChanged(this.player, this.copimine$prevMode, newMode);
        }
    }
}
