package me.copimine.fabric.world;

import java.util.List;
import java.util.function.Predicate;

/** Dedicate a bounded number of relocation attempts to every part of the player list. */
final class RelocationQueue {
    private int next;
    <T> void process(List<T> players, int budget, Predicate<T> attempt) {
        int count=players.size();
        if(count==0){next=0;return;}
        if(next>=count)next=0;
        for(int visited=0;visited<count && budget>0;visited++){
            var player=players.get(next);
            next=(next+1)%count;
            if(attempt.test(player))budget--;
        }
    }
}
