package me.copimine.client;

import java.util.List;

/** Sky geometry belongs to a single extraction, even when the sky pass was skipped. */
public interface SkyFrameQueue {
    void copimine$beginSky();

    static int discardPrevious(List<?> queue) {
        int count = queue.size();
        if (count != 0) queue.clear();
        return count;
    }
}
