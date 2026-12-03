package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.Predicate;

/** Bounded search over walkable column centres. The caller supplies full body clearance. */
public final class WaveSixApproachPolicy {
    private static final int VISIT_LIMIT = 900;
    private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public record Column(int x, int z) {
        int distance(Column other) {
            return Math.abs(x - other.x) + Math.abs(z - other.z);
        }
    }

    private record Visit(Column column, int steps, int remaining, Visit predecessor) {}

    private WaveSixApproachPolicy() {}

    public static List<Column> route(Column start, List<Column> goals, Predicate<Column> fits) {
        if (goals.isEmpty() || !fits.test(start)) return List.of();
        var queue = new PriorityQueue<>(Comparator.<Visit>comparingInt(v -> v.steps() + v.remaining())
                .thenComparingInt(Visit::remaining)
                .thenComparingInt(v -> v.column().x())
                .thenComparingInt(v -> v.column().z()));
        var known = new HashMap<Column, Integer>();
        enqueue(start, null, goals, known, queue);
        for (int visited = 0; !queue.isEmpty() && visited < VISIT_LIMIT; visited++) {
            Visit visit = queue.remove();
            if (visit.steps() != known.get(visit.column())) continue;
            if (visit.remaining() == 0) {
                var route = new ArrayList<Column>(visit.steps() + 1);
                for (Visit step = visit; step != null; step = step.predecessor()) route.add(step.column());
                Collections.reverse(route);
                return route;
            }
            int steps = visit.steps() + 1;
            for (int[] move : STEPS) {
                Column adjacent = new Column(visit.column().x() + move[0], visit.column().z() + move[1]);
                if (steps < known.getOrDefault(adjacent, Integer.MAX_VALUE) && fits.test(adjacent)) {
                    enqueue(adjacent, visit, goals, known, queue);
                }
            }
        }
        return List.of();
    }

    private static void enqueue(Column column, Visit predecessor, List<Column> goals,
                                Map<Column, Integer> known, PriorityQueue<Visit> queue) {
        int steps = predecessor == null ? 0 : predecessor.steps() + 1;
        int remaining = Integer.MAX_VALUE;
        for (Column goal : goals) remaining = Math.min(remaining, column.distance(goal));
        known.put(column, steps);
        queue.add(new Visit(column, steps, remaining, predecessor));
    }
}
