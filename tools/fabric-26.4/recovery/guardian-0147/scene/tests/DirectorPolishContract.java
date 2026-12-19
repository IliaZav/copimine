package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.SealVictoryFrame;
import me.copimine.fabric.SealVictoryTimeline;
import net.minecraft.world.phys.Vec3;

public final class DirectorPolishContract {
    record Face(List<Vec3> v, int mat, int tint, boolean light) {}
    static List<Face> rift(double age, int detail){
        var out=new ArrayList<Face>();
        SealCeilingRift.rupture((a,b,c,d,m,t,g)->out.add(new Face(List.of(a,b,c,d),m,t,g)),1924,
            4,8,112,34,41,age,false,8,100,detail);
        return out;
    }
    static List<Face> victory(double age, int detail){
        var out=new ArrayList<Face>();
        var f=new SealVictoryFrame(1,1,1,(int)age,SealVictoryFrame.ACTIVE,1924,1,
                4,71,8,0,4,8,112,34,false);
        SealVictoryMesh.render((a,b,c,d,m,t,g)->out.add(new Face(List.of(a,b,c,d),m,t,g)), f, age,(x,z)->71,detail);
        return out;
    }
    static double side(Vec3 point){
        var angle=SealSceneMesh.apertureAngle(1924);
        return -Math.sin(angle)*(point.x-4)+Math.cos(angle)*(point.z-8);
    }
    static void need(boolean b,String message){if(!b)throw new AssertionError(message);}
    public static void main(String[] args){
        var failures=new ArrayList<String>();
        var way=rift(134,2);
        if(way.stream().filter(f->!f.light).flatMap(f->f.v.stream()).noneMatch(p->Math.abs(side(p))>1.0))
            failures.add("no narrow branching roof faults beyond primary aperture shoulders");
        if(rift(120,2).equals(rift(116,2)))failures.add("the roof does not respond to journal peel rhythm");
        need(way.size()<530&&rift(134,0).size()<way.size(),"ceiling LOD budget");
        need(way.stream().flatMap(f->f.v.stream()).allMatch(p->p.y<112&&p.y>111&&Math.abs(side(p))<1.78),"roof geometry drift");
        var close=victory(271,2);
        if(close.stream().filter(f->f.light&&f.v.stream().allMatch(p->p.y>111&&p.y<112))
            .noneMatch(f->f.v.stream().anyMatch(p->side(p)<-.055)&&f.v.stream().anyMatch(p->side(p)>.055)))
            failures.add("victory has no tangible cross-lip stitches during seal repair");
        need(SealVictoryTimeline.TICKS==400&&victory(330,2).isEmpty(),"400t victory / 70t quiet changed");
        need(close.size()<200&&victory(271,0).size()<close.size(),"closure LOD/budget");
        if(!failures.isEmpty())throw new AssertionError(String.join("; ",failures));
        System.out.println("PHASE_IV_POLISH_PASS roofFaces="+way.size()+" closeFaces="+close.size());
    }
}
