package me.copimine.fabric.event;

import java.util.*;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SealTentacleStrikeFrame;
import me.copimine.fabric.SealTentacleStrikePose;
import me.copimine.fabric.SealTentacleStrikePose.Sweep;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/** One finite lease in the native controller's existing heavy slot; no entity or block spawn. */
public final class SealTentacleStrikeController {
    public static final int FIRST_READY=160, COOLDOWN=760, POST_GAP=12;
    static final int RETRY=28, HEARTBEAT=8;
    static final double DAMAGE=11;
    private static final String COOLDOWN_KEY="tentacleStrikeCooldown";
    private Lease lease;
    private long readyAt=Long.MIN_VALUE, retryAt=Long.MIN_VALUE;

    private record Lease(SealTentacleStrikeFrame frame,UUID target,UUID owner,ServerLevel level,
        Set<UUID> viewers, Set<UUID> witnesses, Set<UUID> accepted) {}

    /** Already passed stock combat-open, current-cast, think-period, and global gap checks. */
    public boolean tryBegin(RiftService svc,ServerLevel world,RiftMobs.Guardian boss) {
        if(lease!=null||!inCombat(svc,world,boss))return false;
        long now=svc.bossTick();
        if(readyAt==Long.MIN_VALUE) {readyAt=now+FIRST_READY;return false;}
        if(now<readyAt||now<retryAt)return false;
        retryAt=now+RETRY;
        var party=svc.bossPlayers();
        if(party.isEmpty()||!allCompatible(svc,world,party))return false;
        double deck=svc.bossHazardFloor(boss.getX(),boss.getZ(),boss.getY());
        if(!SealTentacleStrikeTerrain.sameDeck(deck,boss.getY()))return false;
        var candidates=new ArrayList<>(party);
        candidates.sort(Comparator.comparingDouble((ServerPlayer p)->Math.abs(10-boss.distanceTo(p))).thenComparing(ServerPlayer::getUUID));
        int looked=0;
        for(var target:candidates) {
            if(!eligible(svc,world,target)||
               !SealTentacleStrikeTerrain.sameDeck(svc.bossHazardFloor(target.getX(),target.getZ(),target.getY()),deck))continue;
            double dx=target.getX()-boss.getX(), dz=target.getZ()-boss.getZ(),range=Math.hypot(dx,dz);
            double forward=Math.toRadians(boss.getYRot());
            if(range<6||range>15.5||(-Math.sin(forward)*dx+Math.cos(forward)*dz)<.32*range||
               !boss.hasLineOfSight(target))continue;
            if(++looked>3)return false;
            var frame=planned(svc,world,boss,deck,dx, dz, range);
            if(!SealTentacleStrikeTerrain.validFootprint(svc,world,frame))continue;
            // Preflight the continuous full swing from the locked high pose to the announced footprint.
            if(!SealTentacleStrikeTerrain.clear(world,boss,SealTentacleStrikePose.sweeps(frame,SealTentacleStrikePose.WARN,
                SealTentacleStrikePose.WARN+SealTentacleStrikePose.DROP)))continue;
            // Also verify the standing-up cue can be shown without crossing an obstruction.
            if(!SealTentacleStrikeTerrain.clear(world,boss,SealTentacleStrikePose.sweeps(frame,0,SealTentacleStrikePose.WARN)))continue;
            lease=new Lease(frame,target.getUUID(),boss.getUUID(),world,new HashSet<>(),new HashSet<>(),new HashSet<>());
            readyAt=now+COOLDOWN;
            hold(svc,boss,frame);
            boss.cast(5,SealTentacleStrikePose.LIFE); // existing Guardian cast pose only; never creates role 21 or any carrier
            syncViewers(svc,lease,true);
            lease.witnesses.addAll(lease.viewers);
            svc.bossSound(frame.x(),frame.y()+1.4,frame.z(),SoundEvents.WARDEN_SONIC_CHARGE,1.05f,.82f);
            return true;
        }
        return false;
    }

    private static SealTentacleStrikeFrame planned(RiftService s,ServerLevel w,RiftMobs.Guardian g,double floor,
        double dx,double dz,double distance) {
        double heading=Math.atan2(dz,dx), root=1.75;
        return new SealTentacleStrikeFrame(s.bossGeneration(),w.getGameTime()+1,w.getGameTime(),g.getId(),
            SealTentacleStrikeFrame.START,w.dimension().identifier().toString(),g.getX()+dx/distance*root,floor,
            g.getZ()+dz/distance*root,heading,Math.clamp(distance+1.25,SealTentacleStrikeFrame.MIN_LENGTH,SealTentacleStrikeFrame.MAX_LENGTH));
    }

    /** Returns true only while our already committed slot is taking this exact boss tick. */
    public boolean holdActive(RiftService svc,ServerLevel world,RiftMobs.Guardian boss) {
        Lease l=lease;
        if(l==null)return false;
        if(!leaseValid(svc,l,world,boss)) { stop(svc); return false; }
        long age=world.getGameTime()-l.frame.startTick();
        if(age<0||age>=SealTentacleStrikePose.LIFE) {stop(svc);return false;}
        hold(svc,boss,l.frame);
        // Losing eligibility removes damage authorization immediately. A later START
        // heartbeat may render a preview to a new viewer but never authorizes their damage.
        trimWitnesses(svc,l);
        if(age%HEARTBEAT==0) syncViewers(svc,l,false);
        if(age>0) {
            var sweep=SealTentacleStrikePose.sweeps(l.frame,age-1,age);
            if(!SealTentacleStrikeTerrain.clear(world,boss,sweep)){stop(svc);return true;}
            if(age>SealTentacleStrikePose.WARN && age<=SealTentacleStrikePose.WARN+SealTentacleStrikePose.DROP)
                applyContacts(svc,world,boss,l,sweep);
        }
        if(age==SealTentacleStrikePose.WARN+SealTentacleStrikePose.DROP)
            svc.bossSound(l.frame.x(),l.frame.y()+.5,l.frame.z(),SoundEvents.WARDEN_ATTACK_IMPACT,1.15f,.64f);
        return true;
    }

    private static boolean inCombat(RiftService svc,ServerLevel world,RiftMobs.Guardian boss) {
        return world!=null && world==svc.bossWorld() && boss!=null && boss.isAlive() && !boss.isRemoved() &&
            boss.level()==world && boss==svc.bossMob() && svc.phase()==EventPhase.BOSS_ACTIVE &&
            boss.phase()==3 && svc.bossGeneration()>0;
    }

    private static boolean leaseValid(RiftService svc,Lease l,ServerLevel world,RiftMobs.Guardian boss) {
        return l.level==world&&inCombat(svc,world,boss)&&l.owner.equals(boss.getUUID())&&
            l.frame.generation()==svc.bossGeneration()&&l.frame.bossId()==boss.getId()&&
            Math.hypot(boss.getX()-(l.frame.x()-1.75*Math.cos(l.frame.yaw())),boss.getZ()-(l.frame.z()-1.75*Math.sin(l.frame.yaw())))<1.6&&
            eligible(svc,world,svc.bossPlayer(l.target))&&allCompatible(svc,world,svc.bossPlayers());
    }

    private static void hold(RiftService svc,RiftMobs.Guardian boss,SealTentacleStrikeFrame f) {
        svc.holdBoss(boss);
        float yaw=(float)Math.toDegrees(f.yaw())-90;
        boss.setYRot(yaw);
        boss.setYBodyRot(yaw);
        boss.setYHeadRot(yaw);
    }

    private static boolean eligible(RiftService svc,ServerLevel world,ServerPlayer p) {
        return p!=null&&p.isAlive()&&!p.isSpectator()&&!p.hasDisconnected()&&p.level()==world&&svc.bossParticipant(p);
    }
    private static boolean allCompatible(RiftService svc,ServerLevel w,List<ServerPlayer> players) {
        for(var p:players) if(eligible(svc,w,p)&&!ServerPlayNetworking.canSend(p,SealTentacleStrikeFrame.TYPE))return false;
        return true;
    }

    private static void applyContacts(RiftService svc,ServerLevel world,RiftMobs.Guardian boss,Lease l,List<Sweep> sweep) {
        Vec3 origin=new Vec3(l.frame.x(),l.frame.y()+1.22,l.frame.z());
        for(var p:svc.bossPlayers()) {
            UUID id=p.getUUID();
            if(l.accepted.contains(id)||!l.witnesses.contains(id)||!eligible(svc,world,p)||
               !ServerPlayNetworking.canSend(p,SealTentacleStrikeFrame.TYPE)||
               !world.hasChunkAt(BlockPos.containing(p.getX(),p.getY(),p.getZ())))continue;
            var body=SealTentacleStrikeTerrain.box(p.getBoundingBox());
            if(!sweep.stream().anyMatch(a->a.hits(body))||
               !SealTentacleStrikeTerrain.sameDeck(svc.bossHazardFloor(p.getX(),p.getZ(),p.getY()),l.frame.y()))continue;
            // A visible tentacle cannot reach players protected by a face/wall off the verified deck.
            if(!SealTentacleStrikeTerrain.loaded(world,body.union(new SealTentacleStrikePose.Box(origin.x,origin.y,origin.z,origin.x,origin.y,origin.z)))||
               !svc.bossClear(boss,origin,new Vec3(p.getX(),p.getY()+.8,p.getZ())))continue;
            if(svc.bossDamage(p,boss,DAMAGE)) l.accepted.add(id);
        }
    }

    private static void trimWitnesses(RiftService svc,Lease l) {
        l.witnesses.removeIf(id -> {
            var p=svc.bossPlayer(id);
            if(!eligible(svc,l.level,p)) {
                if(l.viewers.remove(id))sendClear(l,id);
                return true;
            }
            return !ServerPlayNetworking.canSend(p,SealTentacleStrikeFrame.TYPE);
        });
    }

    private static void syncViewers(RiftService svc,Lease l,boolean first) {
        var now=new HashSet<UUID>();
        for(var p:svc.bossPlayers()) if(eligible(svc,l.level,p)&&ServerPlayNetworking.canSend(p,SealTentacleStrikeFrame.TYPE)) {
            now.add(p.getUUID()); ServerPlayNetworking.send(p,l.frame);
        }
        if(!first) for(var old:l.viewers) if(!now.contains(old)) sendClear(l,old);
        l.viewers.clear();l.viewers.addAll(now);
    }

    private static void sendClear(Lease l,UUID uid) {
        var p=l.level.getServer().getPlayerList().getPlayer(uid);
        if(p!=null&&!p.hasDisconnected()&&ServerPlayNetworking.canSend(p,SealTentacleStrikeFrame.TYPE))
            ServerPlayNetworking.send(p,l.frame.clear());
    }

    public void watchdog(RiftService svc) {
        if(lease==null)return;
        if(!leaseValid(svc,lease,svc.bossWorld(),svc.bossMob())) stop(svc);
        else trimWitnesses(svc,lease);
    }
    public void stop(RiftService svc) {
        Lease old=lease;
        if(old==null)return;
        lease=null;
        for(var id:old.viewers)sendClear(old,id);
        var boss=svc.bossMob();
        if(boss!=null&&old.owner.equals(boss.getUUID())&&boss.cast()==5) boss.cast(0,0);
    }
    public void reset(RiftService svc) {stop(svc);readyAt=Long.MIN_VALUE;retryAt=Long.MIN_VALUE;}
    public void snapshot(RiftService svc,Map<String,Long> values) {
        if(readyAt!=Long.MIN_VALUE)values.put(COOLDOWN_KEY,Math.max(0L,Math.min(COOLDOWN,readyAt-svc.bossTick())));
    }
    public void restore(RiftService svc,Map<String,Long> values) {
        reset(svc); if(values.containsKey(COOLDOWN_KEY))readyAt=svc.bossTick()+Math.clamp(values.get(COOLDOWN_KEY),0,COOLDOWN);
    }
}
