package me.copimine.fabric.event;
import me.copimine.fabric.RiftMobs.Guardian;
public final class KilnFire {
 private static boolean kiln(Guardian g){return g.phase()>=2;}
 public static boolean immune(boolean normal,Guardian g){return normal||kiln(g);}
 public static boolean show(boolean normal,Guardian g){return normal&&!kiln(g);}
 public static void cool(Guardian g){if(kiln(g)){g.clearFire();if(!g.level().isClientSide())g.setSharedFlagOnFire(false);}}
}