package me.copimine.fabric.event;

import java.util.List;

/** CouncilFrame has up to 154 extra actors. An extra has no index in WaveTwoFrame.
 * Never alias one to a base spectator or expose private cells to other viewers. */
public final class ObserverScope {
    public static int baseIndex(int councilIndex,List<?> base) {
        if(councilIndex>=0 && councilIndex<base.size())return councilIndex;
        if(councilIndex>=0 && Boolean.getBoolean("copimine.test.iv"))
            System.out.println("R105_COUNCIL_ONLY index="+councilIndex+" base="+base.size());
        return -1;
    }
}
