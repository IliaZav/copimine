package me.copimine.fabric.r106mixin;

import java.util.Set;
import me.copimine.fabric.anticheat.ServerAntiCheat;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * R113 Packet-level server anti-cheat hooks (O(1) per packet):
 *  - Ability Fly Spoof (ServerboundPlayerAbilitiesPacket)
 *  - Timer / MorePackets / NaN coords (ServerboundMovePlayerPacket)
 *  - Vehicle/BoatFly coords (ServerboundMoveVehiclePacket)
 *  - Scaffold / AirPlace / FarPlace (ServerboundUseItemOnPacket)
 *  - Nuker / FastBreak / FarBreak (ServerboundPlayerActionPacket — 100% immune to ShopTools server-side breaks!)
 *  - ChestStealer / FastLoot (ServerboundContainerClickPacket)
 *  - Invalid Hotbar Slot BadPacket (ServerboundSetCarriedItemPacket)
 *  - Authoritative server teleport tracking (teleport)
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class AntiCheatPacketMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handlePlayerAbilities", at = @At("HEAD"), cancellable = true)
    private void copimine$acAbilities(ServerboundPlayerAbilitiesPacket packet, CallbackInfo ci) {
        ServerAntiCheat.onPlayerAbilitiesPacket(this.player, packet, ci);
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
    private void copimine$acMovePlayer(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        ServerAntiCheat.onMovePlayerPacket(this.player, packet, ci);
    }

    @Inject(method = "handleMoveVehicle", at = @At("HEAD"), cancellable = true)
    private void copimine$acMoveVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
        ServerAntiCheat.onMoveVehiclePacket(this.player, packet, ci);
    }

    @Inject(method = "handleUseItemOn", at = @At("HEAD"), cancellable = true)
    private void copimine$acUseItemOn(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        ServerAntiCheat.onUseItemOnPacket(this.player, packet, ci);
    }

    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void copimine$acPlayerAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        ServerAntiCheat.onPlayerActionPacket(this.player, packet, ci);
    }

    @Inject(method = "handleContainerClick", at = @At("HEAD"), cancellable = true)
    private void copimine$acContainerClick(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        ServerAntiCheat.onContainerClickPacket(this.player, packet, ci);
    }

    @Inject(method = "handleSetCarriedItem", at = @At("HEAD"), cancellable = true)
    private void copimine$acCarriedItem(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        ServerAntiCheat.onSetCarriedItemPacket(this.player, packet, ci);
    }

    @Inject(method = "teleport(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)V", at = @At("TAIL"))
    private void copimine$acServerTeleport(PositionMoveRotation change, Set<Relative> relatives, CallbackInfo ci) {
        ServerAntiCheat.onServerTeleport(this.player);
    }
}
