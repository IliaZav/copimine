package me.copimine.fabric.event;

import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import static me.copimine.fabric.event.GuardianDirector.Skill.*;

/** One immutable attack frame per commitment. Damage, facing and cues use this frame. */
final class GuardianStrikes {
    private final RiftService service;
    private Vec3 origin,muzzle;
    private static final double CHEST_HEIGHT=2.55;
    private double angle,range,half;
    private java.util.List<Vec3> shots=java.util.List.of();
    private ArenaConfig arena;
    private java.util.List<LateGuardianGeometry.Vent> vents=java.util.List.of();
    private final java.util.Set<java.util.UUID> furnaceWaveHit=new java.util.HashSet<>();
    GuardianStrikes(RiftService service){this.service=service;}
    void lock(Guardian boss,GuardianDirector.Cast c,ArenaConfig arena){
        this.arena=arena;
        GuardianHazardSafety.clearBeam(service);
        shots=java.util.List.of();
        furnaceWaveHit.clear();
        vents=java.util.List.of();
        origin=boss.position();
        angle=Math.atan2(c.z()-origin.z,c.x()-origin.x);
        range=c.skill()==CRUSH?6:5.4;
        half=switch(c.skill()){case CLEAVE->1.9;case CRUSH->.53;case SHOVE->1.25;default->.96;};
        muzzle=origin.add(Math.cos(angle)*.78,CHEST_HEIGHT,Math.sin(angle)*.78);
        if(c.skill().physical()){
            service.bossSound(origin.x,origin.y,origin.z,SoundEvents.RAVAGER_AMBIENT,1,
                    c.skill()==CRUSH?.49f:c.skill()==SHOVE?.96f:c.skill()==SWIPE?.82f:.67f);
            arc(c.skill().impact,boss.phase()==0 && c.skill()==SWIPE?0xE2B38C:0xBB87FF,"guardian_wind");
        } else if(c.skill()==BEAM){
            var toward=new Vec3(c.x(),c.y(),c.z()).subtract(muzzle).normalize();
            var end=muzzle.add(toward.scale(Math.min(64,arena.radius()*1.5)));
            var stop=boss.level().clip(new net.minecraft.world.level.ClipContext(muzzle,end,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,boss)).getLocation();
            GuardianHazardSafety.rememberBeam(service,muzzle,stop);
            service.bossEffect(Protocol.Fx.BEAM,muzzle.x,muzzle.y,muzzle.z,stop.x,stop.y,stop.z,
                    0x9E81F4,c.skill().impact,"guardian_beam_warn");
        } else if(c.skill()==CHEST || c.skill()==FAN){
            var fan=c.skill()==FAN;
            var velocities=GuardianProjectilePattern.lock(c.skill(),muzzle,new Vec3(c.x(),c.y(),c.z()));
            var warned=new java.util.ArrayList<Vec3>(velocities.size());
            var center=new Vec3(arena.x(),arena.y(),arena.z());
            for(var velocity:velocities){
                var end=GuardianProjectilePattern.edge(muzzle,velocity,center,arena.radius()+2);
                var stop=boss.level().clip(new net.minecraft.world.level.ClipContext(muzzle,end,
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE,boss)).getLocation();
                if(stop.distanceToSqr(muzzle)<=.09)continue;
                warned.add(velocity);
                service.bossEffect(Protocol.Fx.BEAM,muzzle.x,muzzle.y,muzzle.z,stop.x,stop.y,stop.z,
                        fan?0xCDB2EA:0xF9B8A0,c.skill().impact,fan?"guardian_fan_ray":"guardian_shot_warn");
            }
            // The release loop consumes the same Vec3 list as before, but only for shown rays.
            shots=java.util.List.copyOf(warned);
        } else if(c.skill()==FURNACE && boss.phase()==2){
            vents=LateGuardianGeometry.fissure(new Vec3(c.x(),c.y()-1,c.z()),angle,arena,
                    (x,z)->service.bossHazardFloor(x,z,c.y()-1));
        } else if(c.skill()==SLAM){
            service.bossEffect(Protocol.Fx.ARC,origin.x,origin.y+.12,origin.z,14,angle,Math.PI,
                    0xF5BA72,c.skill().impact,"guardian_slam_warn");
        }
    }
    Vec3 origin(){return origin;}
    Vec3 muzzle(){return muzzle;}
    java.util.List<Vec3> shots(){return shots;}
    void faceLocked(Guardian boss){
        float yaw=(float)Math.toDegrees(angle)-90;
        boss.setYRot(yaw);boss.setYHeadRot(yaw);boss.setYBodyRot(yaw);
    }
    private void arc(int life,int tint,String label){
        service.bossEffect(Protocol.Fx.ARC,origin.x,origin.y+.18,origin.z,range,angle,half,tint,life,label);
    }
    void resolve(Guardian boss,GuardianDirector.Cast c,long now){
        int age=(int)(now-c.start());
        if(c.skill()==FURNACE){
            if(boss.phase()==2){fissure(boss,c,age);return;}
            int count=9;
            if(age>=c.skill().impact && (age-c.skill().impact)%4==0)furnaceWaveHit.clear();
            for(int i=0;i<count;i++){
                int due=c.skill().impact+i*4;
                if(age!=due && age!=due-22)continue;
                double x=origin.x+Math.cos(angle)*(3+i*3.4);
                double z=origin.z+Math.sin(angle)*(3+i*3.4);
                if(arena.distanceSqr(x,z)>Math.pow(arena.radius()-1,2))continue;
                double y=service.bossGround(x,z);
                if(age<due){
                    service.bossEffect(Protocol.Fx.RING,x,y+.12,z,2.4,0,0,0xFFA34A,22,"guardian_furnace_warn");
                    continue;
                }
                service.bossEffect(Protocol.Fx.GEYSER,x,y,z,2.4,8,0,0xFF6326,23,"fissure");
                service.bossSound(x,y,z,SoundEvents.GENERIC_EXPLODE.value(),1,.72f);
                for(var p:service.bossPlayers())if(Math.hypot(p.getX()-x,p.getZ()-z)<=2.4 &&
                        p.getY()>=y-1 && p.getY()<y+7 && !furnaceWaveHit.contains(p.getUUID())
                        && service.bossClear(boss,new Vec3(x,y+.3,z),p.position().add(0,.35,0)) && service.bossDamage(p,boss,10)){
                    furnaceWaveHit.add(p.getUUID());
                    p.push(0,.52,0);p.syncVelocity=true;
                }
            }
            return;
        }
        if(age!=c.skill().impact)return;
        arc(9,0xFFEAC1,"guardian_hit");
        service.bossSound(origin.x,origin.y,origin.z,SoundEvents.RAVAGER_ATTACK,1.35f,c.skill()==CRUSH?.54f:.85f);
        for(var p:service.bossPlayers()){
            var v=p.position().subtract(origin);
            if(!GuardianDirector.strikeHeight(c.skill(),boss.phase(),v.y) || !GuardianDirector.inArc(v.x,v.z,angle,range,half)
                    || !service.bossClear(boss,origin.add(0,1.15,0),p.position().add(0,.95,0)))continue;
            if(service.bossDamage(p,boss,c.skill()==CRUSH?16:c.skill()==SHOVE?7:10)){
                p.knockback(c.skill()==SHOVE?1.7:.45,-v.x,-v.z,p.damageSources().mobAttack(boss),5);
                service.bossEffect(Protocol.Fx.DEBRIS,p.getX(),p.getY()+1,p.getZ(),0,0,0,0xFFDBAD,9,"contact");
            }
        }
    }
    private void fissure(Guardian mob,GuardianDirector.Cast c,int age){
        if(age==c.skill().impact || age==c.skill().impact+LateGuardianGeometry.FISSURE_SECOND)furnaceWaveHit.clear();
        boolean announced=false;
        for(var vent:vents){
            var v=vent.base();
            int release=c.skill().impact+vent.delay();
            if(age==release-LateGuardianGeometry.FISSURE_WARNING){
                service.bossEffect(Protocol.Fx.ARC,v.x,v.y+.035,v.z,LateGuardianGeometry.VENT_RADIUS,
                    angle,Math.PI,0xF5A254,LateGuardianGeometry.FISSURE_WARNING,"guardian_fissure_warn");
                if(!announced)service.bossSound(v.x,v.y,v.z,SoundEvents.AMETHYST_BLOCK_CHIME,1.3f,.62f);
                announced=true;
            }
            if(age!=release)continue;
            double floor=service.bossHazardFloor(v.x,v.z,v.y);
            if(!Double.isFinite(floor) || Math.abs(floor-v.y)>.25)continue;
            service.bossEffect(Protocol.Fx.GEYSER,v.x,v.y,v.z,LateGuardianGeometry.VENT_RADIUS,
                    LateGuardianGeometry.VENT_HEIGHT,0,0xF87539,20,"guardian_fissure_live");
            if(!announced)service.bossSound(v.x,v.y,v.z,SoundEvents.GENERIC_EXPLODE.value(),1.15f,.76f);
            announced=true;
            for(var p:service.bossPlayers())if(!furnaceWaveHit.contains(p.getUUID())
                    && LateGuardianGeometry.insideVent(p.position(),v)
                    && service.bossClear(mob,v.add(0,.35,0),p.position().add(0,.35,0))
                    && service.bossDamage(p,mob,10)){
                furnaceWaveHit.add(p.getUUID());
                p.push(0,.49,0);p.syncVelocity=true;
            }
        }
    }

}
