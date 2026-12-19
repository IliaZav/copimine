package me.copimine.fabric;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;

public final class StrikeWireTest {
    public static void main(String[] args) {
        var f=new SealTentacleStrikeFrame(123,456,789,13,SealTentacleStrikeFrame.START,"minecraft:overworld",
            2048.5,72,2048.5,Math.PI,17);
        var b=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {
            SealTentacleStrikeFrame.CODEC.encode(b,f);
            SealTentacleStrikeFrame.CODEC.encode(b,f.clear());
            check(b.readableBytes()<=144,"bounded pair of fixed shape packets");
            check(SealTentacleStrikeFrame.CODEC.decode(b).equals(f),"wire start roundtrip");
            check(SealTentacleStrikeFrame.CODEC.decode(b).equals(f.clear())&&!b.isReadable(),"same exact clear identity");
            b.writeVarLong(1);b.writeVarLong(1);b.writeVarLong(0);b.writeVarInt(1);b.writeByte(0);
            b.writeUtf("minecraft:overworld");
            b.writeDouble(Double.NaN);b.writeDouble(72);b.writeDouble(50);b.writeDouble(0);b.writeDouble(13);
            try {SealTentacleStrikeFrame.CODEC.decode(b);throw new AssertionError("nan accepted");}
            catch(DecoderException expected) {}
        } finally {b.release();}
        check(SealTentacleStrikeFrame.TYPE.id().toString().equals("copimine:seal_tentacle_strike_v1"),"channel contract");
        System.out.println("SEAL_TENTACLE_WIRE_PASS typedS2C=true startClearRoundTrip=true finiteAndBounded=true");
    }
    private static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
}
