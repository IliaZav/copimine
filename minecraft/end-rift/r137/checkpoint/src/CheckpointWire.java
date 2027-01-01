package me.copimine.fabric.event;

/** Reserved State.flags bits 8..18, only on WAVE_1 packets; existing bits 0..3 untouched. */
public final class CheckpointWire {
    private CheckpointWire(){}
    public static final int TICKS_SHIFT=8, TICKS_MASK=511, ACTIVE=1<<17, PRESENT=1<<18;
    public static int encode(int flags,int ticks,boolean active){
        if((flags&8)==0)return flags;
        return flags|PRESENT|(Math.clamp((long)ticks,0,300)<<TICKS_SHIFT)|(active?ACTIVE:0);
    }
    public static boolean present(int flags){return (flags&PRESENT)!=0;}
    public static boolean active(int flags){return (flags&ACTIVE)!=0;}
    public static int ticks(int flags){return Math.clamp((long)((flags>>>TICKS_SHIFT)&TICKS_MASK),0,300);}
    public static boolean visible(int flags){return present(flags)&&(active(flags)||ticks(flags)>0);}
}
