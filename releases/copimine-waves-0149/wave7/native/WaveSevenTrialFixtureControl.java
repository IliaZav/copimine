package me.copimine.fabric.test;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.WaveSevenCastFrame;
import me.copimine.fabric.event.ArenaConfig;
import me.copimine.fabric.event.RiftService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

final class WaveSevenTrialFixtureControl {
    private static Field field, owner;
    private static Method method;
    static boolean idle(Object controller, RiftMobs.Warden actor) throws ReflectiveOperationException {
        if(field==null) {
            field=controller.getClass().getDeclaredField("cast");field.setAccessible(true);
            owner=controller.getClass().getDeclaredField("owner");owner.setAccessible(true);
        }
        return owner.get(controller)==actor && field.get(controller)==null;
    }
    static long frontId(Object controller) throws ReflectiveOperationException {
        var cast=field.get(controller);
        var id=cast.getClass().getDeclaredMethod("id");
        id.setAccessible(true);
        return (long)id.invoke(cast);
    }

    static boolean prepare(Object controller, ServerLevel level, RiftService r, RiftMobs.Warden actor, ServerPlayer aim,
                           Vec3 foot, Vec3 origin) throws ReflectiveOperationException {
        if (method==null) {
            method=controller.getClass().getDeclaredMethod("prepare",ServerLevel.class,ArenaConfig.class,RiftMobs.Warden.class,
                    ServerPlayer.class,Vec3.class,Vec3.class,int.class,int.class,long.class);
            method.setAccessible(true);
        }
        return (boolean)method.invoke(controller,level,r.bossArena(),actor,aim,foot,origin,
                (int)WaveSevenCastFrame.WARDEN_FRONT,30,r.bossTick());
    }
}
