package me.copimine.fabric.event;

import java.util.*;

/** One uninterrupted channel per player, bound to the exact carrier drop. */
public final class ChargeChannel {
    public static final int TICKS=300;
    public static boolean inRange(double distanceSquared){return distanceSquared>=0 && distanceSquared<=36;}
    public enum Progress { CANCELLED, HOLDING, COMPLETE }
    private record Hold(String origin,int ticks){}
    private final Map<UUID,Hold> channels=new HashMap<>();
    public void start(UUID player,String origin){
        channels.put(player,new Hold(origin,0));
    }
    public Progress advance(UUID player,String origin){
        var h=channels.remove(player);
        if(h==null || !h.origin.equals(origin))return Progress.CANCELLED;
        if(h.ticks+1==TICKS)return Progress.COMPLETE;
        channels.put(player,new Hold(origin,h.ticks+1));
        return Progress.HOLDING;
    }
    public Set<UUID> players(){return Set.copyOf(channels.keySet());}
    public boolean remove(UUID player){return channels.remove(player)!=null;}
    public void clear(){channels.clear();}
}
