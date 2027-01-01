package me.copimine.fabric.anticheat.grimmixin;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import me.copimine.fabric.anticheat.PacketEventsItemRegistryBridge;

/**
 * GrimAC 2.3.76 + PacketEvents 2.15.2: native server inventory conversion uses a
 * universal wrapper (no user), so the per-user registry overlay isn't consulted.
 * Supply the same immutable native table ONLY to that fresh local wrapper.
 * Preserve ordinary registry delegates; no flags, packets, checks or policies change.
 */
@Pseudo
@Mixin(targets="ac.grim.grimac.platform.fabric.mc264.Fabric264ConversionUtil", remap=false)
public abstract class NativeInventoryConversionMixin {
    @Redirect(method="fromFabricItemStack(Ljava/lang/Object;)Lcom/github/retrooper/packetevents/protocol/item/ItemStack;",
        at=@At(value="INVOKE",target="Lcom/github/retrooper/packetevents/wrapper/PacketWrapper;createUniversalPacketWrapper(Ljava/lang/Object;)Lcom/github/retrooper/packetevents/wrapper/PacketWrapper;",remap=false),require=1,remap=false)
    private PacketWrapper<?> cm$authoritativeNativeRegistry(Object buffer) {
        final PacketWrapper<?> wrapper=PacketWrapper.createUniversalPacketWrapper(buffer);
        if(wrapper.getServerVersion().toClientVersion()!=ClientVersion.V_26_4) return wrapper;
        final var previous=wrapper.getRegistryHolder();
        final com.github.retrooper.packetevents.util.mappings.IRegistry<com.github.retrooper.packetevents.protocol.item.type.ItemType> nativeItems;
        try { nativeItems=PacketEventsItemRegistryBridge.registry(); }
        catch(IllegalStateException absent) { return wrapper; } // pre-SERVER_STARTED: vanilla behavior, no invented IDs
        wrapper.setRegistryHolder((key,version)-> {
            if(version==ClientVersion.V_26_4 && nativeItems.getRegistryKey().equals(key)) return nativeItems;
            return previous==null?null:previous.getRegistry(key,version);
        });
        return wrapper;
    }
}