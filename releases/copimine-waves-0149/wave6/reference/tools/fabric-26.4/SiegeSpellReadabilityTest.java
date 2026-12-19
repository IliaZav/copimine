package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegeVisualFrame;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Width and timing checks use the same byte payload the dedicated server sends. */
public final class SiegeSpellReadabilityTest {
    record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d){List<Vec3> vertices(){return List.of(a,b,c,d);}}
    static List<Face> mesh(Protocol.Fx fx,double age,int lod){
        var faces=new ArrayList<Face>();
        RiftSpellGeometry.emit(fx,age,Vec3.ZERO,lod,(a,b,c,d,m,p)->faces.add(new Face(a,b,c,d)));
        return faces;
    }
    static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    public static void main(String[] args){
        var corridor=new Protocol.Fx(Protocol.Fx.BEAM,0,.35,0,13,.35,0,0xffaf73,16,"siege_charge_warn");
        var faces=mesh(corridor,6,2);
        var vertices=faces.stream().flatMap(f->f.vertices().stream()).toList();
        check(vertices.stream().anyMatch(v->v.z>=1.20),"right edge of a real 1.95m ram plus a player was not shown");
        check(vertices.stream().anyMatch(v->v.z<=-1.20),"left edge of the charge was not shown");
        check(vertices.stream().allMatch(v->v.x>=-.04 && v.x<=13.04),"charge guides overrun their terrain-clipped endpoint");
        var along=new Vec3(1,0,1).normalize();
        var orthogonal=new Vec3(-along.z,0,along.x);
        var full=SiegeVisualFrame.unobstructedCharge(7);
        check(full>54 && full<55,"current last plate unobstructed server sweep should exceed 50 blocks");
        var diagonal=mesh(SiegeVisualFrame.charge(Vec3.ZERO,along.scale(full),16),5,2);
        var diagonalVertices=diagonal.stream().flatMap(f->f.vertices().stream()).toList();
        check(diagonalVertices.stream().mapToDouble(p->p.dot(along)).max().orElse(0)>full-.05,
                "legal far full-speed corridor is visible all the way to its endpoint");
        check(diagonalVertices.stream().mapToDouble(p->p.dot(orthogonal)).max().orElse(0)>=1.80 &&
                diagonalVertices.stream().mapToDouble(p->p.dot(orthogonal)).min().orElse(0)<=-1.80,
                "diagonal artwork covers the real swept AABB instead of hiding .53 blocks of contact");
        for(boolean cannon:new boolean[]{false,true}){
            var impact=mesh(SiegeVisualFrame.ordnance(Vec3.ZERO,Direction.EAST,cannon),6,2);
            check(!impact.isEmpty()&&impact.stream().flatMap(p->p.vertices().stream()).allMatch(p->p.x>=0),
                    "debris must expand out of the contacted wall, not through it");
        }
        var horn=me.copimine.fabric.SiegeVisualFrame.horn(Vec3.ZERO,0,true);
        var hornVolume=mesh(horn,3,2);
        check(hornVolume.stream().flatMap(f->f.vertices().stream()).anyMatch(p->p.y>.42),"horn is a flat old sweep rather than an authored three-dimensional strike");
        check(Math.abs(horn.a()-3.45)<1e-8 && Math.abs(horn.c()-.94)<1e-8,"horn warning is not the native contact geometry");
        var shock=new Protocol.Shock(100,0,0,0,true);
        boolean[] visible=new boolean[36];for(int idx=0;idx<36;idx++)visible[idx]=idx>=1&&idx<=8;
        var faults=new ArrayList<Vec3>();
        SiegeSpellMesh.fault(shock,20,Vec3.ZERO,36,visible,(a,b,c,d,material,color)->faults.addAll(List.of(a,b,c,d)));
        check(!faults.isEmpty()&&faults.stream().allMatch(p->p.x>=0&&p.z>=0),"the quake rendered past an occluded sector");
        check(faults.stream().mapToDouble(Vec3::horizontalDistance).max().orElseThrow()<=26*21/36.0+1e-7,"visible shock exceeds real front radius");
        faults.clear();
        SiegeSpellMesh.fault(shock,20,Vec3.ZERO,36,new boolean[36],(a,b,c,d,material,color)->faults.add(a));
        check(faults.isEmpty(),"solid obstruction still shows a hit zone on the other side");
        for(var sample:List.of(corridor,horn,me.copimine.fabric.SiegeVisualFrame.horn(Vec3.ZERO,2.1,false),
                me.copimine.fabric.SiegeVisualFrame.muzzle(Vec3.ZERO,new Vec3(1,.12,0),true,true,19),
                new Protocol.Fx(Protocol.Fx.RING,0,0,0,3,4,36,0xF09A59,60,"siege_warning:52:31"),
                new Protocol.Fx(Protocol.Fx.DEBRIS,0,0,0,1.67,1.3,4,0xE8AE72,34,"siege_plate_break"),
                SiegeVisualFrame.ordnance(Vec3.ZERO,Direction.NORTH,true),
                SiegeVisualFrame.ordnance(Vec3.ZERO,Direction.UP,false))){
            for(int lod=0;lod<3;lod++){
                var shape=mesh(sample,sample.ticks()*.44,lod);
                check(!shape.isEmpty()&&shape.size()<300,"unexpectedly expensive or missing siege cue "+sample.label());
                for(var face:shape){
                    check(face.vertices().stream().allMatch(p->Double.isFinite(p.x+p.y+p.z)),"non-finite vertex "+sample.label());
                    check(face.b.subtract(face.a).cross(face.c.subtract(face.a)).lengthSqr()>1e-10,"degenerate face "+sample.label());
                }
            }
        }
        System.out.println("Wave 6 mesh PASS: swept width, clipped horn footprint, wall-masked exact quake, authored cues and bounded geometry");
    }
}
