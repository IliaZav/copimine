package me.copimine.fabric.narcotics;

/** Three fantasy sigils. Each step mutates both the dial and the next target. */
public record Resonance(int seed,int stage,int dial,int focus) {
    public static Resonance begin(int seed){return new Resonance(seed,0,Math.floorMod(seed,7),3);}
    public int target(){return Math.floorMod(seed/7+3*stage+1,7);}
    public int delta(int key){return switch(key){case 0->1;case 1->3;case 2->-2;default->throw new IllegalArgumentException();};}
    public Resonance step(int key){
        if(finished()||focus<=0)throw new IllegalStateException();
        int next=Math.floorMod(dial+delta(key),7);
        boolean hit=next==target();
        return new Resonance(seed,stage+(hit?1:0),next,focus-(hit?0:1));
    }
    public boolean finished(){return stage==3;}
}
