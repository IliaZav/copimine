package me.copimine.fabric.event;

import java.util.*;
import com.mojang.serialization.Codec;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Vanilla level-seven lava; persistent per-chunk undo, co-serialized with the changed blocks.
 * Only initially plain air can enter this journal. Later edits are not restored over. */
public final class WarningLava implements DedicatedServerModInitializer {
    static final BlockState SHEET=Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL,7);
    static final AttachmentType<List<Long>> JOURNAL=AttachmentRegistry.createPersistent(
        Identifier.fromNamespaceAndPath("copimine","geyser_warning_air"),Codec.LONG.listOf(0,384));
    private static ServerLevel owner;
    private static final Set<BlockPos> cells=new HashSet<>();
    public void onInitializeServer(){
        ServerChunkEvents.CHUNK_LOAD.register((w,c,fresh)->recover(w,c));
        ServerLifecycleEvents.SERVER_STOPPING.register(s->release());
        ServerLifecycleEvents.SERVER_STOPPED.register(s->{owner=null;cells.clear();});
    }
    public static boolean owns(Level w,BlockPos p){return owner==w && cells.contains(p) && w.getBlockState(p)==SHEET;}
    static void recover(ServerLevel w,LevelChunk chunk){
        var at=(AttachmentTarget)chunk;
        var rows=at.getAttached(JOURNAL); if(rows==null)return;
        for(var key:rows){
            var p=BlockPos.of(key); if((p.getX()>>4)!=chunk.getPos().x() || (p.getZ()>>4)!=chunk.getPos().z())continue;
            // Direct chunk access here: this callback runs before the chunk is offered to clients.
            if(chunk.getBlockState(p)==SHEET)chunk.setBlockState(p,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
            if(w==owner)cells.remove(p);
        }
        at.removeAttached(JOURNAL); chunk.markUnsaved();
    }
    // A ground eruption is a separate environmental spell. Do not steal a live melee/beam pose.
    static boolean free(me.copimine.fabric.RiftMobs.Guardian g){return g.cast()==0||g.cast()==13||g.castAge(0)>=g.castTicks();}
    static void hold(RiftService r,me.copimine.fabric.RiftMobs.Guardian g){if(free(g))r.holdBoss(g);}
    static void pose(me.copimine.fabric.RiftMobs.Guardian g,int id,int ticks){if(free(g))g.cast(id,ticks);}
    static void release(){
        var w=owner;
        if(w!=null){
            Set<LevelChunk> touched=new HashSet<>();
            for(var p:cells){
                LevelChunk c=w.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
                if(c==null)continue; // unloaded with the exact undo entry; processed at chunk load
                touched.add(c);
                if(c.getBlockState(p)==SHEET) w.setBlock(p,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
            }
            for(var c:touched){((AttachmentTarget)c).removeAttached(JOURNAL);c.markUnsaved();}
        }
        cells.clear(); owner=null;
    }
    static void stage(int s){if(s!=0 && owner!=null)release();} static int count(){return cells.size();}
    static void warn(ServerLevel w,GuardianGeyserPlan.Plan plan){
        release(); if(w==null || plan==null)return;
        owner=w;
        Map<LevelChunk,List<Long>> byChunk=new HashMap<>();
        for(var vent:plan.vents()){
            var f=vent.floor(); int y=(int)Math.round(f.floor());
            if(Math.abs(y-f.floor())>.02)continue;
            BlockPos p=new BlockPos(f.x(),y,f.z()); if(!w.hasChunkAt(p)||!w.getBlockState(p).is(Blocks.AIR) || !w.getBlockState(p.below()).isFaceSturdy(w,p.below(),Direction.UP))continue;
            boolean foreign=false;
            for(var d:Direction.values()){
                BlockPos n=p.relative(d); if(!w.hasChunkAt(n) || !w.getFluidState(n).isEmpty()){foreign=true;break;}
            }
            if(foreign||cells.size()>=384||!cells.add(p))continue;
            byChunk.computeIfAbsent(w.getChunkAt(p),unused->new ArrayList<>()).add(p.asLong());
        }
        for(var e:byChunk.entrySet()){
            ((AttachmentTarget)e.getKey()).setAttached(JOURNAL,List.copyOf(e.getValue())); e.getKey().markUnsaved();
        }
        for(var p:cells)w.setBlock(p,SHEET,Block.UPDATE_CLIENTS);
    }
}
