package me.copimine.client;

import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public final class CollapseDebrisLeaseContract {
    static void need(boolean b,String message){if(!b)throw new AssertionError(message);}
    public static void main(String[] args){
        var lease=new SealCollapseDebrisLease<String,String>(100,List.of("delayed","initial","permanent","wall"),8);
        var traces=new ArrayList<String>();
        var late=new AtomicInteger();
        var ready=(java.util.function.Predicate<String>)(cell->switch(cell){
            case "delayed"->late.get()>=104;
            case "permanent"->false;
            default->true;
        });
        var trace=(java.util.function.Function<String,String>)(cell->{traces.add(cell);return "wall".equals(cell)?null:cell;});
        for(int t=100;t<=112;t++){
            late.set(t);lease.advance(t,ready,trace);lease.advance(t,ready,trace);
            if(t<104)need(lease.accepted().size()==1,"early solid cell was rendered");
        }
        need(lease.accepted().stream().map(SealCollapseDebrisLease.Accepted::piece).toList().equals(List.of("initial","delayed")),"late Vanilla update did not spawn debris or permanent cell was admitted");
        need(lease.accepted().getLast().bornTick()==105,"debris did not wait for collision-free update");
        need(traces.equals(List.of("initial","wall","delayed")),"swept expensive trace repeated or traced unknown solids");
        late.set(200);lease.advance(200,c->true,trace);
        need(lease.accepted().size()==2&&traces.size()==3,"expired lease painted stale debris");
        var capped=new SealCollapseDebrisLease<Integer,Integer>(0,java.util.stream.IntStream.range(0,32).boxed().toList(),8);
        capped.advance(0,v->true,v->v);
        need(capped.accepted().size()==8,"failed per-packet budget");
        System.out.println("PHASE_IV_DEBRIS_LEASE_PASS openingRetry=105 blockedToExpiry=true acceptedCap=8");
    }
}
