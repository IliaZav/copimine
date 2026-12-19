package me.copimine.fabric.test;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import me.copimine.fabric.WaveSevenCastFrame;
import net.minecraft.world.entity.Entity;

/** Fixture-only read of the real tracked actor at construction, before asynchronous delivery. */
public final class TrialSceneSnapshot {
    private TrialSceneSnapshot(){}
    private static final Map<Class<?>,Field> BODY_FIELDS=new LinkedHashMap<>();
    private static final Map<WaveSevenCastFrame,Map<Integer,TrialPeers.NativeShot>> SNAPSHOTS=new WeakHashMap<>();

    public static void capture(WaveSevenCastFrame frame,Iterable<?> nativeLeases){
        if(frame.shots().isEmpty())return;
        var nativeShots=new LinkedHashMap<Integer,TrialPeers.NativeShot>();
        for(var lease:nativeLeases){
            try{
                var field=BODY_FIELDS.get(lease.getClass());
                if(field==null){
                    field=lease.getClass().getDeclaredField("body");
                    if(!field.trySetAccessible())throw new IllegalAccessException(field.toString());
                    BODY_FIELDS.put(lease.getClass(),field);
                }
                var e=(Entity)field.get(lease);
                if(!e.isAlive()||e.isRemoved()||!e.level().dimension().identifier().toString().equals(frame.dimension()))continue;
                nativeShots.put(e.getId(),TrialPeers.nativeShot(e,frame.generation()));
            }catch(ReflectiveOperationException defect){
                throw new IllegalStateException("only the test observer could not access a Wave VII native lease",defect);
            }
        }
        SNAPSHOTS.put(frame,nativeShots);
    }

    static TrialPeers.NativeShot nativeShot(WaveSevenCastFrame frame,int id){
        return SNAPSHOTS.getOrDefault(frame,Map.of()).get(id);
    }
}
