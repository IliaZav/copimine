package me.copimine.fabric.event;

import java.util.List;
import java.util.Comparator;
import me.copimine.fabric.RiftMobs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * These are the existing Seal entity, solely a non-colliding floor decal.
 * Only signed route coordinates are migrated; no new registered blocks or pressure signals.
 * Occupancy is visual only, the original route remains sole authority for the ritual.
 */
public final class InitialRuneMarkers {
    private static final String TAG="copimine.cmend.initial_rune";
    private InitialRuneMarkers(){}
    static boolean floor(ServerLevel w,BlockPos q) {
        return w.hasChunkAt(q)&&w.hasChunkAt(q.below())&&w.getBlockState(q.below()).isFaceSturdy(w,q.below(),Direction.UP);
    }
    static boolean exact(RiftMobs.Seal e,BlockPos q){
        return e.distanceToSqr(q.getX()+.5,q.getY(),q.getZ()+.5)<.0001;
    }
    static List<RiftMobs.Seal> at(ServerLevel w,BlockPos q) {
        return w.getEntitiesOfClass(RiftMobs.Seal.class,new AABB(q).inflate(.12),e->e.entityTags().contains(TAG)&&exact(e,q));
    }
    static boolean ensure(ServerLevel w) {
        if(!DungeonRiftEntry.mapped(w)||!DungeonRiftEntry.before())return false;
        // Preflight every cell before any legacy removal, preserve non-event blocks.
        for(var q:DungeonRiftEntry.plan.seals()){
            if(!floor(w,q))return false;
            var st=w.getBlockState(q);
            if(!st.isAir()&&!st.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE))return false;
        }
        boolean ok=true;
        for(var q:DungeonRiftEntry.plan.seals()){
            if(w.getBlockState(q).is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE))w.removeBlock(q,false);
            if(!w.getBlockState(q).isAir()){ok=false;continue;}
            var es=at(w,q);
            if(es.isEmpty()){
                var e=RiftMobs.SEAL.create(w,EntitySpawnReason.COMMAND);
                if(e==null){ok=false;continue;}
                e.setup(0L,1);e.hp(0);e.addTag(TAG);e.setNoGravity(true);
                e.setPos(q.getX()+.5,q.getY(),q.getZ()+.5);
                if(!w.addFreshEntity(e))ok=false;
            }else{
                var sorted=es.stream().sorted(Comparator.comparing(RiftMobs.Seal::getUUID)).toList();
                var keep=sorted.getFirst();
                // Structure save stores no HP/MAX; restore the visual after a cold restart.
                if(keep.maxHp()!=1||keep.generation()!=0L){keep.setup(0L,1);keep.hp(0);}
                keep.setNoGravity(true);
                for(int i=1;i<sorted.size();i++)sorted.get(i).discard();
            }
        }
        return ok;
    }
    static void light(ServerLevel w,List<ServerPlayer> players){
        for(var q:DungeonRiftEntry.plan.seals()){
            boolean on=players.stream().anyMatch(p->DungeonRiftEntry.stages.getOrDefault(p.getUUID(),0)==3
                &&DungeonRiftEntry.compatible(p)&&Math.abs(p.getY()-q.getY())<.65
                &&Math.pow(p.getX()-q.getX()-.5,2)+Math.pow(p.getZ()-q.getZ()-.5,2)<=2.25);
            for(var e:at(w,q))if(e.hp()!=(on?1:0))e.hp(on?1:0);
        }
    }
    static void remove(ServerLevel w){
        if(DungeonRiftEntry.plan==null)return;
        for(var q:DungeonRiftEntry.plan.seals())if(w.hasChunkAt(q))for(var e:at(w,q))e.discard();
    }
    // Invoked only for the existing structure tick. Unrelated seals follow the exact old method.
    public static boolean tick(RiftMobs.Structure st){
        if(!(st instanceof RiftMobs.Seal e)||!e.entityTags().contains(TAG))return false;
        if(!(e.level() instanceof ServerLevel w)||DungeonRiftEntry.plan==null||
            !DungeonRiftEntry.before()||!DungeonRiftEntry.mapped(w)||
            DungeonRiftEntry.plan.seals().stream().noneMatch(q->exact(e,q)&&floor(w,q)&&w.getBlockState(q).isAir())){
            e.discard();
        }
        return true;
    }
}
