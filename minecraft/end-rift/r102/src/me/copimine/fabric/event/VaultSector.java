package me.copimine.fabric.event;

import net.minecraft.world.phys.Vec3;

/** Three telegraphed fissure sectors rotate among twelve bays. Safe geometry is outside the impact, never a pickup. */
public final class VaultSector {
    public static final int WIND=144, HIT=220, END=254;
    public static final double ARC=Math.PI/15, INNER=.38, OUTER=.93;
    public static int age(int engaged){return Math.floorMod(engaged-1,400);}
    public static double bearing(long run,int engaged,int lane){
        int shift=(Math.floorMod(run,4)+Math.max(0,engaged-1)/400)%4;
        return (shift+4*lane)*Math.PI/6;
    }
    public static boolean contains(Vec3 offset,double radius,long run,int engaged){
        double d=offset.horizontalDistance();
        if(Math.abs(offset.y)>3.5||d<INNER*radius||d>OUTER*radius)return false;
        for(int i=0;i<3;i++){
            double a=bearing(run,engaged,i);
            if(offset.x*Math.cos(a)+offset.z*Math.sin(a)>=d*Math.cos(ARC))return true;
        }
        return false;
    }
}
