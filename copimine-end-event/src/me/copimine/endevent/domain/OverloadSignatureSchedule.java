package me.copimine.endevent.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Phase-relative opportunities. Heavy slot refusal never spends an accepted cast. */
public final class OverloadSignatureSchedule {
    public enum Family {
        RING(240, RiftFireRingPolicy.COOLDOWN_TICKS),
        FORGE(480, InfernalForgePolicy.COOLDOWN_TICKS);

        private final long firstTick;
        private final long cooldown;

        Family(long firstTick, long cooldown) {
            this.firstTick = firstTick;
            this.cooldown = cooldown;
        }

        public String checkpointKey() {
            return "guardian-overload-" + name().toLowerCase(java.util.Locale.ROOT) + "-v1";
        }
    }

    public static final int MAX_ACCEPTED = 2;
    public static final int REQUEST_DEADLINE_TICKS = 400;
    public static final int GEOMETRY_RETRY_TICKS = 40;
    private record Request(int accepted, long due, long retryAt) { }
    private final Map<Family, Request> requests = new EnumMap<>(Family.class);

    public OverloadSignatureSchedule() {
        reset();
    }

    public void reset() {
        for (Family family : Family.values()) requests.put(family, new Request(0, family.firstTick, 0));
    }

    public boolean pending(long phaseTick) {
        return requests.values().stream().anyMatch(request -> ready(request, phaseTick));
    }

    /** A null dispatcher result is an accepted start. Every other result is a concrete refusal reason. */
    public boolean dispatch(long tick, String blocked, Function<Family, String> tryStart,
                            BiConsumer<Family, String> report) {
        List<Family> order = new ArrayList<>(List.of(Family.values()));
        order.sort(Comparator.comparingLong(family -> requests.get(family).due()));
        for (Family family : order) {
            Request request = requests.get(family);
            if (!ready(request, tick)) continue;
            if (tick - request.due() >= REQUEST_DEADLINE_TICKS) {
                requests.put(family, new Request(request.accepted(), tick + family.cooldown, 0));
                report.accept(family, blocked == null ? "deadline" : "deadline:" + blocked);
                continue;
            }
            if (blocked != null || tick < request.retryAt()) continue;
            String refusal = tryStart.apply(family);
            if (refusal == null) {
                requests.put(family, new Request(request.accepted() + 1, tick + family.cooldown, 0));
                report.accept(family, "accepted:waited=" + (tick - request.due()));
                return true;
            }
            requests.put(family, new Request(request.accepted(), request.due(), tick + GEOMETRY_RETRY_TICKS));
            report.accept(family, "refused:" + refusal);
        }
        return false;
    }

    public String checkpoint(Family family) {
        Request request = requests.get(family);
        return request.accepted() + ":" + request.due() + ":" + request.retryAt();
    }

    public void restore(Family family, String encoded) {
        if (encoded == null) return;
        try {
            String[] parts = encoded.split(":", -1);
            if (parts.length != 3) return;
            int accepted = Integer.parseInt(parts[0]);
            long due = Long.parseLong(parts[1]);
            long retryAt = Long.parseLong(parts[2]);
            if (accepted >= 0 && accepted <= MAX_ACCEPTED && due >= family.firstTick
                    && due <= Integer.MAX_VALUE && retryAt >= 0 && retryAt <= due + REQUEST_DEADLINE_TICKS) {
                requests.put(family, new Request(accepted, due, retryAt));
            }
        } catch (NumberFormatException ignored) {
            // Versioned malformed records keep the conservative phase-entry defaults.
        }
    }

    private static boolean ready(Request request, long tick) {
        return request.accepted() < MAX_ACCEPTED && tick >= request.due();
    }
}
