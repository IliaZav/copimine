package me.copimine.client;

import static me.copimine.client.RamHudLayout.Plate.*;

/** Snapshot -> HUD semantics in pure Java. Does not launch Minecraft. */
public final class RamHudLayoutTest {
    private static void want(boolean condition,String name){if(!condition)throw new AssertionError(name);}
    public static void main(String[] args){
        long origin=900_000_000L;
        var full=RamHudLayout.observe(null,19,100,0,7,1f,origin);
        want(full!=null&&!full.exposed()&&!full.hasHealth()&&full.hpPixels()==0,"protected UI must not imply damage or an HP window");
        for(int p=0;p<7;p++)want(full.plate(p,origin)==INTACT,"seven intact independent plates");
        var first=RamHudLayout.observe(full,19,101,1,7,.99f,origin);
        want(first.plate(0,origin)==CRACK&&first.plate(1,origin)==INTACT,"only server-confirmed lost plate cracks");
        want(first.plate(0,origin+100_000_000)==SHED,"shed frame");
        want(first.plate(0,origin+235_000_000)==DUST,"clipped dust frame");
        want(first.plate(0,origin+390_000_000)==SOCKET,"expiry does not refill armour");
        var repeat=RamHudLayout.observe(first,19,102,1,7,.99f,origin+445_000_000);
        want(repeat.plate(0,origin+445_000_000)==SOCKET,"regular State sync must not restart effects");
        var skipped=RamHudLayout.observe(repeat,19,104,4,7,.86f,origin+450_000_000);
        want(skipped.plate(0,origin+450_000_000)==SOCKET&&skipped.plate(1,origin+450_000_000)==CRACK
            &&skipped.plate(2,origin+450_000_000)==CRACK&&skipped.plate(3,origin+450_000_000)==CRACK
            &&skipped.plate(4,origin+450_000_000)==INTACT,"multi-plate update has only confirmed individual deltas");
        want(RamHudLayout.observe(skipped,19,103,1,7,1f,origin+700_000_000)==skipped,"older snapshots cannot rewind presentation");
        var rollback=RamHudLayout.observe(skipped,19,105,2,7,1f,origin+800_000_000);
        want(rollback.plate(0,origin+800_000_000)==SOCKET&&rollback.plate(2,origin+800_000_000)==INTACT,"recovery resets fracture without pretending plates were broken again");
        var joined=RamHudLayout.observe(rollback,20,110,4,7,1f,origin);
        want(joined.plate(0,origin)==SOCKET&&joined.plate(3,origin)==SOCKET&&joined.plate(4,origin)==INTACT,
             "new encounter/reconnect does not replay the lost plates");
        var open=RamHudLayout.observe(joined,20,112,7,7,.69f,origin+100_000_000);
        want(open.exposed()&&open.hasHealth()&&open.hpPixels()==84&&"69%".equals(open.hpText()),"exact fraction in the revealed HP meter");
        var hurt=RamHudLayout.observe(open,20,113,7,7,.195f,origin+120_000_000);
        want(hurt.hpPixels()==24&&"19%".equals(hurt.hpText()),"real damage immediately reflected, no synthesized trailing fill");
        var tiny=RamHudLayout.observe(hurt,20,114,7,7,.003f,origin+130_000_000);
        want("<1%".equals(tiny.hpText()),"a living sliver cannot falsely say zero");
        var zero=RamHudLayout.observe(tiny,20,115,7,7,0f,origin+140_000_000);
        want(zero.hpPixels()==0&&"0%".equals(zero.hpText()),"real zero");
        var bad=RamHudLayout.observe(zero,20,116,7,7,Float.NaN,origin+150_000_000);
        want(bad.exposed()&&!bad.hasHealth()&&bad.hpPixels()==0&&"—".equals(bad.hpText()),"unknown value is not invented");
        want(RamHudLayout.observe(bad,20,117,7,5,.9f,origin)==null,"unknown armour contract rejected");
        want(RamHudLayout.observe(bad,20,117,-1,7,.9f,origin)==null,"negative progress rejected");
        for(int width:new int[]{160,320,480}){
            int x=RamHudLayout.centeredX(width);
            want(x>=2&&x+RamHudLayout.WIDTH<=width-2,"centering at logical width "+width);
        }
        want(RamHudLayout.PLATE_X+RamHudLayout.PLATES*RamHudLayout.PLATE_W<=RamHudLayout.WIDTH,"all seven fit");
        want(RamHudLayout.PLATE_Y+RamHudLayout.PLATE_H<=RamHudLayout.HP_Y,"fractures cannot obstruct the HP strip");
        want(RamHudLayout.HP_X+RamHudLayout.HP_W<RamHudLayout.WIDTH&&RamHudLayout.HP_Y+RamHudLayout.HP_H<RamHudLayout.HEIGHT,"HP strip fits atlas frame");
        System.out.println("RamHudLayoutTest PASS authoritative plates, status, hp, stale/recovery, 320px 2x");
    }
}
