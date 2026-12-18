package me.copimine.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegeBallistics;
import net.minecraft.world.phys.Vec3;

public final class RiftSpellGeometryTest {
    record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,RiftSpellGeometry.Material material,int color){
        List<Vec3> vertices(){return List.of(a,b,c,d);}
    }
    private static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    static List<Face> mesh(Protocol.Fx fx,double age,Vec3 camera,int lod){
        var result=new ArrayList<Face>();
        RiftSpellGeometry.emit(fx,age,camera,lod,(a,b,c,d,m,cx)->result.add(new Face(a,b,c,d,m,cx)));
        for(var face:result){
            check(face.vertices().stream().allMatch(v->Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z)),"non-finite spell coordinates");
            check(new HashSet<>(face.vertices()).size()==4,"collapsed face in "+fx.label());
            check(face.b.subtract(face.a).cross(face.c.subtract(face.a)).lengthSqr()>1e-10,"zero normal in "+fx.label());
            check((face.color>>>24)>0,"transparent quads should not occupy batch slots");
        }
        check(result.size()<=390,"effect exceeded native per-frame budget in "+fx.label()+": "+result.size());
        return result;
    }
    private static Protocol.Fx fx(byte kind,double a,double b,double c,int ticks,String label){
        return new Protocol.Fx(kind,0,0,0,a,b,c,0xffa372,ticks,label);
    }
    public static void main(String[] args) throws Exception {
        var beam=fx(Protocol.Fx.BEAM,12,17,-8,24,"guardian_beam_live");
        var axis=new Vec3(12,17,-8).normalize();
        var cylinder=mesh(beam,6,Vec3.ZERO,2);
        double radial=cylinder.stream().flatMap(f->f.vertices().stream()).mapToDouble(p->p.subtract(axis.scale(p.dot(axis))).length()).max().orElseThrow();
        check(Math.abs(radial-1.7)<1e-7,"Last Seal's drawn collision envelope must be 1.70 even on an inclined beam");
        var offset=new Vec3(13112,290,-21846);
        var shifted=new Protocol.Fx(beam.kind(),offset.x,offset.y,offset.z,beam.a()+offset.x,beam.b()+offset.y,beam.c()+offset.z,beam.color(),beam.ticks(),beam.label());
        check(mesh(shifted,6,offset,2).equals(cylinder),"large world coordinates alter relative mesh geometry");
        check(mesh(fx(Protocol.Fx.BEAM,0,0,0,16,"guardian_beam_live"),4,Vec3.ZERO,2).isEmpty(),"degenerate clipped beam must be invisible");
        check(!mesh(fx(Protocol.Fx.BEAM,0,20,0,16,"guardian_beam_warn"),4,Vec3.ZERO,2).isEmpty(),"vertical warning requires a valid orthogonal basis");
        var fissure=mesh(fx(Protocol.Fx.GEYSER,2.15,4.8,0,23,"guardian_fissure_live"),0,Vec3.ZERO,2);
        check(fissure.stream().flatMap(f->f.vertices().stream()).mapToDouble(Vec3::horizontalDistance).max().orElseThrow()>=2.15,
                "fissure shrank its real footprint on the damaging frame");
        check(fissure.stream().flatMap(f->f.vertices().stream()).mapToDouble(v->v.y).max().orElseThrow()>4.77,
                "fissure is not a real elevated volume at impact");
        var box=mesh(fx(Protocol.Fx.GEYSER,2.5,6,0,30,"guardian_eruption"),0,Vec3.ZERO,2);
        check(box.stream().flatMap(f->f.vertices().stream()).anyMatch(p->Math.abs(p.x-2.5)<1e-6&&Math.abs(p.z-2.5)<1e-6),
                "square eruption must mark the real square corner (not a circular approximation)");
        var front=mesh(fx(Protocol.Fx.FRONT,32,.41,0,36,"guardian_ring_wave"),12,Vec3.ZERO,2);
        check(front.stream().flatMap(f->f.vertices().stream()).allMatch(p->Math.abs(Math.IEEEremainder(Math.atan2(p.z,p.x)-.41,Math.PI))>=.38-1e-7),
                "front covers one of its two server-safe exit gaps");
        var launch=new Protocol.Fx(Protocol.Fx.BATTERY,-3,11,0,19,0,4,0xffb76b,48,"cannon:10:2");
        var shot=new SiegeBallistics(new Vec3(launch.x(),launch.y(),launch.z()),new Vec3(launch.a(),launch.b(),launch.c()),true);
        var battery=mesh(launch,2,Vec3.ZERO,2);
        check(!battery.isEmpty()&&battery.stream().flatMap(f->f.vertices().stream())
                .allMatch(p->p.distanceTo(shot.at(0))<1.10),"ignition moved off the real tower muzzle");
        check(mesh(launch,18.75,Vec3.ZERO,2).isEmpty(),"the generic shell survived beside its authored projectile pass");
        var ring=mesh(fx(Protocol.Fx.RING,3,0,0,24,"siege_warning"),9,Vec3.ZERO,2);
        var wallWarning=mesh(fx(Protocol.Fx.RING,3,4,36,64,"siege_warning:10:2"),9,Vec3.ZERO,2);
        check(wallWarning.stream().flatMap(f->f.vertices().stream()).mapToDouble(v->v.y).max().orElseThrow()>2.9,
                "clipped mortar warning does not mark its actual wall face");
        var shellA=fx(Protocol.Fx.BATTERY,9,0,2,48,"cannon:10:2");
        var shellB=fx(Protocol.Fx.BATTERY,9,0,2,48,"cannon:10:3");
        var warningA=fx(Protocol.Fx.RING,3,1,48,72,"siege_warning:10:2");
        var movedWarningA=fx(Protocol.Fx.RING,3,4,12,12,"siege_warning:10:2");
        var impact=fx(Protocol.Fx.BATTERY,9,0,2,0,"impact:10:2");
        check(SiegeFxIds.terminal(shellA,impact)&&SiegeFxIds.terminal(warningA,impact)&&!SiegeFxIds.terminal(shellB,impact),
                "one impacting shell must not remove another identical target");
        check(SiegeFxIds.refresh(warningA,movedWarningA)&&!SiegeFxIds.refresh(shellA,movedWarningA),"terrain refresh replaces only its keyed warning");
        check(SiegeFxIds.terminal(shellB,fx(Protocol.Fx.BATTERY,0,0,0,0,"cancel:10"))
                && !SiegeFxIds.terminal(shellB,fx(Protocol.Fx.BATTERY,0,0,0,0,"cancel:11")),"tower scoped cancellation");
        var stomp=new ArrayList<Vec3>();
        RiftSpellGeometry.trample(new Protocol.Shock(100,0,0,0,true),18,Vec3.ZERO,2,(a,b,c,d,m,color)->stomp.addAll(List.of(a,b,c,d)));
        check(!stomp.isEmpty()&&Math.abs(stomp.stream().mapToDouble(Vec3::horizontalDistance).max().orElseThrow()-26*19/36.0)<1e-6,
                "hoof shock mesh does not follow the real leading hit radius");
        check(ring.stream().anyMatch(f->f.b.subtract(f.a).cross(f.c.subtract(f.a)).y>.0001),"landing zone faces downward from the player's view");
        var sweep=fx(Protocol.Fx.SWEEP,12,1,0,44,"guardian_sweep");
        check(mesh(sweep,18,Vec3.ZERO,2).stream().flatMap(f->f.vertices().stream()).mapToDouble(v->v.y).distinct().count()>4,
                "sweep is a flat strip instead of volumetric geometry");
        var materials=new HashSet<RiftSpellGeometry.Material>();
        for(var sample:List.of(beam,sweep,fx(Protocol.Fx.GEYSER,2.5,6,0,30,"guardian_eruption"),
                fx(Protocol.Fx.ARC,2.15,.42,Math.PI,28,"guardian_fissure_warn"),
                fx(Protocol.Fx.RING,6,0,0,37,"trial_burst_warning"),fx(Protocol.Fx.DEBRIS,2,0,0,30,"rubble"),
                fx(Protocol.Fx.SPAWN,4,0,0,22,"guardian_spawn"),fx(Protocol.Fx.SLASH,2,0,0,17,"guardian_shield"))){
            for(int lod=0;lod<3;lod++)for(int age=0;age<sample.ticks();age+=3){
                var faces=mesh(sample,age,Vec3.ZERO,lod);
                check(!faces.isEmpty(),"spell phase vanished: "+sample.label()+" t="+age);
                for(var shape:faces)materials.add(shape.material());
            }
        }
        check(materials.size()==4,"material atlas is not exercised by all native mesh families");
        System.out.println("RiftSpellGeometryTest PASS: volumes, face normals, fixed widths, two exact exits, terrain footprint, projectile trajectory and bounded LOD");
    }
}
