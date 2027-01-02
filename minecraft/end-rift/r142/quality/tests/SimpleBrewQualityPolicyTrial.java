package me.copimine.fabric.brew;
public final class SimpleBrewQualityPolicyTrial{
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void verify(){
        var g=new SimpleBrewState.Group();g.mask=1;
        check(g.quality()==100);
        for(int t=0;t<60;t++)g.waiting();check(g.quality()==100);
        for(int t=0;t<400;t++)g.waiting();check(g.quality()==80);
        g.mask=3;for(int t=0;t<460;t++)g.waiting();check(g.quality()==60);
        for(int t=0;t<1040;t++)g.unstable();check(g.quality()==35);
        check(g.copy().quality()==35);g.reset();check(g.quality()==100);
    }
}
