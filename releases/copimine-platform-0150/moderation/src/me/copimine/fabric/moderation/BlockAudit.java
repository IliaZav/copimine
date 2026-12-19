package me.copimine.fabric.moderation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.event.RiftService;
import org.slf4j.LoggerFactory;
import static me.copimine.fabric.moderation.ModerationPolicy.*;

public final class BlockAudit implements AutoCloseable {
    private static final org.slf4j.Logger LOG=LoggerFactory.getLogger("CopiMine Moderation");
    private static final ThreadLocal<Scope> SCOPED=new ThreadLocal<>();
    static volatile BlockAudit live;
    private final MinecraftServer server;
    private final AppendLog<Change> log;
    private final Map<Key,ArrayDeque<Change>> history=new HashMap<>();
    private final Map<UUID,Preview> previews=new HashMap<>();
    private final long firstBootSequence;
    private boolean reported, dirty;

    BlockAudit(MinecraftServer server,Path path) throws IOException {
        this.server=server;
        log=new AppendLog<>(path,Change.class,Change::seq,Change::valid,16L*1024*1024,this::index);
        firstBootSequence=log.nextSequence();
    }
    private void index(Change row) {
        var q=history.computeIfAbsent(row.key(),ignored->new ArrayDeque<>());
        q.addFirst(row);
        if(q.size()>MAX_ROWS_AT_POS)q.removeLast();
    }
    static Key key(ServerLevel level,BlockPos pos) {
        return new Key(level.dimension().identifier().toString(),pos.getX(),pos.getY(),pos.getZ());
    }
    static String label(BlockState s) {
        var id=BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        if(s.getProperties().isEmpty())return id;
        if(s.getProperties().size()==1&&s.hasProperty(RotatedPillarBlock.AXIS))
            return id+"[axis="+s.getValue(RotatedPillarBlock.AXIS).getSerializedName()+"]";
        return id+s.toString().substring(s.toString().indexOf('}')+1);
    }
    private static boolean safeState(BlockState s) {
        return !s.hasBlockEntity()&&stable(label(s));
    }
    private static boolean actor(ServerPlayer p) {
        return p!=null && p.isAlive() && !p.isSpectator() && AuthModule.isAuthenticated(p);
    }
    public static final class Scope {
        final BlockAudit journal;
        final Scope previous;
        final ServerLevel level;
        final ServerPlayer player;
        final Edit edit;
        BlockPos at;
        BlockState before;
        Scope(BlockAudit journal,ServerLevel level,ServerPlayer player,Edit edit) {
            this.previous=SCOPED.get();this.journal=journal;this.level=level;this.player=player;this.edit=edit;SCOPED.set(this);
        }
    }
    public static Scope playerBreak(ServerLevel level,ServerPlayer player,BlockPos at) {
        var log=forLevel(level);
        if(log==null||!actor(player))return null;
        var scope=new Scope(log,level,player,Edit.BREAK);
        select(level,at);
        return scope;
    }
    public static Scope playerPlace(ServerLevel level,ServerPlayer player) {
        var log=forLevel(level);
        return log==null||!actor(player)?null:new Scope(log,level,player,Edit.PLACE);
    }
    public static void select(ServerLevel level,BlockPos pos) {
        var scope=SCOPED.get();
        if(scope==null||scope.level!=level||scope.at!=null||!level.isLoaded(pos))return;
        scope.at=pos.immutable();scope.before=level.getBlockState(scope.at);
    }
    public static void finish(Scope scope,boolean accepted) {
        if(scope==null)return;
        try {
            if(scope.edit!=Edit.RESTORE_PENDING && scope.at!=null && scope.level.isLoaded(scope.at)) {
                var after=scope.level.getBlockState(scope.at);
                if (scope.before != after) {
                    var p=scope.player;
                    scope.journal.record(key(scope.level,scope.at),accepted?scope.edit:Edit.TOUCH,
                        accepted?p.getUUID().toString():"",accepted?p.getGameProfile().name():"",
                        label(scope.before),label(after),accepted&&safeState(scope.before)&&safeState(after),0,false);
                }
            }
        }finally{if(scope.previous==null)SCOPED.remove();else SCOPED.set(scope.previous);}
    }
    private static BlockAudit forLevel(ServerLevel level) {
        var j=live;
        return j!=null&&j.server==level.getServer()&&j.server.isSameThread()&&j.healthy()?j:null;
    }
    public static BlockState observe(ServerLevel level,BlockPos pos) {
        var j=forLevel(level);
        if(j==null || !level.isLoaded(pos))return null;
        for(var scope=SCOPED.get();scope!=null;scope=scope.previous)
            if(scope.level==level && pos.equals(scope.at))return null;
        return j.history.containsKey(key(level,pos)) ? level.getBlockState(pos):null;
    }
    public static void observed(ServerLevel level,BlockPos pos,BlockState before) {
        if(before==null || !level.isLoaded(pos))return;
        var j=forLevel(level);
        var after=level.getBlockState(pos);
        if(j!=null&&before!=after)j.record(key(level,pos),Edit.TOUCH,"","",label(before),label(after),false,0,false);
    }
    private Change record(Key key,Edit edit,String who,String name,String before,String after,boolean safe,long related,boolean durable) {
        try {
            var c=log.add(seq->new Change(seq,System.currentTimeMillis(),key,edit,who,name,before,after,safe,related),durable);
            index(c);dirty|=!durable;return c;
        }catch(IOException|RuntimeException e){fault(e);return null;}
    }
    private void fault(Exception e) {
        if(!reported){reported=true;LOG.error("Block audit disabled; no rollback allowed: {}",e.toString());}
    }
    boolean healthy(){return !reported&&log.healthy();}
    void tick(int now){ 
        if(now%20==0 && dirty && healthy())try{log.flush();dirty=false;}catch(IOException e){fault(e);}
        if(now%20==0)previews.values().removeIf(p->p.until < now);
    }
    List<Change> at(ServerLevel level,BlockPos pos) {
        var q=history.get(key(level,pos));
        return q==null?List.of():List.copyOf(q);
    }
    record Preview(UUID lease,int until,ServerLevel level,Key center,List<Restore> changes,int unsafe,UUID admin){}
    private boolean inRift(ServerLevel level,BlockPos pos) {
        var r=RiftService.get();var a=r.arena();
        return r.active() && a!=null && (a.world().isBlank() || a.world().equals(level.dimension().identifier().toString())) && Math.hypot(pos.getX()-a.x(),pos.getZ()-a.z()) < a.radius()+30;
    }
    private boolean fits(ServerLevel level,BlockPos at,Restore plan) {
        if(!level.isLoaded(at)||!level.getWorldBorder().isWithinBounds(at)||inRift(level,at))return false;
        var q=history.get(plan.key());
        var current=level.getBlockState(at);
        if(q==null||!plan.compatible(q.peekFirst(),label(current))||!safeState(current)||level.getBlockEntity(at)!=null)return false;
        for (Direction side:Direction.values()) {
            var next=at.relative(side);
            if(!level.isLoaded(next))return false;
            var neighbor=level.getBlockState(next);
            // Do not disconnect adjacent block entities, fluids or attachment-bearing blocks.
            if(!neighbor.isAir()&&!safeState(neighbor)
                &&(!INERT_NEIGHBORS.contains(BuiltInRegistries.BLOCK.getKey(neighbor.getBlock()).toString())||neighbor.hasBlockEntity()))return false;
        }
        var original=state(plan.original());
        if(original==null||!safeState(original))return false;
        return original.isAir()||level.getEntitiesOfClass(LivingEntity.class,new AABB(at),LivingEntity::isAlive).isEmpty();
    }
    private static BlockState state(String id) {
        if(!stable(id))return null;
        int property=id.indexOf('[');
        var base=BuiltInRegistries.BLOCK.getOptional(Identifier.parse(property<0?id:id.substring(0,property)))
            .map(Block::defaultBlockState).orElse(null);
        if(property<0||base==null)return base;
        if(!base.hasProperty(RotatedPillarBlock.AXIS))return null;
        return base.setValue(RotatedPillarBlock.AXIS,switch(id.charAt(property+6)){
            case 'x'->Direction.Axis.X;case 'y'->Direction.Axis.Y;default->Direction.Axis.Z;
        });
    }
    Preview preview(ServerPlayer admin,ServerLevel level,BlockPos center,int radius,String actor,long since) {
        if(!healthy()||!ModerationModule.admin(admin)||radius<0||radius>MAX_RADIUS)return null;
        var origin=key(level,center);var list=new ArrayList<Restore>();int unsafe=0;
        for(int x=center.getX()-radius;x<=center.getX()+radius;x++)for(int y=center.getY()-radius;y<=center.getY()+radius;y++)
            for(int z=center.getZ()-radius;z<=center.getZ()+radius;z++){
                var k=new Key(origin.dimension(),x,y,z);var q=history.get(k);
                if(q==null||q.isEmpty())continue;
                var tip=q.peekFirst();
                if(!tip.actor().equals(actor)) {
                    if(q.stream().anyMatch(row->row.attributable()&&row.actor().equals(actor)))unsafe++;
                    continue;
                }
                var persistedSinceBoot=q.stream().takeWhile(row->row.seq()>=firstBootSequence).toList();
                var plan=ModerationPolicy.plan(persistedSinceBoot,actor,since);
                if(plan.isEmpty()||!fits(level,new BlockPos(x,y,z),plan.get())){unsafe++;continue;}
                list.add(plan.get());
                if(list.size()>MAX_RESTORE){previews.remove(admin.getUUID());return null;}
            }
        if(list.isEmpty()){previews.remove(admin.getUUID());return new Preview(UUID.randomUUID(),0,level,origin,List.of(),unsafe,admin.getUUID());}
        var p=new Preview(UUID.randomUUID(),server.getTickCount()+(int)PREVIEW_TICKS,level,origin,List.copyOf(list),unsafe,admin.getUUID());
        previews.put(admin.getUUID(),p);return p;
    }
    Preview pending(ServerPlayer admin) {
        return admin==null?null:previews.get(admin.getUUID());
    }
    void forget(UUID id){previews.remove(id);}
    int restore(ServerPlayer admin,String lease) {
        if(!healthy()||!ModerationModule.admin(admin))return -1;
        var p=previews.get(admin.getUUID());
        if(p==null||!p.lease().toString().equals(lease)||p.until()<server.getTickCount()||p.level()!=admin.level())return -1;
        previews.remove(admin.getUUID());
        for(var c:p.changes())if(!fits(p.level(),new BlockPos(c.key().x(),c.key().y(),c.key().z()),c))return -1;
        int changed=0;
        for(var c:p.changes()){
            var at=new BlockPos(c.key().x(),c.key().y(),c.key().z());
            if(!fits(p.level(),at,c))break;
            var actor=admin.getUUID().toString();var name=admin.getGameProfile().name();
            var intent=record(c.key(),Edit.RESTORE_PENDING,actor,name,c.current(),c.original(),false,c.observed(),true);
            if(intent==null)break;
            var s=new Scope(this,p.level(),admin,Edit.RESTORE_PENDING);s.at=at;
            boolean ok=false;
            try{
                ok=p.level().setBlock(at,state(c.original()),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS)
                    && label(p.level().getBlockState(at)).equals(c.original());
                if(ok)changed++;
            }catch(RuntimeException failure){
                LOG.error("Block restoration requires review for audit entry {}",intent.seq(),failure);
            }finally{finish(s,false);}
            if(record(c.key(),ok?Edit.RESTORE_APPLIED:Edit.RESTORE_FAILED,actor,name,c.current(),
                label(p.level().getBlockState(at)),false,intent.seq(),true)==null||!ok)break;
        }
        return changed;
    }
    public void close()throws IOException{log.close();}
}
