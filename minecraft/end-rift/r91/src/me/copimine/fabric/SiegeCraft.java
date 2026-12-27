package me.copimine.fabric;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.RiftMobs.Ram;
import me.copimine.fabric.event.ArenaConfig;
import static me.copimine.fabric.SiegeVisualFrame.*;
import static net.minecraft.core.particles.ParticleTypes.*;

/** Steering only during the pre-charge walk. A committed drive never tracks its target. */
public final class SiegeCraft {
    private record Turn(long tick,Vec3 dir){}
    private static final Map<Ram,Turn> turns=new WeakHashMap<>();
    static Vec3 smooth(Vec3 prev,Vec3 desired){
        if(prev==null||prev.dot(desired)<-.5)return desired;
        return prev.scale(.68).add(desired.scale(.32)).normalize();
    }
    static boolean clear(Ram ram,ArenaConfig arena,Vec3 direction){
        var level=ram.level();
        for(double dist:new double[]{.8,1.65,2.7}){
            var v=direction.scale(dist);
            var p=ram.position().add(v);
            if(arena.distanceSqr(p.x,p.z)>Math.pow(arena.radius()-1.6,2))return false;
            var below=BlockPos.containing(p.add(0,-.25,0));
            if(!level.hasChunkAt(below)||!level.getBlockState(below).isCollisionShapeFullBlock(level,below)
              ||!level.noBlockCollision(ram,ram.getBoundingBox().deflate(.04).move(v)))return false;
        }
        return true;
    }
    public static Vec3 runup(Ram ram,ArenaConfig arena,Vec3 delta){
        var raw=RamRhythm.runup(ram,arena,delta);
        if(raw==null){turns.remove(ram);return null;}
        var old=turns.get(ram);
        long now=ram.level().getGameTime();
        if(old!=null&&now==old.tick)return old.dir.scale(raw.length());
        Vec3 aim=raw.normalize();
        var steer=smooth(old!=null&&now-old.tick<=4?old.dir:null,aim);
        for(double angle:new double[]{0,.39,-.39,.79,-.79,1.22,-1.22}){
            var candidate=steer.yRot((float)angle);
            if(clear(ram,arena,candidate)){
                turns.put(ram,new Turn(now,candidate));
                return candidate.scale(raw.length());
            }
        }
        turns.remove(ram);
        return null;
    }
    // Use real cue locations and the same recipients as the encounter, including tower volleys.
    public static void emit(Protocol.Fx fx,List<ServerPlayer> players){
        if(players.isEmpty()||fx.label()==null)return;
        var pos=new Vec3(fx.x(),fx.y(),fx.z());
        if(!Double.isFinite(pos.lengthSqr()))return;
        ParticleOptions dust;
        ServerLevel dustWorld=null;
        int n;
        double spread,lift;
        switch(fx.label()){
            case CHARGE,HORN_PREP,TREMOR->{dust=CLOUD;n=5;spread=.53;lift=.16;}
            case PLATE,RAM_CONTACT,HORN_HIT->{dust=CRIT;n=13;spread=.63;lift=.64;}
            case WALL,FORT_BREAK,RISE,HOOF->{
                ServerPlayer ref=null;
                for(var cand:players){
                    if(!cand.isSpectator()&&cand.isAlive()&&cand.distanceToSqr(pos)<=52*52){ref=cand;break;}
                }
                if(ref==null)return;
                dustWorld=ref.level();
                var floor=BlockPos.containing(pos.add(0,-.25,0));
                if(!dustWorld.hasChunkAt(floor))return;
                var state=dustWorld.getBlockState(floor);
                dust=state.isAir()?POOF:new BlockParticleOption(BLOCK,state);
                n=fx.label().equals(HOOF)?4:16;spread=.78;lift=.13;
            }
            case REINFORCE->{dust=WAX_ON;n=7;spread=.63;lift=1.1;}
            case ARCHER_DRAW->{dust=ENCHANTED_HIT;n=3;spread=.14;lift=.03;}
            case ARCHER_RELEASE,SENTINEL_FAN,SENTINEL_TIGHT->{dust=POOF;n=5;spread=.2;lift=.09;}
            case SPIDER->{dust=SPIT;n=6;spread=.25;lift=.16;}
            case ORDNANCE_IMPACT->{dust=LARGE_SMOKE;n=6;spread=.31;lift=.24;}
            default->{return;}
        }
        for(var player:players){
            if(player.isSpectator()||!player.isAlive()||(dustWorld!=null&&player.level()!=dustWorld)||player.distanceToSqr(pos)>52*52)continue;
            var world=player.level();
            world.sendParticles(player,dust,false,false,pos.x,pos.y+lift,pos.z,n,spread,.18,spread,.044);
            if(fx.label().equals(PLATE)||fx.label().equals(FORT_BREAK))
                world.sendParticles(player,ELECTRIC_SPARK,false,false,pos.x,pos.y+.95,pos.z,9,.54,.36,.54,.17);
        }
    }
}
