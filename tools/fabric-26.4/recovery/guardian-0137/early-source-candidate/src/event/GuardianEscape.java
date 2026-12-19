package me.copimine.fabric.event;

import java.util.function.BiPredicate;
import java.util.function.IntPredicate;

/** Re-proves the displayed route immediately before a Phase III damage contact. */
final class GuardianEscape {
    private GuardianEscape() {}

    static boolean reachable(InfernoGeometry.PathMap routes, int from,
                             IntPredicate standing, BiPredicate<Integer, Integer> travel) {
        if (routes == null || from < 0 || from >= routes.distance().length) return false;
        int distance = routes.distance()[from];
        if (distance < 0 || distance > InfernoGeometry.MAX_ESCAPING_STEPS || !standing.test(from)) return false;
        for (int at = from; distance > 0; --distance) {
            int next = routes.prev()[at];
            if (next < 0 || next >= routes.distance().length
                    || routes.distance()[next] != distance - 1
                    || !standing.test(next) || !travel.test(at, next)) return false;
            at = next;
        }
        return true;
    }
}
