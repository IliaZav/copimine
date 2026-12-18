package me.copimine.fabric.world;

import java.util.ArrayList;
import java.util.List;

public final class RelocationQueueTest {
    public static void main(String[] args) {
        var queue=new RelocationQueue();
        var players=List.of(0,1,2,3,4,5,6);
        var attempted=new ArrayList<Integer>();
        for(int tick=0;tick<2;tick++) {
            queue.process(players,4,player->{
                if(player==1)return false;   // already safe; no teleport attempt
                attempted.add(player);       // all attempted teleports stay eligible (simulated failures)
                return true;
            });
        }
        check(attempted,List.of(0,2,3,4,5,6,0,2));
        attempted.clear();
        queue.process(List.<Integer>of(),4,p->{throw new AssertionError("empty list");});
        queue.process(List.of(19,20),4,p->{attempted.add(p);return true;});
        check(attempted,List.of(19,20));
        System.out.println("RelocationQueueTest PASS");
    }
    private static void check(List<Integer> actual,List<Integer> expected) {
        if(!actual.equals(expected))throw new AssertionError("expected "+expected+" got "+actual);
    }
}
