package me.copimine.fabric;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;

public final class GuardianGeyserWireTest {
    private static void must(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    private static RegistryFriendlyByteBuf create(){return new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);}
    private static void invalid(Runnable r){
        try{r.run();throw new AssertionError("an invalid frame was accepted");}
        catch(IllegalArgumentException|DecoderException expected){}
    }
    public static void main(String[] args){
        var sample=new GuardianGeyserFrame.Cell(-7,126,64.5f,11.5f,16,2);
        var supplied=new ArrayList<>(List.of(sample));
        var frame=new GuardianGeyserFrame(100,300,(byte)1,(byte)0,13,25,78,"minecraft:overworld",supplied);
        supplied.clear();
        must(frame.cells().size()==1,"packet is not an immutable snapshot");
        var b=create();
        try{
            GuardianGeyserFrame.CODEC.encode(b,frame);
            must(GuardianGeyserFrame.CODEC.decode(b).equals(frame)&&!b.isReadable(),"native stream roundtrip");
        }finally{b.release();}
        invalid(()->new GuardianGeyserFrame.Cell(0,0,0,Float.NaN,0,0));
        invalid(()->new GuardianGeyserFrame(2,1,(byte)1,(byte)0,0,25,30,"minecraft:overworld",List.of(sample)));
        invalid(()->new GuardianGeyserFrame(2,1,(byte)1,(byte)3,0,25,80,"minecraft:overworld",List.of(sample)));
        b=create();
        try{
            b.writeVarLong(2);b.writeVarInt(1);b.writeByte(0);b.writeByte(0);
            b.writeVarInt(1);b.writeVarInt(23);b.writeVarInt(42);b.writeUtf("minecraft:overworld");
            b.writeVarInt(385);
            final var frameIn=b;
            invalid(()->GuardianGeyserFrame.CODEC.decode(frameIn));
        }finally{b.release();}
        float last=-1;
        for(int i=0;i<8;i++){
            float h=GuardianGeyserFrame.height(16,i);
            must(h>=last&&h<=16,"vertical envelope");
            last=h;
        }
        must(last==16&&GuardianGeyserFrame.height(16,-1)==0
                &&GuardianGeyserFrame.hotTicks((byte)2)==28,"active rise/contact timing");
        System.out.println("GEYSER_NATIVE_WIRE_PASS immutable=true ordered=true bounded=384 validRise=true");
    }
}
