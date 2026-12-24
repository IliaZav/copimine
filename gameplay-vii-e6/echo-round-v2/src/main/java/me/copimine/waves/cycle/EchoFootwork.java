package me.copimine.waves.cycle;

import java.util.ArrayDeque;

/** Delayed observation / committed footwork. Never read a current key, aim at a through-wall target, or
 * speed up player weapon cooldowns. Both the human and the double can be baited out of position. */
public final class EchoFootwork {
    public enum Move { HOLD, CLOSE, SIDE_LEFT, SIDE_RIGHT, BACKSTEP, GUARD, BREAK_GUARD, DRAW, RELEASE, SWING }
    public record Seen(long tick,double range,double vertical,boolean visible,boolean rushing,boolean shielding,boolean winding,float lateral){}
    public record Kit(boolean ranged,boolean shield,boolean axe,boolean arrows){}
    public record Decision(Move move,long observed,long next,boolean left){}
    // Actual telegraphs are remembered only once they have arrived through the reaction queue.
    // Time constant ≈20 observations: a changed habit will eventually beat the old counter.
    private float chargeHabit,guardHabit,strafeHabit; private int seenSamples;
    public record Style(float rush,float guard,float side,int samples){}
    public Style style(){return new Style(chargeHabit,guardHabit,strafeHabit,seenSamples);}
    private final int lag;private final ArrayDeque<Seen> samples=new ArrayDeque<>(6);
    private long next=Long.MIN_VALUE,shootAt=-1,readyAt=Long.MIN_VALUE,last=Long.MIN_VALUE;private boolean left;
    public EchoFootwork(long seed){int bucket=Math.floorMod(seed,8);lag=bucket<4?2:bucket<6?3:bucket==6?4:5;left=(seed&4)!=0;}
    public int delay(){return lag;}
    public void recover(long t,int weaponTicks){readyAt=t+weaponTicks;next=t+2;}
    public void reset(){samples.clear();shootAt=-1;chargeHabit=guardHabit=strafeHabit=0;seenSamples=0;next=readyAt=last=Long.MIN_VALUE;}
    public Decision tick(Seen now,Kit kit){
        long tick=now.tick;
        if(tick<0||now.range<0||!Double.isFinite(now.range)||!Double.isFinite(now.vertical)||!Float.isFinite(now.lateral))throw new IllegalArgumentException();
        if(tick<=last||last!=Long.MIN_VALUE&&tick-last!=1)reset();last=tick;
        samples.addLast(now);while(samples.size()>lag+1)samples.removeFirst();
        if(samples.size()<=lag)return new Decision(Move.HOLD,-1,tick+1,left);
        Seen p=samples.getFirst();
        if(p.visible){chargeHabit+=.055f*((p.rushing?1f:0f)-chargeHabit);guardHabit+=.055f*((p.shielding?1f:0f)-guardHabit);
           strafeHabit+=.055f*(Math.clamp(p.lateral*3f,-1f,1f)-strafeHabit);seenSamples++;}
        else{chargeHabit*=.985f;guardHabit*=.985f;strafeHabit*=.985f;}
        // Physical validity may veto a previously chosen shot, but does not let the Echo 'read' a feint.
        if(shootAt>=0){
            if(!now.visible||now.range>19||!kit.ranged||!kit.arrows){shootAt=-1;readyAt=tick+9;return d(Move.HOLD,p,tick+3);}
            if(tick>=shootAt){shootAt=-1;readyAt=tick+34;return d(Move.RELEASE,p,tick+4);}
            return d(Move.HOLD,p,shootAt);
        }
        if(tick<next)return d(Move.HOLD,p,next);
        next=tick+2;
        if(!p.visible)return d(Move.CLOSE,p,next);
        // Ranged opportunity is evaluated BEFORE the generic approach branch.
        if(kit.ranged&&kit.arrows&&p.range>=4&&p.range<=17&&now.visible&&now.range<=18&&tick>=readyAt){
            shootAt=tick+17;return d(Move.DRAW,p,shootAt);
        }
        if(Math.abs(p.vertical)>1.65)return d(Move.CLOSE,p,next);
        if(p.range>3.1){
          // A habitual rusher can induce an early brace and then bait it out; no client button reads.
          if(p.range<4.2&&p.rushing&&chargeHabit>.40f&&kit.shield){next=tick+6;return d(Move.GUARD,p,next);}
          return d(Move.CLOSE,p,next);
        }
        if(tick>=readyAt&&p.range<=2.68&&now.visible&&now.range<=3.1&&Math.abs(now.vertical)<=1.65){
            if(p.shielding&&kit.axe){readyAt=tick+23;return d(Move.BREAK_GUARD,p,readyAt);}
            if(!p.shielding){readyAt=tick+17;return d(Move.SWING,p,readyAt);}
        }
        if(p.rushing&&p.winding){next=tick+5;left=!left;return d(kit.shield?Move.GUARD:Move.BACKSTEP,p,next);}
        if(p.shielding&&Math.abs(p.lateral)>.035)left=p.lateral>0;
        else if(guardHabit>.55f&&Math.abs(strafeHabit)>.12f)left=strafeHabit<0; // flank the favoured guard side
        else if(Math.abs(strafeHabit)>.35f)left=strafeHabit>0;
        return d(left?Move.SIDE_LEFT:Move.SIDE_RIGHT,p,next);
    }
    private Decision d(Move m,Seen p,long n){return new Decision(m,p.tick,n,left);}
}
