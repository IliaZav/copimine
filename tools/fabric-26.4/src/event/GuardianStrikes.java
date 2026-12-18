package me.copimine.fabric.event;

import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs.Guardian;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import static me.copimine.fabric.event.GuardianDirector.Skill.*;

/** One immutable attack frame per commitment. Damage, facing and cues use this frame. */
final class GuardianStrikes {
    private final RiftService service;
    private Vec3 origin;
    private double angle,range,half;
    private ArenaConfig arena;
    GuardianStrikes(RiftService service){this.service=service;}
    void lock(Guardian boss,GuardianDirector.Cast c,ArenaConfig arena){
        this.arena=arena;
        origin=boss.position();
        angle=Math.atan2(c.z()-origin.z,c.x()-origin.x);
        range=c.skill()==CRUSH?6:5.4;
        half=switch(c.skill()){case CLEAVE->1.9;case CRUSH->.53;case SHOVE->1.25;default->.96;};
        if(c.skill().physical()){
            service.bossSound(origin.x,origin.y,origin.z,SoundEvents.RAVAGER_AMBIENT,1,.65f);
            arc(c.skill().impact,0xBB87FF,"wind");
        } else if(c.skill()==CHEST){
            var muzzle=origin.add(0,2.4,0);
            var toward=new Vec3(c.x(),c.y(),c.z()).subtract(muzzle).normalize();
            var end=muzzle.add(toward.scale(Math.min(64,arena.radius()*1.5)));
            var stop=boss.level().clip(new net.minecraft.world.level.ClipContext(muzzle,end,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,boss)).getLocation();
            service.bossEffect(Protocol.Fx.BEAM,muzzle.x,muzzle.y,muzzle.z,stop.x,stop.y,stop.z,
                    0x8B6FBF,c.skill().impact,"beam_warn");
        }
    }
    private void arc(int life,int tint,String label){
        service.bossEffect(Protocol.Fx.ARC,origin.x,origin.y+.18,origin.z,range,angle,half,tint,life,label);
    }
    void resolve(Guardian boss,GuardianDirector.Cast c,long now){
        int age=(int)(now-c.start());
        if(c.skill()==FURNACE){
            boolean forge=boss.phase()==2;
            int count=forge?10:9;
            for(int i=0;i<count;i++){
                int due=c.skill().impact+(forge?i%2*14:i*4);
                if(age!=due && age!=due-22)continue;
                double a=angle+i*Math.PI*2/count;
                double r=arena.radius()*(i%2==0?.42:.76);
                double x=forge?arena.x()+Math.cos(a)*r:origin.x+Math.cos(angle)*(3+i*3.4);
                double z=forge?arena.z()+Math.sin(a)*r:origin.z+Math.sin(angle)*(3+i*3.4);
                if(arena.distanceSqr(x,z)>Math.pow(arena.radius()-1,2))continue;
                double y=service.bossGround(x,z);
                if(age<due){
                    service.bossEffect(Protocol.Fx.RING,x,y+.12,z,2.4,0,0,0xFFA34A,22,"rift");
                    continue;
                }
                service.bossEffect(Protocol.Fx.GEYSER,x,y,z,2.4,forge?11:8,0,0xFF6326,23,"fissure");
                if(!forge || i<2)service.bossSound(x,y,z,SoundEvents.GENERIC_EXPLODE.value(),1,.72f);
                for(var p:service.bossPlayers())if(Math.hypot(p.getX()-x,p.getZ()-z)<=2.4 &&
                        p.getY()>=y-1 && p.getY()<y+7 && boss.hasLineOfSight(p) && service.bossDamage(p,boss,10)){
                    p.push(0,.52,0);p.syncVelocity=true;
                }
            }
            return;
        }
        if(age!=c.skill().impact)return;
        arc(9,0xFFEAC1,"hit");
        service.bossSound(origin.x,origin.y,origin.z,SoundEvents.RAVAGER_ATTACK,1.35f,c.skill()==CRUSH?.54f:.85f);
        for(var p:service.bossPlayers()){
            var v=p.position().subtract(origin);
            if(Math.abs(v.y)>2.6 || !GuardianDirector.inArc(v.x,v.z,angle,range,half) || !boss.hasLineOfSight(p))continue;
            if(service.bossDamage(p,boss,c.skill()==CRUSH?16:c.skill()==SHOVE?7:10)){
                p.knockback(c.skill()==SHOVE?1.7:.45,-v.x,-v.z,p.damageSources().mobAttack(boss),5);
                service.bossEffect(Protocol.Fx.DEBRIS,p.getX(),p.getY()+1,p.getZ(),0,0,0,0xFFDBAD,9,"contact");
            }
        }
    }
}
