package me.copimine.fabric.event;

import java.util.*;
import me.copimine.fabric.RiftMobs;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Transient actors are rebuilt only from the unpaid slots of each durable cohort. */
public final class WaveFourFront {
    static final int OPEN=20, REINFORCE=8;
    static final String PREFIX="w4.front.", MARK="copimine.w4.guard";
    private static RunState state;
    private static ServerLevel world;
    private static RiftService r;
    private static final Map<Integer,Guard> living=new HashMap<>();
    private static boolean listening;
    private static int cursor;
    private static final class Guard {
        final RiftMobs.Riftling mob;
        Vec3 last; long stalled, hit;
        Guard(RiftMobs.Riftling m,long t){mob=m;last=m.position();stalled=t;hit=t+14;}
    }
    private WaveFourFront(){}
    static String key(int group){return PREFIX+"paid."+group;}
    static long mask(int n){return (1L<<n)-1;}
    static int size(int g){return g==0?OPEN:REINFORCE;}
    static boolean active(){return r!=null && world!=null && state!=null && r.waveFourRunning() && r.state()==state && r.bossGeneration()==state.generation;}
    static boolean eligible(ServerPlayer p){
        if(!active() || p==null || p.level()!=world || !p.isAlive() || p.hasDisconnected() || p.isSpectator() || (state.official&&p.isCreative()) || !r.participant(p) || r.bossPlayer(p.getUUID())!=p) return false;
        ArenaConfig a=r.arena();return a.distanceSqr(p.getX(),p.getZ())<=a.radius()*(double)a.radius() && Math.abs(p.getY()-a.y())<20;
    }
    static void open(RiftService host,ServerLevel level,RunState s,boolean restored){
        clear();r=host;world=level;state=s;
        if(!listening){listening=true;ServerLivingEntityEvents.AFTER_DEATH.register((e,src)->{
            if(active() && e instanceof RiftMobs.Riftling m && m.entityTags().contains(MARK)) {
                for(var entry:living.entrySet())if(entry.getValue().mob==m){pay(entry.getKey());break;}
            }
        });}
        if(!s.cooldowns.containsKey(PREFIX+"v") || !restored){
            s.cooldowns.keySet().removeIf(k->k.startsWith(PREFIX));
            s.cooldowns.put(PREFIX+"v",1L);
            // An R138 checkpoint already past its last tower had no reinforcement objective.
            if(restored) for(int i=0;i<s.target;i++)if(s.obeliskHealth[i]==0)s.cooldowns.put(key(i+1),mask(REINFORCE));
            if(restored && s.progress>=s.target)s.cooldowns.put(key(0),mask(OPEN));
            if(!host.waveFourCheckpoint())return;
        }
    }
    static void clear(){
        for(Guard g:living.values()) if(!g.mob.isRemoved())g.mob.discard();
        living.clear();state=null;world=null;r=null;cursor=0;
    }
    static void pay(int serial){
        if(!active())return;
        int g=serial/32,i=serial%32;long old=state.cooldowns.getOrDefault(key(g),0L);
        if((old&(1L<<i))!=0)return;
        state.cooldowns.put(key(g),old|(1L<<i));r.waveFourCheckpoint();
    }
    static boolean paid(int g,int i){return (state.cooldowns.getOrDefault(key(g),0L)&(1L<<i))!=0;}
    static boolean unlocked(int g){return g==0 || g<=state.target && state.obeliskSites[g-1]!=null && state.obeliskHealth[g-1]==0;}
    static int finalGroup(){return Math.toIntExact(state.cooldowns.getOrDefault(PREFIX+"final",0L));}
    static boolean savedFinish(boolean original,RunState s){
        if(!original || s.wave!=4)return original;
        long group=s.cooldowns.getOrDefault(PREFIX+"final",0L);
        if(group<=0 || group>s.target)return original;
        return (s.cooldowns.getOrDefault(key((int)group),0L)&mask(REINFORCE))==mask(REINFORCE);
    }
    static long maskLimit(long old,String property){
        if(property.equals("seal."+key(0)))return mask(OPEN);
        return old;
    }
    static boolean finish(boolean due){
        if(!due || !active())return due;
        int g=finalGroup();if(g<=0 || g>state.target)return true;
        return (state.cooldowns.getOrDefault(key(g),0L)&mask(REINFORCE))==mask(REINFORCE);
    }
    /** Called before the original mandatory HP/placement checkpoint, so a restart never loses the final slot. */
    static void receipt(RunState s,int slot){
        if(s.progress==s.target && slot>=0 && slot<s.target && s.obeliskHealth[slot]==0)s.cooldowns.put(PREFIX+"final",(long)slot+1);
    }
    static void collapse(RiftService host,RiftMobs.Obelisk actor,int slot){
        if(!active() || host!=r || slot<0 || slot>=state.target || state.obeliskHealth[slot]!=0 || actor.generation()!=state.generation)return;
        blast(host,actor);
    }
    /** Native damage and motion only: no block mutation, fire, extrapolated hitboxes or anti-cheat exceptions. */
    static void blast(RiftService host,RiftMobs.Obelisk source){
        if(!active() || host!=r || source==null || source.level()!=world || source.generation()!=state.generation)return;
        Vec3 origin=source.position().add(0,1.35,0);
        var shell=leaseShell(host,source);
        host.bossSound(origin.x,origin.y,origin.z,SoundEvents.GENERIC_EXPLODE.value(),1.35f,.83f);
        for(ServerPlayer p:host.bossPlayers()){
            if(!eligible(p))continue;
            double d=p.position().add(0,1,0).distanceTo(origin);
            world.sendParticles(p,ParticleTypes.EXPLOSION,false,false,origin.x,origin.y,origin.z,2,.4,.7,.4,0);
            world.sendParticles(p,ParticleTypes.REVERSE_PORTAL,false,false,origin.x,origin.y,origin.z,24,.92,1.15,.92,.19);
            for(int i=0;i<16;i++){double a=i*Math.PI/8, cs=Math.cos(a),sn=Math.sin(a);
                world.sendParticles(p,ParticleTypes.END_ROD,false,false,origin.x+cs*1.35,origin.y-.65,origin.z+sn*1.35,0,cs,.13,sn,.47);}
            if(d>=11 || !clearSight(p,origin,shell))continue;
            double power=1-d/11, horizontal=.45+2.35*power, up=.32+.86*power;
            Vec3 v=p.position().subtract(origin).multiply(1,0,1);
            if(v.lengthSqr()<1.e-5)v=Vec3.directionFromRotation(0,(source.getId()*137)%360);
            v=v.normalize().scale(horizontal);
            var ds=world.damageSources().explosion(source,source);
            p.hurtServer(world,ds,(float)(4+11*power));
            if(!p.isAlive() || !active())continue;
            p.setDeltaMovement(v.x,up,v.z);
            // Same authoritative packet as vanilla explosion knockback, including the affected player.
            p.connection.send(new ClientboundSetEntityMotionPacket(p));
            p.syncVelocity=true;
        }
    }
    static Set<BlockPos> leaseShell(RiftService host,RiftMobs.Obelisk source){
        try {
            var plan=OwnedSurfaces.get(host,host.arena());int slot=source.index;
            if(plan==null || slot<0 || !plan.sockets.containsKey(slot) ||
               !plan.sockets.get(slot).equals(BlockPos.containing(source.position().add(0,.001,0))))return Set.of();
            var out=new HashSet<BlockPos>();
            for(var part:plan.tower(slot))if(part.slot()==slot && OwnedSurfaces.owned(world,part.pos()) &&
                world.getBlockState(part.pos()).equals(part.shape()))out.add(part.pos());
            return Set.copyOf(out);
        }catch(java.io.IOException e){return Set.of();}
    }
    private static boolean clearSight(ServerPlayer p,Vec3 o,Set<BlockPos> shell){
        Vec3 end=p.getEyePosition();
        // Clip the actual ray once. Ignore only unchanged blocks currently leased by the
        // destroyed tower. A neighboring tower, fluid or any player-built wall still blocks it.
        for(int x=(int)Math.floor(Math.min(o.x,end.x))>>4;x<=((int)Math.floor(Math.max(o.x,end.x))>>4);x++)
            for(int z=(int)Math.floor(Math.min(o.z,end.z))>>4;z<=((int)Math.floor(Math.max(o.z,end.z))>>4);z++)if(!world.hasChunk(x,z))return false;
        var clip=new net.minecraft.world.level.ClipContext(o,end,net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.ANY,net.minecraft.world.phys.shapes.CollisionContext.empty()){
            @Override public net.minecraft.world.phys.shapes.VoxelShape getBlockShape(net.minecraft.world.level.block.state.BlockState bs,
                    net.minecraft.world.level.BlockGetter level,BlockPos pos){
                return shell.contains(pos)?net.minecraft.world.phys.shapes.Shapes.empty():super.getBlockShape(bs,level,pos);
            }
        };
        return world.clip(clip).getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }
    public static boolean allow(RiftMobs.Riftling m,DamageSource ds){
        if(m.role()!=4 || !m.entityTags().contains(MARK))return true;
        if(!active() || m.level()!=world || m.generation()!=state.generation)return false;
        return !(ds.getEntity() instanceof ServerPlayer p) || eligible(p);
    }
    static void tick(){
        if(!active())return;
        long now=r.bossTick();var seats=r.bossPlayers().stream().filter(WaveFourFront::eligible).toList();
        if(seats.isEmpty())return;
        final var copy=List.copyOf(living.entrySet());
        for(var e:copy){Guard g=e.getValue();var m=g.mob;
            if(m.isDeadOrDying()){pay(e.getKey());living.remove(e.getKey());continue;}
            if(m.isRemoved()){living.remove(e.getKey());continue;}
            ServerPlayer p=seats.stream().min(Comparator.comparingDouble(m::distanceToSqr)).orElseThrow();
            double d=m.distanceToSqr(p);
            if(!inside(m.position()) || m.getY()<r.arena().y()-8 ||
               (now-g.stalled>=220 && d>12.25 && m.position().distanceToSqr(g.last)<1.)){
                Vec3 dest=site(e.getKey()/32,e.getKey()%32,seats,true);
                if(dest!=null){m.snapTo(dest);m.setDeltaMovement(Vec3.ZERO);m.getNavigation().stop();g.stalled=now;g.last=dest;}
            }else if(m.position().distanceToSqr(g.last)>=1. || d<=12.25){g.stalled=now;g.last=m.position();}
            r.waveThreeMove(m,p,1.05);
            if(d<=5.4 && now>=g.hit && m.hasLineOfSight(p)){g.hit=now+32;r.damage(p,m,3.5);}
        }
        // Try each missing spawn at most once per retry interval; opening/each break admitted immediately.
        if(now%10!=0 && !living.isEmpty() && cursor==state.progress+1)return;
        cursor=state.progress+1;
        for(int g=0;g<=state.target;g++)if(unlocked(g))for(int i=0;i<size(g);i++){
            int id=g*32+i;if(paid(g,i)||living.containsKey(id))continue;
            Vec3 v=site(g,i,seats,false);if(v==null) continue;
            EntityType<RiftMobs.Riftling> type=switch(i%5){case 0,3->RiftMobs.RIFT_ENDER;case 1,4->RiftMobs.RIFT_SPIDER;default->RiftMobs.RIFT_SKELETON;};
            var m=r.spawn(world,type,v.x,v.y,v.z);if(m==null)continue;
            int kind=type==RiftMobs.RIFT_ENDER?0:type==RiftMobs.RIFT_SPIDER?1:2;
            m.bind(state.generation,4,kind);m.addTag(MARK);m.addTag("copimine.w4.cohort."+g);m.setPersistenceRequired();
            m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(g==0?14:18);m.setHealth(m.getMaxHealth());
            living.put(id,new Guard(m,now));
        }
    }
    static void cue(){
        if(!active() || r.bossTick()%20!=0 || state.progress!=state.target || finalGroup()==0 || finish(true))return;
        int left=REINFORCE-Long.bitCount(state.cooldowns.getOrDefault(key(finalGroup()),0L)&mask(REINFORCE));
        for(var p:r.bossPlayers())if(eligible(p))p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket(Component.literal("Последнее подкрепление: "+left+" / "+REINFORCE)));
    }
    static boolean inside(Vec3 p){var a=r.arena();return a.distanceSqr(p.x,p.z)<Math.pow(a.radius()-1,2);}
    static Vec3 site(int g,int index,List<ServerPlayer> seats,boolean rescue){
        var a=r.arena();double seed=(state.generation&31)*.17, phi=index*(Math.PI*(3-Math.sqrt(5)))+seed;
        for(int k=0;k<64;k++){
            double ang=phi+k*2.39996323, rad,x,z;
            if(rescue || k>=32){var p=seats.get((index+k)%seats.size());rad=4.4+(k%4)*1.1;x=p.getX()+Math.cos(ang)*rad;z=p.getZ()+Math.sin(ang)*rad;}
            else if(g==0){rad=(.48+((index+k)%4)*.085)*a.radius();x=a.x()+rad*Math.cos(ang);z=a.z()+rad*Math.sin(ang);}
            else {var s=state.obeliskSites[g-1];rad=3.0+((index+k)%5)*.8;x=s.x()+rad*Math.cos(ang);z=s.z()+rad*Math.sin(ang);}
            if(a.distanceSqr(x,z)>Math.pow(a.radius()-1.6,2))continue;
            BlockPos approx=BlockPos.containing(x,a.y(),z);if(!world.hasChunkAt(approx))continue;
            double y=r.bossGround(x,z);var pos=BlockPos.containing(x,y+.005,z);var floor=world.getBlockState(pos.below());
            if(!floor.isFaceSturdy(world,pos.below(),Direction.UP) || floor.is(Blocks.MAGMA_BLOCK) || floor.is(Blocks.CAMPFIRE) || !world.getFluidState(pos).isEmpty())continue;
            Vec3 v=new Vec3(x,y,z);
            if(seats.stream().anyMatch(p->p.distanceToSqr(v)<8))continue;
            var bb=new AABB(x-.62,y+.001,z-.62,x+.62,y+2.65,z+.62);
            if(world.noCollision(bb)&&world.getEntities((Entity)null,bb,e->e.isAlive()&&e.isPickable()).isEmpty())return v;
        }
        return null;
    }
}
