package me.copimine.fabric.dungeon;

import me.copimine.dungeon.domain.Cuboid;

public final class SelectionExpansionTest {
    public static void main(String[] args) {
        // The wand corners are reversed on X and Z, but not Y.
        var reversed = new Cuboid(9, 60, 12, 4, 65, 2);
        var axes = new String[]{"west","east","down","up","north","south"};
        Cuboid[] expected = {
            new Cuboid(1,60,2,9,65,12), new Cuboid(4,60,2,12,65,12),
            new Cuboid(4,57,2,9,65,12), new Cuboid(4,60,2,9,68,12),
            new Cuboid(4,60,-1,9,65,12), new Cuboid(4,60,2,9,65,15)
        };
        for(int i=0;i<axes.length;i++){
            check(SelectionExpansion.apply(reversed,axes[i],3).equals(expected[i]), axes[i]);
            check(SelectionExpansion.apply(new Cuboid(4,65,2,9,60,12),axes[i],3)
                    .equals(expected[i]), "opposite click order " + axes[i]);
        }
        var point = new Cuboid(-4,-2,-1,-4,-2,-1);
        check(SelectionExpansion.apply(point,"down",1).equals(new Cuboid(-4,-3,-1,-4,-2,-1)),
                "single block downward");
        check(SelectionExpansion.apply(point,"east",256).equals(new Cuboid(-4,-2,-1,252,-2,-1)),
                "maximum step is allowed");
        rejects(point,"west",0);
        rejects(point,"west",257);
        rejects(point,"back",1);
        System.out.println("SelectionExpansionTest PASS");
    }
    private static void rejects(Cuboid area, String axis, int amount){
        try {
            SelectionExpansion.apply(area,axis,amount);
            throw new AssertionError("accepted invalid expansion");
        } catch(IllegalArgumentException expected) {}
    }
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
}
