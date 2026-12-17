package me.copimine.fabric.mixin;

import me.copimine.fabric.auth.AuthModule;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep login commands, keepalives and teleport acknowledgements available. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class AuthPacketMixin {
    @Shadow public ServerPlayer player;
    @Inject(method={
        "handlePlayerInput","handleMoveVehicle","handleMovePlayer","handlePlayerAction",
        "handleUseItemOn","handleUseItem","handleTeleportToEntityPacket","handlePaddleBoat",
        "handleSetCarriedItem","handlePunch","handlePlayerCommand","handleAttack","handleInteract",
        "handleSpectatorAction","handleContainerClick","handlePlaceRecipe","handleContainerButtonClick",
        "handleSetCreativeModeSlot","handleSignUpdate","handlePlayerAbilities","handleChangeDifficulty",
        "handleChangeGameMode","handleLockDifficulty","handleDebugSubscriptionRequest","handleSetCommandBlock",
        "handleSetCommandMinecart","handlePickItemFromBlock","handlePickItemFromEntity","handleRenameItem",
        "handleSetBeaconPacket","handleSetGameRule","handleSetStructureBlock","handleSetTestBlock",
        "handleTestInstanceBlockAction","handleSetJigsawBlock","handleJigsawGenerate","handleSelectTrade",
        "handleEditBook","handleEntityTagQuery","handleContainerSlotStateChanged","handleBlockEntityTagQuery",
        "handleBundleItemSelectedPacket","handleCustomCommandSuggestions"
    },at=@At("HEAD"),cancellable=true)
    private void copimine$guard(CallbackInfo ci){
        if(!AuthModule.isAuthenticated(player))ci.cancel();
    }
}
