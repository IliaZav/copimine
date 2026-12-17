package me.copimine.fabric.election;

import java.util.*;

public record Ballot(UUID winner,List<UUID> finalists) {
    public static Ballot count(Collection<UUID> votes,boolean runoff){
        var counts=new HashMap<UUID,Integer>();
        votes.forEach(id->counts.merge(id,1,Integer::sum));
        var order=counts.keySet().stream().sorted(Comparator.<UUID>comparingInt(counts::get).reversed()
                .thenComparing(Comparator.naturalOrder())).toList();
        if(order.isEmpty())return new Ballot(null,List.of());
        int top=counts.get(order.getFirst());
        if(top*2L>votes.size() || (runoff && top>counts.get(order.get(1))))
            return new Ballot(order.getFirst(),List.of());
        int cutoff=runoff?top:counts.get(order.get(1));
        return new Ballot(null,order.stream().filter(id->counts.get(id)>=cutoff).toList());
    }
}
