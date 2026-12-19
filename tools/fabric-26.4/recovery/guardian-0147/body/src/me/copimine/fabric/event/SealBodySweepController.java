package me.copimine.fabric.event;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SealBodySweepFrame;
import me.copimine.fabric.SealBodySweepPose;
import me.copimine.fabric.SealTentacleStrikePose.Box;
import me.copimine.fabric.SealTentacleStrikePose.Sweep;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Single honest short-range cast in the existing phase-IV attack slot. */
public final class SealBodySweepController {
    public static final int POST_GAP=12;
    static final int FIRST=74,COOLDOWN=138,TRY_GAP=13,HEARTBEAT=6;
    static final double DAMAGE=9.0,MIN_RANGE=1.55,MAX_RANGE=5.1;
    private static final String KEY="bodySweepCooldown";
    private long readyAt=Long.MIN_VALUE,retryAt=Long.MIN_VALUE;
    private Lease active;
    private record Lease(SealBodySweepFrame frame,UUID target,UUID boss,ServerLevel world,
        Set<UUID> viewers,Set<UUID> witnesses,Set<UUID> attempted) {}

    public boolean tryBegin(RiftService service,ServerLevel world,RiftMobs.Guardian boss){
        if(active!=null||!inCombat(service,world,boss))return false;
        long now=service.bossTick();
        if(readyAt==Long.MIN_VALUE){readyAt=now+FIRST;return false;}
        if(now<readyAt||now<retryAt)return false;
        retryAt=now+TRY_GAP;
        double floor=service.bossHazardFloor(boss.getX(),boss.getZ(),boss.getY());
        if(!SealTentacleStrikeTerrain.sameDeck(boss.getY(),floor))return false;
        var party=service.bossPlayers();
        if(party.isEmpty()||!compatible(service,world,party))return false;
        var sorted=new ArrayList<>(party);
        sorted.sort(Comparator.comparingDouble((ServerPlayer p)->Math.abs(3.2-boss.distanceTo(p))).thenComparing(ServerPlayer::getUUID));
        int candidates=0;
        for(var player:sorted){
            if(!eligible(service,world,player)||!sameFoot(service,player,floor))continue;
            double dx=player.getX()-boss.getX(),dz=player.getZ()-boss.getZ(),range=Math.hypot(dx,dz);
            double forward=Math.toRadians(boss.getYRot());
            if(range<MIN_RANGE||range>MAX_RANGE||(-Math.sin(forward)*dx+Math.cos(forward)*dz)<.45*range||!boss.hasLineOfSight(player))continue;
            if(++candidates>3)break;
            double heading=Math.atan2(dz,dx);
            double signed=Math.cos(forward)*dx+Math.sin(forward)*dz;
            int preferred=Math.abs(signed)<.22?(world.getGameTime()%2==0?1:-1):(signed>0?-1:1);
            // Either shoulder may be obstructed by a wall. Try the other without changing body facing.
            for(int side:new int[]{preferred,-preferred}){
                var frame=new SealBodySweepFrame(service.bossGeneration(),world.getGameTime()+1,world.getGameTime(),boss.getId(),
                    SealBodySweepFrame.START,world.dimension().identifier().toString(),boss.getX(),floor,boss.getZ(),heading,side);
                var damage=SealBodySweepPose.damageSweeps(frame,0,SealBodySweepPose.LIFE);
                var box=SealTentacleStrikeTerrain.box(player.getBoundingBox());
                if(damage.stream().noneMatch(s->s.hits(box))||!hasExit(service,world,player,frame,damage))continue;
                if(!inside(service,frame,damage)||!SealTentacleStrikeTerrain.clear(world,boss,SealBodySweepPose.motionSweeps(frame,0,SealBodySweepPose.LIFE)))continue;
                active=new Lease(frame,player.getUUID(),boss.getUUID(),world,new HashSet<>(),new HashSet<>(),new HashSet<>());
                readyAt=now+COOLDOWN;
                hold(service,boss,frame);
                boss.cast(5,SealBodySweepPose.LIFE);
                sync(service,active);
                active.witnesses.addAll(active.viewers);
                service.bossSound(frame.x(),frame.feet()+1.65,frame.z(),SoundEvents.WARDEN_TENDRIL_CLICKS,.88f,1.10f);
                return true;
            }
        }
        return false;
    }

    private static boolean inside(RiftService service,SealBodySweepFrame frame,List<Sweep> sweeps){
        var arena=service.bossArena();
        if(arena==null||!arena.world().equals(frame.dimension()))return false;
        double border=arena.radius()-.45;
        for(var sweep:sweeps)for(var set:List.of(sweep.from(),sweep.to()))for(var point:set){
            if(Math.sqrt(arena.distanceSqr(point.x(),point.z()))+point.radius()>border)return false;
        }
        return true;
    }

    /** The selected player can physically step out before contact, including at the edge. */
    private static boolean hasExit(RiftService svc,ServerLevel world,ServerPlayer target,SealBodySweepFrame f,List<Sweep> hits){
        AABB anchored=target.getBoundingBox();
        double h=f.heading(), bx=target.getX(), bz=target.getZ(), y=target.getY();
        for(double turn:new double[]{0,Math.PI*.39,-Math.PI*.39,Math.PI*.66,-Math.PI*.66}){
            double dx=2.82*Math.cos(h+turn),dz=2.82*Math.sin(h+turn);
            var end=anchored.move(dx,0,dz);
            if(hits.stream().anyMatch(s->s.hits(SealTentacleStrikeTerrain.box(end))))continue;
            boolean path=true;
            for(int i=1;i<=8;i++){
                double t=i/8.0, x=bx+t*dx,z=bz+t*dz;
                if(svc.bossArena().distanceSqr(x,z)>Math.pow(svc.bossArena().radius()-.65,2)){path=false;break;}
                var clean=anchored.move(dx*t,.025,dz*t);
                var check=SealTentacleStrikeTerrain.box(clean);
                if(!SealTentacleStrikeTerrain.loaded(world,check)||!SealTentacleStrikeTerrain.sameDeck(svc.bossHazardFloor(x,z,y),f.feet())||
                   world.containsAnyLiquid(clean)||world.getBlockCollisions(target,clean).iterator().hasNext()){path=false;break;}
            }
            if(path)return true;
        }
        return false;
    }

    public boolean holdActive(RiftService svc,ServerLevel world,RiftMobs.Guardian boss){
        var l=active;
        if(l==null)return false;
        if(!valid(svc,l,world,boss)){stop(svc);return false;}
        long age=world.getGameTime()-l.frame.startTick();
        if(age<0||age>=SealBodySweepPose.LIFE){stop(svc);return false;}
        hold(svc,boss,l.frame);
        trim(svc,l);
        if(age%HEARTBEAT==0)sync(svc,l);
        if(age==SealBodySweepPose.WINDUP)
            svc.bossSound(l.frame.x(),l.frame.feet()+1.55,l.frame.z(),SoundEvents.PLAYER_ATTACK_SWEEP,1.11f,.73f);
        if(age>0){
            var steps=SealBodySweepPose.motionSweeps(l.frame,age-1,age);
            if(!inside(svc,l.frame,steps)||!SealTentacleStrikeTerrain.clear(world,boss,steps)){stop(svc);return true;}
            if(age>SealBodySweepPose.WINDUP&&age<=SealBodySweepPose.WINDUP+SealBodySweepPose.SWING)
                contact(svc,l,boss,steps);
        }
        return true;
    }

    private static void contact(RiftService svc,Lease l,RiftMobs.Guardian boss,List<Sweep> steps){
        var q=SealBodySweepPose.sample(l.frame,0).getFirst();
        var root=new Vec3(q.x(),q.y(),q.z());
        for(var p:svc.bossPlayers()){
            UUID id=p.getUUID();
            if(l.attempted.contains(id)||!l.witnesses.contains(id)||!eligible(svc,l.world,p)||
               !ServerPlayNetworking.canSend(p,SealBodySweepFrame.TYPE)||!l.world.hasChunkAt(BlockPos.containing(p.getX(),p.getY(),p.getZ()))||
               !sameFoot(svc,p,l.frame.feet()))continue;
            var box=SealTentacleStrikeTerrain.box(p.getBoundingBox());
            if(steps.stream().noneMatch(s->s.hits(box))||!SealTentacleStrikeTerrain.loaded(l.world,box.union(new Box(root.x,root.y,root.z,root.x,root.y,root.z)))||
               !svc.bossClear(boss,root,new Vec3(p.getX(),p.getY()+.92,p.getZ())))continue;
            l.attempted.add(id); // A shield/i-frame is one resolved swing, not eight retries.
            if(svc.bossDamage(p,boss,DAMAGE)){
                Vec3 away=new Vec3(p.getX()-l.frame.x(),0,p.getZ()-l.frame.z()).normalize();
                p.push(.24*away.x,.075,.24*away.z);
            }
        }
    }

    private static boolean sameFoot(RiftService svc,ServerPlayer p,double floor){
        return SealTentacleStrikeTerrain.sameDeck(svc.bossHazardFloor(p.getX(),p.getZ(),p.getY()),floor);
    }
    private static void hold(RiftService service,RiftMobs.Guardian boss,SealBodySweepFrame f){
        service.holdBoss(boss);
        float yaw=(float)Math.toDegrees(f.heading())-90;
        boss.setYRot(yaw);boss.setYBodyRot(yaw);boss.setYHeadRot(yaw);
    }
    private static boolean inCombat(RiftService svc,ServerLevel w,RiftMobs.Guardian b){
        return w!=null&&w==svc.bossWorld()&&b!=null&&b.isAlive()&&!b.isRemoved()&&b.level()==w&&b==svc.bossMob()&&
            svc.phase()==EventPhase.BOSS_ACTIVE&&b.phase()==3&&svc.bossGeneration()>0&&svc.bossArena()!=null;
    }
    private static boolean eligible(RiftService svc,ServerLevel w,ServerPlayer p){
        return p!=null&&p.isAlive()&&!p.isSpectator()&&!p.hasDisconnected()&&p.level()==w&&svc.bossParticipant(p);
    }
    private static boolean compatible(RiftService svc,ServerLevel w,List<ServerPlayer> players){
        for(var p:players)if(eligible(svc,w,p)&&!ServerPlayNetworking.canSend(p,SealBodySweepFrame.TYPE))return false;
        return true;
    }
    private static boolean valid(RiftService svc,Lease l,ServerLevel w,RiftMobs.Guardian b){
        return l.world==w&&inCombat(svc,w,b)&&l.boss.equals(b.getUUID())&&l.frame.bossId()==b.getId()&&
            l.frame.generation()==svc.bossGeneration()&&Math.hypot(b.getX()-l.frame.x(),b.getZ()-l.frame.z())<.64&&
            Math.abs(b.getY()-l.frame.feet())<.56&&eligible(svc,w,svc.bossPlayer(l.target))&&compatible(svc,w,svc.bossPlayers());
    }
    private static void trim(RiftService svc,Lease l){
        l.witnesses.removeIf(id->{
            var p=svc.bossPlayer(id);
            if(!eligible(svc,l.world,p)) {
                if(l.viewers.remove(id))clear(l,id);
                return true;
            }
            return !ServerPlayNetworking.canSend(p,SealBodySweepFrame.TYPE);
        });
    }
    private static void sync(RiftService svc,Lease l){
        var now=new HashSet<UUID>();
        for(var p:svc.bossPlayers())if(eligible(svc,l.world,p)&&ServerPlayNetworking.canSend(p,SealBodySweepFrame.TYPE)){
            now.add(p.getUUID());ServerPlayNetworking.send(p,l.frame);
        }
        for(var id:l.viewers)if(!now.contains(id))clear(l,id);
        l.viewers.clear();l.viewers.addAll(now);
    }
    private static void clear(Lease l,UUID id){
        var p=l.world.getServer().getPlayerList().getPlayer(id);
        if(p!=null&&!p.hasDisconnected()&&ServerPlayNetworking.canSend(p,SealBodySweepFrame.TYPE)) ServerPlayNetworking.send(p,l.frame.clear());
    }
    public void watchdog(RiftService svc){
        if(active==null)return;
        if(!valid(svc,active,svc.bossWorld(),svc.bossMob()))stop(svc);else trim(svc,active);
    }
    public void stop(RiftService svc){
        var old=active;if(old==null)return;active=null;
        for(var id:old.viewers)clear(old,id);
        var b=svc.bossMob();
        if(b!=null&&old.boss.equals(b.getUUID())&&b.cast()==5)b.cast(0,0);
    }
    public void reset(RiftService svc){stop(svc);readyAt=retryAt=Long.MIN_VALUE;}
    public void snapshot(RiftService svc,Map<String,Long> values){
        if(readyAt!=Long.MIN_VALUE)values.put(KEY,Math.clamp(readyAt-svc.bossTick(),0L,(long)COOLDOWN));
    }
    public void restore(RiftService svc,Map<String,Long> values){
        reset(svc);if(values.containsKey(KEY))readyAt=svc.bossTick()+Math.clamp(values.get(KEY),0,COOLDOWN);
    }
}
