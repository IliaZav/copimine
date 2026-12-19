package me.copimine.fabric.hud;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;

public final class GuardianHudWireTest {
    static void reject(Runnable r){
        try{r.run();}catch(IllegalArgumentException ex){return;}
        throw new AssertionError("Invalid Guardian HUD accepted");
    }
    public static void main(String[] args){
        var b=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try{
            var frame=new GuardianHudFrame(99,8240,3,804.75f,8192f,GuardianHudFrame.TRANSITION);
            frame.write(b);
            if(b.readableBytes()!=26||!frame.equals(new GuardianHudFrame(b))||b.isReadable())
                throw new AssertionError("The fixed-size frame changed its canonical bytes");
            reject(()->new GuardianHudFrame(0,8240,3,804.75f,8192f,0));
            reject(()->new GuardianHudFrame(99,8240,4,804.75f,8192f,0));
            reject(()->new GuardianHudFrame(99,8240,3,0,8192f,0));
            reject(()->new GuardianHudFrame(99,8240,3,Float.NaN,8192f,0));
            reject(()->new GuardianHudFrame(99,8240,3,2048,1024,0));
            reject(()->new GuardianHudFrame(99,8240,3,512,1024,2));
        }finally{b.release();}
        System.out.println("GUARDIAN_HUD_WIRE_CODEC_PASS fixedBytes=26 invalidCases=6");
    }
}
