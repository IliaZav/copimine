package me.copimine.client;

/** Subtract integer ticks before entering fractional render space. */
final class WaveFiveFogClock {
    private WaveFiveFogClock(){}
    static double elapsed(long gameTime,long arrived,float partial){
        if(gameTime<arrived||!Float.isFinite(partial)||partial<0||partial>1)return -1;
        long delta;
        try{delta=Math.subtractExact(gameTime,arrived);}catch(ArithmeticException ignored){return -1;}
        return delta+((double)partial);
    }
}
