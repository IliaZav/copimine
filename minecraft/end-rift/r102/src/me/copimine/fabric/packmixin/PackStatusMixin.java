package me.copimine.fabric.packmixin;

import me.copimine.fabric.auth.PackDelivery;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerCommonPacketListenerImpl.class)
abstract class PackStatusMixin {
    @Shadow @Final protected MinecraftServer server;
    @Shadow @Final protected Connection connection;
    @Inject(method="handleResourcePackResponse",at=@At("RETURN"),require=1)
    private void copimine$response(ServerboundResourcePackPacket reply,CallbackInfo ci){
        PackDelivery.response(server,connection,reply);
    }
}
