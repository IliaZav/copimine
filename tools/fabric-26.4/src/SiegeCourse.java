package me.copimine.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.*;
import static me.copimine.fabric.SiegeDrive.*;

/** Operator drill on a flat pad. Temporary physical actors only, never writes blocks. */
final class SiegeCourse {
    final ServerPlayer owner;
    final RiftMobs.Ram ram;
    final Vec3 center;
    final Vec3 axis;
    RiftMobs.Tower tower;
    SiegeDrive drive;
    int tick,delay,stage;
    double run;
    int blocked;
    private SiegeCourse(ServerPlayer p,RiftMobs.Ram r,Vec3 axis) {
        owner=p;
        ram=r;
        center=p.position();
        this.axis=axis;
    }
    static SiegeCourse start(ServerPlayer p) {
        if(!p.onGround() || p.isSpectator())return null;
        var level=p.level();
        var axis=p.getLookAngle().multiply(1,0,1).normalize();
        if(axis.lengthSqr()<.9)return null;
        var ram=RiftMobs.RAM.create(level,EntitySpawnReason.COMMAND);
        if(ram==null)return null;
        ram.snapTo(p.position().add(axis.scale(11)),p.getYRot()+180,0);
        ram.setNoAi(true);
        ram.setPermanentlyInvulnerable(true);
        var course=new SiegeCourse(p,ram,axis);
        if(!course.clear(ram) || !level.addFreshEntity(ram))return null;
        if(!course.raise()) { course.close(); return null; }
        return course;
    }
    boolean clear(Entity actor) {
        var world=owner.level();
        var box=actor.getBoundingBox();
        if(!world.getWorldBorder().isWithinBounds(box) || !world.hasChunksAt(BlockPos.containing(box.minX,box.minY,box.minZ),
                BlockPos.containing(box.maxX,box.maxY,box.maxZ)) || !world.noCollision(actor,box)
                || !world.getEntities(actor,box,e->e instanceof LivingEntity).isEmpty())return false;
        for(double x=box.minX+.05;x<box.maxX;x+=.5)for(double z=box.minZ+.05;z<box.maxZ;z+=.5){
            var foot=new AABB(x,box.minY-.09,z,x+.04,box.minY,z+.04);
            if(world.noCollision(actor,foot))return false;
        }
        return true;
    }
    boolean raise() {
        var world=owner.level();
        var type=stage<4?RiftMobs.TOWER:RiftMobs.KEEP;
        var target=type.create(world,EntitySpawnReason.COMMAND);
        if(target==null)return false;
        double a=stage*Math.PI/2;
        var pos=center.add(axis.yRot((float)a).scale(-11));
        target.snapTo(pos,0,0);
        target.form(stage);
        target.animate(false);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPermanentlyInvulnerable(true);
        if(!clear(target)||!world.addFreshEntity(target)){
            if(stage==0 || ++blocked>30)return false;
            if(blocked%5==1)owner.sendSystemMessage(Component.literal("Освободите место для башни • "+target.blockPosition().toShortString()));
            delay=19;
            return true;
        }
        blocked=0;
        tower=target;
        delay=55;
        sound(target,SoundEvents.BEACON_ACTIVATE,.6f);
        return true;
    }
    void close() {
        ram.discard();
        if(tower!=null)tower.discard();
    }
    void sound(Entity e,SoundEvent event,float pitch) {
        owner.level().playSound(null,e.blockPosition(),event,SoundSource.HOSTILE,1.5f,pitch);
    }
    double contact(Entity e,Vec3 step) {
        var b=e.getBoundingBox();
        var r=ram.getBoundingBox();
        if(r.maxY<=b.minY || r.minY>=b.maxY)return Double.POSITIVE_INFINITY;
        return sweep(step.x,step.z,b.minX-r.maxX,b.minZ-r.maxZ,b.maxX-r.minX,b.maxZ-r.minZ);
    }
    boolean advance() {
        if(++tick>20*600 || owner.hasDisconnected() || !owner.isAlive() || owner.isSpectator()
                || !ram.isAlive() || owner.level()!=ram.level() || owner.position().distanceToSqr(center)>36*36
                || ram.position().distanceToSqr(center)>36*36 || Math.abs(ram.getY()-center.y)>.3
                || (tower!=null&&!tower.isAlive()))return false;
        if(delay>0){delay--;return true;}
        if(tower!=null && tower.collapsing()) {
            tower.discard();
            tower=null;
        }
        if(stage==7)return false;
        if(tower==null)return raise();
        var delta=owner.position().subtract(ram.position());
        if(drive==null)drive=new SiegeDrive(ram.getYRot());
        var s=drive.advance(delta.x,delta.z);
        ram.setYRot(s.yaw());
        ram.setYBodyRot(s.yaw());
        ram.setYHeadRot(s.yaw());
        if(s.age()==0) {
            ram.motion(s.phase().ordinal()+1);
            switch(s.phase()) {
                case AIMING -> { run=0; sound(ram,SoundEvents.RAVAGER_AMBIENT,.75f); }
                case BRACING -> sound(ram,SoundEvents.RAVAGER_ROAR,.7f);
                case RUNNING -> sound(ram,SoundEvents.RAVAGER_ATTACK,.8f);
                case DONE -> { drive=null; ram.motion(0); delay=15; }
                default -> {}
            }
        }
        if(s.phase()!=Phase.RUNNING)return true;
        var step=new Vec3(s.dx(),0,s.dz());
        double towerAt=contact(tower,step), playerAt=contact(owner,step);
        double fraction=Math.min(1,Math.min(towerAt,playerAt));
        var move=step.scale(Math.max(0,fraction-1e-5));
        var world=owner.level();
        var path=ram.getBoundingBox().expandTowards(move);
        var next=ram.getBoundingBox().move(move);
        if(ram.position().add(move).distanceToSqr(center)>23*23 || !world.getWorldBorder().isWithinBounds(path) || !world.noCollision(ram,path)
                || world.noCollision(ram,next.move(0,-.08,0)) || world.containsAnyLiquid(next)) {
            drive.finish(Impact.WALL);
            sound(ram,SoundEvents.ANVIL_LAND,.75f);
            return true;
        }
        var from=ram.position();
        ram.move(MoverType.SELF,move);
        if(ram.position().distanceToSqr(from.add(move))>1.e-8){
            drive.finish(Impact.WALL);
            return true;
        }
        run+=move.length();
        if(towerAt<=1 && towerAt<=playerAt && run<4) {
            drive.finish(Impact.WALL);
            return true;
        }
        if(towerAt<=1 && towerAt<=playerAt && drive.finish(Impact.TOWER)) {
            sound(tower,SoundEvents.GENERIC_EXPLODE.value(),.65f);
            stage++;
            ram.form(stage);
            owner.sendSystemMessage(Component.literal("Броня тарана  "+(7-stage)+" / 7"));
            if(stage<=4 || stage==7) {
                tower.animate(true);
            } else tower.form(stage);
            drive=null;
            ram.motion(4);
            delay=40;
        } else if(playerAt<=1 && drive.finish(Impact.PLAYER)) {
            sound(ram,SoundEvents.RAVAGER_STUNNED,.9f);
            if(owner.hurtServer(world,ram.damageSources().mobAttack(ram),6)) {
                owner.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,40));
                owner.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,100,6));
            }
            ram.motion(4);
            delay=100;
        } else if(s.age()%4==0) sound(ram,SoundEvents.RAVAGER_STEP,.7f);
        return true;
    }
}
