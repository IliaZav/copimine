package me.copimine.fabric.event;

import java.util.Arrays;
import java.util.BitSet;

public final class GuardianEscapeContractTest {
    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        int[] floors = new int[24];
        Arrays.fill(floors,64*16);
        var grid = InfernoGeometry.grid(0,0,floors.length,1,0,0,24,50,50,floors,(a,b)->true);
        var safe = new BitSet();
        safe.set(16);
        var routes = InfernoGeometry.walk(grid,safe,false);
        check(GuardianEscape.reachable(routes,0,i->true,(a,b)->true), "long legal route accepted");
        check(GuardianEscape.reachable(routes,16,i->true,(a,b)->false), "safe needs no outgoing edge");
        check(!GuardianEscape.reachable(routes,0,i->i!=4,(a,b)->true), "removed hot approach support");
        check(!GuardianEscape.reachable(routes,0,i->true,(a,b)->a!=7), "new wall in hot approach");
        check(!GuardianEscape.reachable(routes,0,i->i!=16,(a,b)->true), "lost safe-floor support");
        check(!GuardianEscape.reachable(routes,-1,i->true,(a,b)->true), "no floor refuses");
        check(!GuardianEscape.reachable(routes,floors.length,i->true,(a,b)->true), "out of grid refuses");
        var tooLong = new BitSet();
        tooLong.set(20);
        check(!GuardianEscape.reachable(InfernoGeometry.walk(grid,tooLong,false),0,i->true,(a,b)->true),
                "maximum legal escape path");
        System.out.println("GUARDIAN OVERLOAD ESCAPE PASS: changed hot edges, changed safe support and disconnected floor fail closed");
    }
}
