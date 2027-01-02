package me.copimine.client;
import java.util.Map;
import java.util.UUID;
import me.copimine.fabric.Protocol;
import net.minecraft.client.player.LocalPlayer;

/** Stable random-looking seed per fictional dose. Repeated, same-identity lease refreshes never reroll it. */
public final class ZhuzevoLease {
    private ZhuzevoLease(){}
    static TripVisuals.Visual next(Protocol.TripVisual pkt,long now,Map<Integer,TripVisuals.Visual> visuals){
        var previous=visuals.get(pkt.entityId());
        long end=now+pkt.ticks()*50L;
        if("ZHUZEVO".equals(pkt.mode()) && previous!=null && previous.uuid().equals(pkt.uuid()) && previous.mode().equals(pkt.mode()) && now>=previous.start() && now<previous.until())
            return new TripVisuals.Visual(pkt.uuid(),pkt.mode(),previous.start(),end,previous.grade());
        return new TripVisuals.Visual(pkt.uuid(),pkt.mode(),now,end);
    }
    public static float uniformSeed(Map<Integer,TripVisuals.Visual> visuals,LocalPlayer p){
        return p==null?0:seed(visuals.get(p.getId()),p.getUUID(),System.currentTimeMillis());
    }
    public static float seed(TripVisuals.Visual v,UUID viewer,long now){
        if(v==null||viewer==null||!viewer.equals(v.uuid())||!"ZHUZEVO".equals(v.mode())||now<v.start()||now>=v.until())return 0;
        long z=v.start()^v.uuid().getMostSignificantBits()^Long.rotateLeft(v.uuid().getLeastSignificantBits(),23);
        z=(z^(z>>>30))*0xbf58476d1ce4e5b9L; z=(z^(z>>>27))*0x94d049bb133111ebL; z^=z>>>31;
        return 1+(int)(z&0x7ffffeL); // exactly representable in GLSL float; zero is the neutral absent-dose sentinel.
    }
}
