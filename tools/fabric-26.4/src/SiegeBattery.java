package me.copimine.fabric;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import me.copimine.fabric.event.ArenaConfig;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** One finite volley per battery. No projectiles left ticking after a tower breaks. */
final class SiegeBattery {
    private final ServerLevel level;
    private final ArenaConfig arena;
    private final List<SiegeBallistics> shots=new ArrayList<>(6);
    private final Set<UUID> struck=new HashSet<>();
    private static final int WINDUP=24;
    private int age,cooldown=38,cursor;
    SiegeBattery(ServerLevel level,ArenaConfig arena){this.level=level;this.arena=arena;}
    boolean busy(){return !shots.isEmpty();}

    private void send(List<ServerPlayer> party, Protocol.Fx effect){
        for(var p:party)if(ServerPlayNetworking.canSend(p,Protocol.Fx.ID))ServerPlayNetworking.send(p,effect);
    }
    void cancel(List<ServerPlayer> party){
        if(!shots.isEmpty())send(party,new Protocol.Fx(Protocol.Fx.BATTERY,0,0,0,0,0,0,0,0,"cancel"));
        shots.clear();struck.clear();cooldown=38;
    }
    private BlockHitResult trace(Vec3 a,Vec3 b,RiftMobs.Tower tower){
        return level.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,tower));
    }
    void tick(RiftMobs.Tower tower,List<ServerPlayer> party,boolean canArm){
        if(tower==null || tower.collapsing() || (tower.form()!=3 && tower.form()!=4) || party.isEmpty()){
            if(!shots.isEmpty())cancel(party);
            return;
        }
        if(tower.progress(0)<1)return;
        boolean cannon=tower.form()==4;
        if(shots.isEmpty()){
            if(!canArm || --cooldown>0)return;
            age=-WINDUP;struck.clear();cooldown=cannon?72:100;
            int n=Math.clamp(3+party.size()/8,3,6);
            for(int i=0;i<n;i++){
                var p=party.get(Math.floorMod(cursor+i,party.size()));
                double theta=2*Math.PI*i/n+cursor*.71;
                double spread=i>=party.size()?4.5:0;
                var aim=p.position().add(spread*Math.cos(theta),1,spread*Math.sin(theta));
                var floor=trace(aim,aim.add(0,-10,0),tower);
                if(floor.getType()==HitResult.Type.MISS)continue;
                var target=floor.getLocation();
                if(arena.distanceSqr(target.x,target.z)>Math.pow(arena.radius()-2,2)
                        || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(target)))continue;
                var d=target.subtract(tower.position());
                if(d.horizontalDistanceSqr()<(cannon?36:12))continue;
                var origin=tower.position().add(Math.cos(theta),11.1,Math.sin(theta));
                if(cannon)origin=tower.position().add(Math.abs(d.x)>Math.abs(d.z)?
                        new Vec3(Math.copySign(4.65,d.x),10.07,0):new Vec3(0,10.07,Math.copySign(4.65,d.z)));
                var shot=new SiegeBallistics(origin,target,cannon);
                shots.add(shot);
                send(party,new Protocol.Fx(Protocol.Fx.RING,target.x,target.y+.06,target.z,3,0,0,
                        cannon?0xD17B59:0xD8A86A,WINDUP,"siege_warning"));
            }
            cursor+=n;
            if(!shots.isEmpty())level.playSound(null,tower.blockPosition(),SoundEvents.ANVIL_USE,SoundSource.HOSTILE,1.3f,cannon?.7f:1.04f);
            return;
        }
        age++;
        if(age<0)return;
        if(age==0){
            for(var shot:shots){
                var origin=shot.at(0);var target=shot.target();
                send(party,new Protocol.Fx(Protocol.Fx.BATTERY,origin.x,origin.y,origin.z,target.x,target.y,target.z,
                        cannon?0xFF7028:0xFFCA78,shot.duration(),cannon?"cannon":"stone"));
            }
            level.playSound(null,tower.blockPosition(),SoundEvents.GENERIC_EXPLODE.value(),SoundSource.HOSTILE,2,cannon?.6f:.95f);
            return;
        }
        for(var it=shots.iterator();it.hasNext();){
            var shot=it.next();
            var a=shot.at(age-1);var b=shot.at(age);
            if(arena.distanceSqr(b.x,b.z)>arena.radius()*arena.radius()
                    || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(b))){
                it.remove();var t=shot.target();
                send(party,new Protocol.Fx(Protocol.Fx.BATTERY,b.x,b.y,b.z,t.x,t.y,t.z,0,0,"cancel-shot"));
                continue;
            }
            var hit=trace(a,age==shot.duration()?b.add(0,-.04,0):b,tower);
            if(hit.getType()==HitResult.Type.MISS){
                if(age>=shot.duration())it.remove();
                continue;
            }
            it.remove();
            var v=hit.getLocation();
            var t=shot.target();
            send(party,new Protocol.Fx(Protocol.Fx.BATTERY,v.x,v.y,v.z,t.x,t.y,t.z,0,0,"impact"));
            send(party,new Protocol.Fx(Protocol.Fx.DEBRIS,v.x,v.y+.2,v.z,0,0,0,0xF09A59,14,"rubble"));
            level.playSound(null,v.x,v.y,v.z,SoundEvents.ANVIL_LAND,SoundSource.HOSTILE,1.3f,.6f);
            for(var p:party)if(p.distanceToSqr(v)<9 && !struck.contains(p.getUUID())
                    && trace(v.add(0,.15,0),p.getEyePosition(),tower).getType()==HitResult.Type.MISS
                    && p.hurtServer(level,level.damageSources().fallingBlock(tower),cannon?9f:6f))struck.add(p.getUUID());
        }
    }
}
