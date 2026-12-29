package qa.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import io.netty.channel.ChannelHandlerContext;
@Mixin(targets="io.github.retrooper.packetevents.handler.PacketEncoder",remap=false)
public final class TraceEncoder {
 @Inject(method="exceptionCaught",at=@At("HEAD"),remap=false)
 private void trace(ChannelHandlerContext context,Throwable cause,CallbackInfo ci){System.err.println("NATIVE_ITEM_PACKETEVENTS_EXCEPTION");cause.printStackTrace();}
}
