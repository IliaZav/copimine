package me.copimine.fabric.event;

import java.util.*;
import java.util.function.BiPredicate;

/** Wave I charge hold. A saved checkpoint belongs to its holder, genuine shard, core and attempt. */
public final class ChargeChannel {
    public static final int TICKS=300;
    public static final int DIVISION_TICKS=75;
    private static final UUID LEGACY_TARGET=new UUID(0,0);
    private final Map<UUID,Hold> channels=new HashMap<>();
    private final Map<UUID,Hold> checkpoints=new HashMap<>();
    private record Hold(String origin,UUID core,long generation,int ticks) {
        boolean matches(String o, UUID c,long g){return origin.equals(o)&&core.equals(c)&&generation==g;}
        Hold withTicks(int ticks){return new Hold(origin,core,generation,ticks);}
    }
    public enum Progress {CANCELLED,HOLDING,COMPLETE}
    public static boolean inRange(double distanceSqr){return distanceSqr>=0&&distanceSqr<=36.0;}
    // Existing public ABI for callers/tests; production site supplies real core/attempt.
    public void start(UUID player,String origin){start(player,origin,LEGACY_TARGET,0);}
    public void start(UUID player,String origin,UUID core,long generation){
        Objects.requireNonNull(player);
        if(origin==null||origin.isEmpty()||core==null){remove(player);return;}
        Hold active=channels.get(player);
        if(active!=null&&active.matches(origin,core,generation))return;
        channels.remove(player);
        Hold saved=checkpoints.remove(player);
        // An intentional handoff cannot reuse the prior holder's saved segments.
        checkpoints.entrySet().removeIf(e->!e.getKey().equals(player)&&e.getValue().matches(origin,core,generation));
        channels.put(player,new Hold(origin,core,generation,saved!=null&&saved.matches(origin,core,generation)?saved.ticks:0));
    }
    public Progress advance(UUID player,String origin){return advance(player,origin,LEGACY_TARGET,0);}
    public Progress advance(UUID player,String origin,UUID core,long generation){
        Hold active=channels.remove(player);
        if(active==null||!active.matches(origin,core,generation)){
            checkpoints.remove(player);return Progress.CANCELLED;
        }
        int next=active.ticks+1;
        if(next>=TICKS){checkpoints.remove(player);return Progress.COMPLETE;}
        channels.put(player,active.withTicks(next));return Progress.HOLDING;
    }
    /** Valid interruption: keep whole divisions, never the incomplete one. */
    public boolean pause(UUID player){
        Hold active=channels.remove(player);
        if(active==null)return false;
        int saved=(active.ticks/DIVISION_TICKS)*DIVISION_TICKS;
        if(saved==0)checkpoints.remove(player);
        else checkpoints.put(player,active.withTicks(saved));
        return true;
    }
    /** Includes saved checkpoint for HUD and thread-color rendering. */
    public int chargeTicks(UUID player){
        Hold active=channels.get(player);
        if(active!=null)return active.ticks;
        Hold saved=checkpoints.get(player);
        return saved==null?0:saved.ticks;
    }
    public boolean active(UUID player){return channels.containsKey(player);}
    public Set<UUID> players(){return Set.copyOf(channels.keySet());}
    /** Invalidate saved progress if its owner, genuine item or core no longer matches. */
    public void prune(UUID core,long generation,BiPredicate<UUID,String> validHolder){
        checkpoints.entrySet().removeIf(e->!e.getValue().core.equals(core)||e.getValue().generation!=generation||!validHolder.test(e.getKey(),e.getValue().origin));
    }
    public boolean remove(UUID player){
        boolean wasActive=channels.remove(player)!=null;
        checkpoints.remove(player);
        return wasActive;
    }
    public void clear(){channels.clear();checkpoints.clear();}
}
