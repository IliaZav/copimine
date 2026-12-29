package me.copimine.fabric.event;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import me.copimine.endevent.domain.EventPhase;

/** Called AFTER the standard signed-geometry preflight and BEFORE its unchanged occupancy guard.
 * Practice victory only. This class never writes a block, displaces a player outside the roster, or cancels that guard. */
public final class PracticeRestoreSafety {
    private PracticeRestoreSafety() {}
    static boolean eligibleRun(boolean official,long actual,long expected,EventPhase phase) {
        return !official && actual==expected && actual>0 && phase==EventPhase.BOSS_FINISH;
    }
    static boolean overlaps(Set<BlockPos> future, AABB box) {
        int x0=(int)Math.floor(box.minX), x1=(int)Math.ceil(box.maxX)-1;
        int y0=(int)Math.floor(box.minY), y1=(int)Math.ceil(box.maxY)-1;
        int z0=(int)Math.floor(box.minZ), z1=(int)Math.ceil(box.maxZ)-1;
        if ((long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1)>125000) {
            for(BlockPos b:future) if(box.intersects(new AABB(b))) return true;
            return false;
        }
        for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++){
            BlockPos b=new BlockPos(x,y,z);
            if(future.contains(b)&&box.intersects(new AABB(b))) return true;
        }
        return false;
    }
    static Vec3 safeSlot(ServerLevel w,ServerPlayer p,AbyssPlan.Landing slot,int deck,
                         Set<BlockPos> future,List<AABB> reserved) {
        return vacant(w,p,slot,deck,future,reserved);
    }
    private static Vec3 vacant(ServerLevel w,LivingEntity p,AbyssPlan.Landing slot,int deck,Set<BlockPos> future,List<AABB> reserved){
        var floor=new BlockPos(slot.x(),deck,slot.z());
        if(!w.hasChunkAt(floor)||!w.getWorldBorder().isWithinBounds(floor))return null;
        var state=w.getBlockState(floor);
        if(!state.equals(slot.floor())||!state.isCollisionShapeFullBlock(w,floor)||
                !state.isFaceSturdy(w,floor,net.minecraft.core.Direction.UP))return null;
        if(!w.getBlockState(floor.above()).isAir()||!w.getBlockState(floor.above(2)).isAir())return null;
        var dest=new Vec3(slot.x()+.5,deck+1.001,slot.z()+.5);
        var box=p.getBoundingBox().move(dest.subtract(p.position()));
        if(overlaps(future,box)||!w.getWorldBorder().isWithinBounds(box)||!w.noBlockCollision(p,box))return null;
        for(var prior:reserved)if(prior.intersects(box.inflate(.05)))return null;
        if(!w.getEntities(p,box.inflate(.025),e->e instanceof LivingEntity&&e.isAlive()).isEmpty())return null;
        return dest;
    }
    private static long blockedGeneration;
    private static String obstruction="";
    public static String obstruction(){
        var r=RiftService.get();
        return r!=null&&r.state()!=null&&r.state().generation==blockedGeneration?obstruction:"";
    }
    private static void blocked(LivingEntity e){
        obstruction="Проём занят · "+e.getType().getDescription().getString()+" · "+e.blockPosition().toShortString();
    }
    static boolean movable(LivingEntity e){
        return e instanceof Monster m && m.getClass().getName().startsWith("net.minecraft.world.entity.monster.")
            && !m.isPersistenceRequired()&&!m.requiresCustomPersistence()&&!m.hasCustomName()
            && m.getLeashData()==null&&!m.isVehicle()&&!m.isPassenger()&&m.entityTags().isEmpty()
            && !m.isInvulnerable() && m.getMaxHealth()<=60;
    }
    public static void beforeOccupancyCheck(ServerLevel w,ArenaPhaseBridge.Plan plan,long generation) {
        var r=RiftService.get();
        if(r==null||r.state()==null||!eligibleRun(r.state().official,r.state().generation,generation,r.phase())||
           r.bossWorld()!=w||!plan.abyss().matches(plan.outer(),w)||r.state().roster.isEmpty())return;
        obstruction="";blockedGeneration=generation;
        var air=new HashSet<BlockPos>();
        for(var c:plan.cells())if(w.getBlockState(c.pos()).isAir())air.add(c.pos());
        if(air.isEmpty())return;
        var a=plan.inner();double extent=plan.outer().radius()+9.;
        var box=new AABB(a.x()-extent,a.y(),a.z()-extent,a.x()+extent,a.y()+72,a.z()+extent);
        var impacted=new ArrayList<LivingEntity>();
        for(var occupant:w.getEntitiesOfClass(LivingEntity.class,box,LivingEntity::isAlive)){
            if(!overlaps(air,occupant.getBoundingBox()))continue;
            if(occupant instanceof ServerPlayer p){
                if(p.isCreative()||p.isSpectator()||p.isPassenger()||p.isVehicle()||p.level()!=w||
                   !r.state().roster.contains(p.getUUID())||!r.bossParticipant(p)){blocked(p);return;}
            }else if(!movable(occupant)){blocked(occupant);return;}
            impacted.add(occupant);
        }
        if(impacted.isEmpty())return;
        impacted.sort(Comparator.comparing((LivingEntity e)->!(e instanceof ServerPlayer)).thenComparing(LivingEntity::getUUID));
        var slots=plan.abyss().landings;var destinations=new LinkedHashMap<LivingEntity,Vec3>();
        var reservations=new ArrayList<AABB>();
        for(var p:impacted){
            var ordered=new ArrayList<>(slots);
            ordered.sort(Comparator.comparingDouble((AbyssPlan.Landing slot)->p.position().distanceToSqr(slot.x()+.5,plan.abyss().deckY+1.,slot.z()+.5))
                    .thenComparingInt(AbyssPlan.Landing::x).thenComparingInt(AbyssPlan.Landing::z));
            Vec3 chosen=null;
            for(var slot:ordered){chosen=vacant(w,p,slot,plan.abyss().deckY,air,reservations);if(chosen!=null)break;}
            if(chosen==null){blocked(p);return;} // No partial relocation, original guard handles failure.
            reservations.add(p.getBoundingBox().move(chosen.subtract(p.position())));destinations.put(p,chosen);
        }
        for(var e:destinations.entrySet()){
            var p=e.getKey();var v=e.getValue();
            if(p instanceof ServerPlayer player)player.connection.teleport(v.x,v.y,v.z,p.getYRot(),p.getXRot());
            else {((Monster)p).getNavigation().stop();p.teleportTo(v.x,v.y,v.z);}
            p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;
        }
        System.getLogger("CopiMine/PhaseBridge").log(System.Logger.Level.INFO,
            "PRACTICE_RESTORE_CLEAR participants="+destinations.size()+" generation="+generation+" signedLandings=true");
    }
}
