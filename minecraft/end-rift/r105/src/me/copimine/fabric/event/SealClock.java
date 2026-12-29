package me.copimine.fabric.event;

import java.lang.reflect.Field;
import net.minecraft.world.phys.Vec3;

/** Read the actual server cast. Its impact need not equal a vanilla Guardian pose's peak. */
public record SealClock(int age,int wind,int active,int recover,Vec3 heading) {
    public static final SealClock IDLE=new SealClock(0,0,0,0,Vec3.ZERO);
    private static Field access(Class<?> type,String name){
        try {
            var field=type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }catch(ReflectiveOperationException ex){throw new IllegalStateException(name,ex);}
    }
    private static final Field CAST=access(LastSealController.class,"cast");
    private static final Field START=access(CAST.getType(),"start"),WARN=access(CAST.getType(),"warn"),
        ACTIVE=access(CAST.getType(),"active"),RECOVER=access(CAST.getType(),"recover"),DIRECTION=access(CAST.getType(),"direction");
    static SealClock read(RiftService r){
        try{
            var controller=RiftEffects.SEAL.get(r);
            Object c=controller==null?null:CAST.get(controller);
            if(c==null)return IDLE;
            Vec3 d=(Vec3)DIRECTION.get(c);
            if(c instanceof LastSealController.Cast active&&active.family==LastSealController.Family.RING_WAVES)
                d=new Vec3(Math.cos(active.ringAxis),0,Math.sin(active.ringAxis));
            if(d==null||!Double.isFinite(d.lengthSqr()))d=Vec3.ZERO;
            return new SealClock(Math.clamp(r.bossTick()-START.getLong(c),0,10000),
                WARN.getInt(c), ACTIVE.getInt(c),RECOVER.getInt(c),d.normalize());
        }catch(IllegalAccessException ex){throw new IllegalStateException(ex);}
    }
}
