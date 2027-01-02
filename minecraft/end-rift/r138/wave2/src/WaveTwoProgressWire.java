package me.copimine.fabric.event;

/** Presentation only. This mask is never accepted from clients or saved to the world. */
public final class WaveTwoProgressWire {
    private WaveTwoProgressWire(){}
    public static final int PRESENT=1<<23, AWAY=1<<22;
    public static final int MASK=PRESENT|AWAY|(3<<20)|(63<<14)|(63<<8);
    public static int encode(int flags,int group,int remaining,int total){
        if(group<0||group>2||total<1||total>63||remaining<0||remaining>total)return flags;
        return (flags&~MASK)|PRESENT|(group<<20)|(total<<14)|(remaining<<8);
    }
    public static int group(int f){return (f>>>20)&3;}
    public static int remaining(int f){return (f>>>8)&63;}
    public static int total(int f){return (f>>>14)&63;}
    public static boolean visible(int wave,int f){return wave==2&&(f&PRESENT)!=0&&group(f)<=2&&total(f)>0&&remaining(f)<=total(f);}
}
