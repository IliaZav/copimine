package me.copimine.client;

/** The top row catches the impact first. Plates behind it settle with progressively less energy. */
public final class RiftRamArmorAnimationPolicy {
    public static final int PLATE_COUNT=7;
    public static final float REACTION_TICKS=12;
    private RiftRamArmorAnimationPolicy(){}
    public static boolean reactionActive(float age){return age>=0&&age<=REACTION_TICKS;}
    public static float breakKnock(int plate,float age){
        if(!reactionActive(age))return 0;
        double delay=Math.floorMod(plate,7)*.29;
        double t=Math.max(0,age-delay);
        return (float)((plate%2==0?1:-1)*.195*Math.sin(t*1.14)*Math.exp(-t*.21)*(1-age/12f));
    }
    public static float rattle(int plate,int stage,float step,float speed){
        double amp=Math.clamp(speed*2.2,0,1)*(.009+.004*clampStage(stage));
        double gait=step*.6662+plate*.81;
        return (float)(amp*(Math.sin(gait)+.31*Math.sin(gait*2.02-.35)));
    }
    public static float plateRotation(int i,int stage,float age,float step,float speed){
        return breakKnock(i,age)+rattle(i,stage,step,speed);
    }
    public static float loosenessOffset(int i,int stage){
        return (i%2==0?-1:1)*.0024f*clampStage(stage);
    }
    public static int clampStage(int stage){return Math.clamp(stage,0,PLATE_COUNT);}
}
