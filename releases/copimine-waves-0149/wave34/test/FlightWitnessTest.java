package me.copimine.fabric.event;

import java.util.List;

public final class FlightWitnessTest {
    record Session(String account) {}
    static void must(boolean value, String clue) { if (!value) throw new AssertionError(clue); }
    public static void main(String[] args) {
        Session target = new Session("A"), reconnected = new Session("A"), helper = new Session("B"), late = new Session("C");
        var flight = new WaveFourCommit.Flight<>(target,List.of(target,helper));
        must(target.equals(reconnected) && target != reconnected,"same account/unique session");

        must(flight.active(p -> p == target || p == helper),"original target active");
        must(!flight.active(p -> p == reconnected || p == helper),"replacement cannot inherit shot");
        must(!flight.witnessed(late) && !flight.witnessed(reconnected),"late/reconnected players cannot parry old shot");
        must(flight.contacts(List.of(target,reconnected,late,helper),p -> p != target).equals(List.of(helper)),
             "contact rejects both non-witnessed or currently ineligible");
        flight.reflectedBy(late);
        must(flight.active(p -> p == target),"late reflector cannot become owner");
        flight.reflectedBy(helper);
        must(flight.active(p -> p == helper) && !flight.active(p -> p == target),"valid reflection is owned by current reflector");
        System.out.println("WAVE4_EXACT_WITNESS_FIXTURE_PASS original=true reconnect=false late=false allyParry=true");
    }
}
