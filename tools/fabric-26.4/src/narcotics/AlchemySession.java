package me.copimine.fabric.narcotics;

/**
 * Pure, deterministic alchemy state for the native laboratory.
 *
 * <p>Energy, stability and the rune dial are independent resources. A player
 * cannot simply wait for a timer: every action changes at least two resources
 * and the next target depends on the stage.</p>
 */
public record AlchemySession(int seed,int stage,int energy,int stability,int dial,int focus,
                             int quality,int actions,boolean failed) {
    public static final int STAGES=4;
    public enum Action { RUNE, PULSE, VENT, STABILIZE }

    public static AlchemySession begin(int seed){
        return new AlchemySession(Math.floorMod(seed,997),0,58,72,Math.floorMod(seed,7),12,0,0,false);
    }
    public int target(){return Math.floorMod(seed/7+3*stage+1,7);}
    public int ideal(){return 42+Math.floorMod(seed*17+stage*19,42);}
    public boolean finished(){return stage>=STAGES&&!failed;}
    public int quality(){return Math.clamp(quality,0,100);}

    public AlchemySession act(Action action){
        if(failed||finished())throw new IllegalStateException("batch is closed");
        int e=energy,s=stability,d=dial,q=quality,f=focus;
        boolean hit=false;
        boolean bad=failed;
        f--;
        switch(action){
            case RUNE -> {d=Math.floorMod(d+1,7);e+=4;s-=2;
                if(d==target()){hit=true;f+=1;q+=11;}}
            case PULSE -> {d=Math.floorMod(d+3,7);e+=12;s-=7;
                if(d==target()){hit=true;f+=2;q+=14;}}
            case VENT -> {e-=24;s-=3;}
            case STABILIZE -> {e-=9;s+=18;}
        }
        if(hit && Math.abs(e-ideal())<=10){q+=9;s+=5;}
        if(e>100||f<0)bad=true;
        e=Math.clamp(e,0,100);s=Math.clamp(s,0,100);f=Math.max(0,f);
        int nextStage=stage+1;
        if(stage<STAGES-1&&f<=0){bad=true;}
        if(e<=0||s<=0){bad=true;}
        return new AlchemySession(seed,hit?nextStage:stage,e,s,d,f,Math.clamp(q,0,100),actions+1,bad);
    }
    /** Result quality after a completed batch; failures never produce a rare item. */
    public int finalQuality(){
        if(failed||!finished())return 0;
        return Math.clamp(quality+stability/4+energy/8,0,100);
    }
}