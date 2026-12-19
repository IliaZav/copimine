package me.copimine.fabric.event;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Server-thread-only cast witness list. Exact play sessions, never UUID equivalence. */
final class WaveFourCommit {
    private WaveFourCommit() {}

    static final class Flight<P> {
        private P recipient;
        private final List<P> witnesses;
        Flight(P recipient, List<P> witnesses) {
            this.recipient = recipient;
            this.witnesses = List.copyOf(witnesses);
        }
        boolean witnessed(P observer) {
            return witnesses.stream().anyMatch(p -> p == observer);
        }
        boolean active(Predicate<P> ready) { return ready.test(recipient); }
        List<P> contacts(List<P> players, Predicate<P> ready) {
            var accepted = new ArrayList<P>();
            for (P p : players) if (witnessed(p) && ready.test(p)) accepted.add(p);
            return accepted;
        }
        void reflectedBy(P reflector) {
            if (witnessed(reflector)) recipient = reflector;
        }
    }
}
