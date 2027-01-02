package me.copimine.fabric.event;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;

/** This marker is cosmetic metadata on the fire charge, not authority to deal damage or credit. */
public final class ObeliskBallMotion {
    private static final CustomData BALL;
    static {var t=new CompoundTag();t.putBoolean("copimine_w4_linear",true);BALL=CustomData.of(t);}
    private ObeliskBallMotion(){}
    public static void mark(ObeliskBall b){var item=b.getItem().copy();item.set(DataComponents.CUSTOM_DATA,BALL);b.setItem(item);}
    /** Delay tracking until owner, straight velocity and cosmetic marker all exist for initial pairing. */
    public static boolean prepare(net.minecraft.server.level.ServerLevel level,net.minecraft.world.entity.Entity e){
        if(!(e instanceof ObeliskBall b) || b.level()!=level)return false;mark(b);return true;
    }
    public static boolean track(ObeliskBall b){
        return b.level() instanceof net.minecraft.server.level.ServerLevel level && b.getOwner()!=null &&
            b.getDeltaMovement().lengthSqr()>.001 && level.addFreshEntity(b);
    }
    public static boolean marked(LargeFireball b){return b.isNoGravity() && BALL.equals(b.getItem().get(DataComponents.CUSTOM_DATA));}
    /** Exact same tick integrator as the server. Walls, attacks and rebounds are still decided by WaveFourFlight. */
    public static boolean clientStep(Object entity){
        if(!(entity instanceof LargeFireball b) || !b.level().isClientSide() || !marked(b))return false;
        b.baseTick();var vel=b.getDeltaMovement();var from=b.position();var to=from.add(vel);b.setPos(to);WaveFourVisualMotion.step(b,from,to);
        if((b.tickCount&1)==0)b.level().addParticle(ParticleTypes.SMOKE,b.getX(),b.getY()+.18,b.getZ(),0,.012,0);
        return true;
    }
}
