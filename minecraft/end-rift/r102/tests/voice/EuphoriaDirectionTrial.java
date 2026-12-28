package me.copimine.client;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import de.maxhenkel.voicechat.api.events.*;
import me.copimine.fabric.Protocol;

/** Calls the actual registered Simple Voice Chat receive callback with synthetic bidirectional PCM. */
public final class EuphoriaDirectionTrial {
    static Consumer<ClientReceiveSoundEvent.EntitySound> receive(UUID listener) {
        final AtomicReference<Consumer<ClientReceiveSoundEvent.EntitySound>> callback = new AtomicReference<>();
        TripVoicechatPlugin.registerIncoming(new EventRegistration() {
            public <T extends Event> void registerEvent(Class<T> type, Consumer<T> fn, int priority) {
                if (type.equals(ClientReceiveSoundEvent.EntitySound.class)) callback.set(event -> fn.accept(type.cast(event)));
            }
        }, ()->listener);
        return java.util.Objects.requireNonNull(callback.get());
    }
    static short[] hear(Consumer<ClientReceiveSoundEvent.EntitySound> receiver, UUID actor, short[] raw) {
        AtomicReference<short[]> pcm = new AtomicReference<>(raw);
        var event=(ClientReceiveSoundEvent.EntitySound)Proxy.newProxyInstance(EuphoriaDirectionTrial.class.getClassLoader(),
           new Class<?>[]{ClientReceiveSoundEvent.EntitySound.class},(p,m,a)->switch(m.getName()) {
                case "getEntityId", "getId" -> actor; case "getRawAudio" -> pcm.get();
                case "setRawAudio" -> {pcm.set((short[])a[0]); yield null;}
                default -> throw new AssertionError("unexpected voice call "+m);
           });receiver.accept(event);return pcm.get();
    }
    private static void test(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args) throws Exception {
        UUID a=new UUID(1,1),b=new UUID(2,2); var left=receive(a); var right=receive(b);
        short[] dry=new short[2305]; for(int n=0;n<dry.length;n++)dry[n]=(short)((12800*Math.sin(n*.038)+1800*Math.sin(n*.071))*(.58+.42*Math.cos(n*.0004)));
        try {
            TripVisuals.clear();TripVisuals.accept(new Protocol.TripVisual(71,a,"SBP",60));
            test(TripVisuals.localEffect(71,a)!=null && TripVisuals.localEffect(72,b)==null,"wrong camera");
            var wet=hear(left,b,dry);test(!Arrays.equals(wet,dry)&&Arrays.equals(wet,EuphoriaTimbre.process(dry)),"A did not hear B coloured");
            test(hear(right,a,dry)==dry && hear(left,a,dry)==dry,"bystander or local sidetone coloured");
            TripVisuals.accept(new Protocol.TripVisual(71,b,"NONE",0));test(TripVisuals.localEffect(71,a)!=null,"stale entity-ID clear");
            TripVisuals.accept(new Protocol.TripVisual(71,a,"NONE",0));test(hear(left,b,dry)==dry && TripVisuals.localEffect(71,a)==null,"early clear");
            TripVisuals.accept(new Protocol.TripVisual(71,a,"SBP",1));Thread.sleep(90);test(hear(left,b,dry)==dry && TripVisuals.localEffect(71,a)==null,"expiry");
            TripVisuals.accept(new Protocol.TripVisual(71,a,"SBP",30));TripVisuals.clear();test(hear(left,b,dry)==dry && TripVisuals.localEffect(71,a)==null,"disconnect/rejoin");
            System.out.println("EUPHORIA_AB realReceiveCallback=YES A_hears_B=changed B_hears_A=dry self=dry localShader=A_only staleUid=ignored clear=clean expiry=clean rejoin=clean audio=synthetic");
        } finally {TripVisuals.clear();}
    }
}
