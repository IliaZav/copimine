package qa.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
@Mixin(Connection.class)
public final class TraceConnection {
 @Inject(method="channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",at=@At("HEAD"))
 private void trace(ChannelHandlerContext context,Packet<?> packet,CallbackInfo ci){String n=packet.getClass().getSimpleName();if(n.contains("Intention")||n.contains("Hello")||n.contains("Login")||n.contains("Options")||n.contains("Finish")||n.contains("CustomPayload"))System.err.println("NATIVE_ITEM_IN "+n);}
}
