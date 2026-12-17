package me.copimine.client;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;

/**
 * Optional Simple Voice Chat bridge. A giant/tiny/soul/void/ash trip shifts
 * only that player's incoming voice stream; no voice data leaves the server.
 * The class is loaded only when the optional voicechat mod calls the
 * "voicechat" entrypoint.
 */
public final class TripVoicechatPlugin implements VoicechatPlugin {
    @Override public String getPluginId(){return "copimine_trip_voice";}

    @Override public void registerEvents(EventRegistration registration){
        registration.registerEvent(ClientReceiveSoundEvent.EntitySound.class,event -> {
            float pitch=TripVisuals.pitchFor(event.getEntityId());
            if(pitch==1f)return;
            var audio=event.getRawAudio();
            if(audio==null||audio.length==0)return;
            event.setRawAudio(resample(audio,pitch));
        });
    }

    /** Keeps the voice-chat frame length stable while changing playback pitch. */
    static short[] resample(short[] input,float factor){
        if(input==null||input.length==0||factor==1f)return input;
        int n=input.length;
        var output=new short[n];
        for(int i=0;i<n;i++){
            double position=(i*factor)%n;
            int first=(int)Math.floor(position);
            int second=(first+1)%n;
            double fraction=position-first;
            double value=input[first]+(input[second]-input[first])*fraction;
            output[i]=(short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,Math.round(value)));
        }
        return output;
    }
}