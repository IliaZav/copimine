package me.copimine.fabric.event;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;

/** Server-thread guards; no block writes, chunk tickets, or alternate damage dispatch. */
public final class GuardianHazardSafety {
    private static final WeakHashMap<RiftService,Beam> BEAMS=new WeakHashMap<>();
    // RiftService owns one active event. Do not retain a closed server world.
    private static Surface watch;

    private record Beam(long generation,Vec3 from,Vec3 to) {}

    static void clearBeam(RiftService service){BEAMS.remove(service);}
    static void rememberBeam(RiftService service,Vec3 from,Vec3 to){
        BEAMS.put(service,new Beam(service.bossGeneration(),from,to));
    }

    /** At impact vanilla may shorten this announced segment, but never extend it. */
    public static Vec3 warnedBeamEnd(RiftService owner,Vec3 from){
        var beam=BEAMS.get(owner);
        return beam!=null && beam.generation()==owner.bossGeneration() && beam.from().equals(from)
                ?beam.to():from;
    }

    private static final class Surface {
        final Object owner;
        final WeakReference<ServerLevel> world;
        final int minX,maxX,minZ,maxZ,minY,maxY;
        boolean dirty;
        Surface(Object owner,ServerLevel world,ArenaConfig arena,double floor){
            this.owner=owner;this.world=new WeakReference<>(world);
            int x=Mth.floor(arena.x()),z=Mth.floor(arena.z()),r=arena.radius()+1;
            // Native sample explores -8.5..+5, then checks standing/step clearance.
            minX=x-r;maxX=x+r;minZ=z-r;maxZ=z+r;
            minY=Mth.floor(floor-9.5);maxY=Mth.floor(floor+8);
        }
        boolean contains(BlockPos p){
            int x=p.getX(), y=p.getY(), z=p.getZ();
            return x>=minX&&x<=maxX&&z>=minZ&&z<=maxZ&&y>=minY&&y<=maxY;
        }
    }

    public static void watchSurface(Object owner,ServerLevel world,ArenaConfig arena,double guardianY){
        if(watch!=null && watch.owner==owner && watch.world.get()==world)return;
        watch=new Surface(owner,world,arena,Math.clamp(guardianY,arena.y()-7,arena.y()+7));
    }

    public static boolean dirty(Object owner){return watch!=null&&watch.owner==owner&&watch.dirty;}
    public static void retire(Object owner){if(watch!=null&&watch.owner==owner)watch=null;}

    /** Called only after vanilla committed a different block state. */
    public static void changed(ServerLevel world,BlockPos pos,BlockState prior,BlockState current){
        var w=watch;
        if(w==null||w.dirty||w.world.get()!=world||!w.contains(pos)||prior==current
                ||!world.getServer().isSameThread())return;
        if(prior.getFluidState().isEmpty()!=current.getFluidState().isEmpty()){
            w.dirty=true;return;
        }
        var a=prior.getCollisionShape(world,pos);
        var b=current.getCollisionShape(world,pos);
        // Only a physical change invalidates the proof. A full grass/dirt/stone
        // replacement with the same support shape cannot close a route.
        if(a!=b&&Shapes.joinIsNotEmpty(a,b,BooleanOp.NOT_SAME))w.dirty=true;
    }

    private GuardianHazardSafety(){}
}
