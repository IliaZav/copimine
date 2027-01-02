package me.copimine.fabric.event;
import java.util.WeakHashMap;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.phys.Vec3;

/** Only the item sprite's submitted position; never the entity, its bounds, or interaction.
 * The native tracker may correct a whole tick after jitter. Reconcile gradually instead
 * of showing a doubled/reversed step. Do not smooth real turns, teleports or missing ticks. */
public final class WaveFourVisualMotion {
    private static final WeakHashMap<LargeFireball,Track> live=new WeakHashMap<>();
    static record Track(int tick, Vec3 start, Vec3 end, Vec3 velocity){}
    private WaveFourVisualMotion(){}
    static Track next(Track old,int tick,Vec3 rawStart,Vec3 rawEnd,Vec3 vel){
        if(old==null || tick!=old.tick+1 || old.velocity.subtract(vel).lengthSqr()>.04 || old.end.distanceToSqr(rawStart)>12.25)
            return new Track(tick,rawStart,rawEnd,vel);
        var predicted=old.end.add(vel);var offset=rawEnd.subtract(predicted);
        double n=offset.length(), adjust=Math.min(.09,Math.max(.00005,n*.24));
        var end=n<=adjust?rawEnd:predicted.add(offset.scale(adjust/n));
        return new Track(tick,old.end,end,vel);
    }
    static void step(LargeFireball b,Vec3 from,Vec3 to){live.put(b,next(live.get(b),b.tickCount,from,to,b.getDeltaMovement()));}
    public static Vec3 sample(LargeFireball b,float alpha){
        var t=live.get(b);return t==null || b.isRemoved() || t.tick!=b.tickCount?null:t.start.lerp(t.end,Math.clamp(alpha,0f,1f));
    }
}
