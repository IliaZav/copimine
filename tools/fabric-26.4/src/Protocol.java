package me.copimine.fabric;

import net.fabricmc.api.ModInitializer;
import me.copimine.fabric.dungeon.*;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class Protocol implements ModInitializer {
    record Shock(long tick,double x,double y,double z,boolean finale) implements CustomPacketPayload {
        static final Type<Shock> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","trample_v1"));
        Shock(RegistryFriendlyByteBuf buf) {
            this(buf.readLong(),buf.readDouble(),buf.readDouble(),buf.readDouble(),buf.readBoolean());
        }
        void write(RegistryFriendlyByteBuf buf) {
            buf.writeLong(tick).writeDouble(x).writeDouble(y).writeDouble(z).writeBoolean(finale);
        }
        public Type<Shock> type() { return ID; }
    }
    public void onInitialize() {
        RiftMobs.register();
        RuneGate.register();
        PayloadTypeRegistry.clientboundPlay().register(EditorFrame.ID,
                CustomPacketPayload.codec(EditorFrame::write,EditorFrame::new));
        PayloadTypeRegistry.clientboundPlay().register(SelectionFrame.ID,
                CustomPacketPayload.codec(SelectionFrame::write,SelectionFrame::new));
        PayloadTypeRegistry.clientboundPlay().register(Shock.ID,CustomPacketPayload.codec(Shock::write,Shock::new));
    }
}
