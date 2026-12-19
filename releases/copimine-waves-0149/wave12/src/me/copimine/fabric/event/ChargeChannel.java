package me.copimine.fabric.event;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-owned hold. The owning item deliberately sends an explicit release/cancel. */
public final class ChargeChannel {
    public static final int TICKS=300;
    private final Map<UUID,Hold> channels=new HashMap<>();

    public static boolean inRange(double distanceSqr){return distanceSqr>=0 && distanceSqr<=36;}
    public void start(UUID player,String origin){
        Hold prior=channels.get(player);
        if(prior==null || !prior.origin.equals(origin)) channels.put(player,new Hold(origin,0));
    }
    public Progress advance(UUID player,String origin) {
        Hold hold=channels.remove(player);
        if(hold==null||!hold.origin.equals(origin))return Progress.CANCELLED;
        int now=hold.ticks+1;
        if(now==TICKS)return Progress.COMPLETE;
        channels.put(player,new Hold(origin,now));
        return Progress.HOLDING;
    }
    public int chargeTicks(UUID player) {var own=channels.get(player);return own==null?0:own.ticks;}
    public Set<UUID> players(){return Set.copyOf(channels.keySet());}
    public boolean remove(UUID player){return channels.remove(player)!=null;}
    public void clear(){channels.clear();}
    private record Hold(String origin,int ticks){}
    public enum Progress {CANCELLED,HOLDING,COMPLETE}
}
