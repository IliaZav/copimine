package me.copimine.fabric.waves12;

/** Replacement cannot visually erase an actor for a nearby recipient of only the ordinary spawn protocol. */
public final class WatcherDeathVisibility {
    private WatcherDeathVisibility(){}
    public static boolean mayHide(int before,int after,boolean noVanillaWitness){
        return before>=0 && after==before+1 && noVanillaWitness;
    }
}
