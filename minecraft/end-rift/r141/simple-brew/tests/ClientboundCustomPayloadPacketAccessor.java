package net.fabricmc.fabric.mixin.attachment;
/** Headless test equivalent of Fabric's Mixin accessor. Only compiled in test-classes, never in the release. */
public interface ClientboundCustomPayloadPacketAccessor {
 static int getMaxPayloadSize(){try{var f=net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket.class.getDeclaredField("MAX_PAYLOAD_SIZE");f.setAccessible(true);return f.getInt(null);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
}
