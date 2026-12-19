package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * A signed BURST may precede the vanilla block update by several local ticks.
 * Retry only the cheap source-volume visibility test; an admitted source gets
 * one conservative trajectory trace. Absent chunks and surviving solids never
 * produce a plate, and an expired receipt is never revisited.
 */
final class SealCollapseDebrisLease<T,P> {
    private static final int[] RETRY_TICKS={0,2,5,9};
    private static final int MAX_PENDING=16,MAX_ACCEPTED=8;
    record Accepted<P>(P piece,long bornTick){}
    private final long receiptTick;
    private final int budget;
    private final ArrayList<T> pending;
    private final ArrayList<Accepted<P>> accepted=new ArrayList<>(MAX_ACCEPTED);
    private List<Accepted<P>> snapshot=List.of();
    private int retry;

    SealCollapseDebrisLease(long receiptTick,List<T> candidates,int acceptedBudget){
        this.receiptTick=receiptTick;
        budget=Math.clamp(acceptedBudget,0,MAX_ACCEPTED);
        pending=new ArrayList<>(candidates.subList(0,Math.min(candidates.size(),MAX_PENDING)));
    }

    List<Accepted<P>> accepted(){return snapshot;}

    void advance(long now,Predicate<T> sourceIsClear,Function<T,P> trace){
        if(retry==RETRY_TICKS.length||pending.isEmpty()||accepted.size()>=budget)return;
        long age=now-receiptTick;
        if(age>RETRY_TICKS[RETRY_TICKS.length-1]){pending.clear();return;}
        if(age<RETRY_TICKS[retry])return;
        // If a frame was skipped, don't spend several old retries in one frame.
        do{retry++;}while(retry<RETRY_TICKS.length&&age>=RETRY_TICKS[retry]);
        boolean changed=false;
        for(var it=pending.iterator();it.hasNext()&&accepted.size()<budget;){
            T entry=it.next();
            if(!sourceIsClear.test(entry))continue;
            it.remove();
            P piece=trace.apply(entry);
            if(piece!=null){accepted.add(new Accepted<>(piece,now));changed=true;}
        }
        if(changed)snapshot=List.copyOf(accepted);
        if(retry==RETRY_TICKS.length||accepted.size()>=budget)pending.clear();
    }
}
