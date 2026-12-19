package me.copimine.fabric.waves12;

/** Existing Fx RGB field; nonmatching legacy swatches simply mean a dormant thread. */
public final class FocusMaterial {
    private FocusMaterial(){}
    private static final int[] RGB={0x887d8d,0x948099,0xa18ca3,0xb09ba9,0xc0adad};
    public static int stage(int ticks){return ticks<=0?0:Math.min(4,1+ticks/75);}
    public static int rgb(int stage){return RGB[Math.max(0,Math.min(4,stage))];}
    public static int decode(int rgb){for(int i=1;i<RGB.length;i++)if(RGB[i]==(rgb&0xffffff))return i;return 0;}
    public static double visualClock(long tick,float partial) {return (double)tick+(double)partial;}
}
