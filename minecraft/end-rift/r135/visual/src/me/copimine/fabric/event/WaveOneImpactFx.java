package me.copimine.fabric.event;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Bounded, participant-only impact: vanilla pixels, no new custom effects, block edits or hit tests. */
public final class WaveOneImpactFx {
    private WaveOneImpactFx(){}
    private static void send(ServerLevel w,ServerPlayer p,ParticleOptions type,Vec3 at,int count,double spread,double speed){
        w.sendParticles(p,type,false,false,at.x,at.y,at.z,count,spread,spread,spread,speed);
    }
    public static void burst(ServerLevel w,Vec3 chest,Vec3 core,int cycle){
        Vec3 incoming=chest.subtract(core);
        double length=Math.hypot(incoming.x,incoming.z);
        double x=length<.001?1:incoming.x/length,z=length<.001?0:incoming.z/length;
        int tier=Math.clamp(cycle,1,3);
        for(var p:RiftService.get().bossPlayers()){
            if(p.level()!=w||!p.isAlive()||p.isSpectator())continue;
            // Small pale fracture at the actual chest impact, with violet motes expanding behind.
            send(w,p,ParticleTypes.END_ROD,chest,4+tier,.12,.075);
            send(w,p,ParticleTypes.REVERSE_PORTAL,chest,12+tier*2,.24,.085);
            send(w,p,ParticleTypes.PORTAL,chest,9+tier,.27,.11);
            for(int i=0;i<8;i++){
                double a=(i+.5)*Math.PI/4;
                Vec3 rim=chest.add(-z*Math.cos(a)*.58,Math.sin(a)*.48,x*Math.cos(a)*.58);
                send(w,p,ParticleTypes.PORTAL,rim,1,.025,.02);
            }
            for(int i=1;i<=3;i++){
                Vec3 trail=chest.add(-x*.23*i,.035*i,-z*.23*i);
                send(w,p,ParticleTypes.END_ROD,trail,1,.015,0);
            }
        }
    }
}
