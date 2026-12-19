package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import me.copimine.fabric.SealVictoryFrame;

public final class ArenaVictoryRegression {
    record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int mat,int color,boolean lit){
        List<Vec3> vertices(){return List.of(a,b,c,d);}
    }
    private static final List<String> misses=new ArrayList<>();
    private static void test(String name,boolean pass){System.out.println("ARENA_IV_POSTLUDE "+name+"="+pass);if(!pass)misses.add(name);}
    private static double span(List<Face> fs,Vec3 relativeTo,Vec3 axis){return fs.stream().flatMap(f->f.vertices().stream()).mapToDouble(x->Math.abs(x.subtract(relativeTo).dot(axis))).max().orElse(0);}
    private static List<Face> closure(double age)throws Exception{
        var fs=new ArrayList<Face>();
        SealSceneMesh.Sink sink=(a,b,c,d,m,t,l)->fs.add(new Face(a,b,c,d,m,t,l));
        var f=new SealVictoryFrame(12,5,2200,0,SealVictoryFrame.ACTIVE,39189804,14,9,65,-13,30,3,-7,84,26,false);
        var method=SealVictoryMesh.class.getDeclaredMethod("closure",SealSceneMesh.Sink.class,SealVictoryFrame.class,double.class,int.class);
        method.setAccessible(true);method.invoke(null,sink,f,age,2); return fs;
    }
    private static Vec3 normal(Face f){return f.b.subtract(f.a).cross(f.c.subtract(f.a)).normalize();}
    private static boolean surfaceInlay(){
        var fs=new ArrayList<Face>();
        var frame=new SealVictoryFrame(12,5,2200,0,SealVictoryFrame.ACTIVE,39189804,14,9,65,-13,30,3,-7,84,26,false);
        SealVictoryMesh.render((a,b,c,d,m,t,l)->fs.add(new Face(a,b,c,d,m,t,l)),frame,201,(x,z)->65,2);
        var bands=fs.stream().filter(f->f.lit&&(f.color&0xFFFFFF)==0xd0a780).toList();
        return bands.size()==4&&bands.stream().allMatch(b->{
            var bn=normal(b);
            return fs.stream().filter(f->!f.lit&&f.mat==SealSceneMesh.ARMOR).anyMatch(f->{
                var plateNormal=normal(f);
                if(plateNormal.dot(bn)<.999999)return false;
                for(var v:b.vertices()) if(Math.abs(v.subtract(f.a).dot(plateNormal)-.014)>.00001)return false;
                return true;
            });
        });
    }
    public static void main(String[] args)throws Exception{
        Vec3 from=new Vec3(0,20,0),to=new Vec3(6,0,0);
        var fragment=SealArenaRevealMesh.fragment(from,Vec3.ZERO,to,new Vec3(.48,.52,.49),1,347,true);
        test("fragmentStartsInRealSignedCell",SealArenaRevealMesh.fragmentAt(fragment,0).equals(from));
        test("fragmentRespectsSweptWall",SealArenaRevealMesh.clearFlight(fragment,box->true)
            && !SealArenaRevealMesh.clearFlight(fragment,box->!box.intersects(new AABB(1.91,-64,-16,2.02,64,16))));
        test("bronzeBandsSitOnOutwardLitSealFace",surfaceInlay());
        Vec3 across=new Vec3(-Math.sin(SealSceneMesh.apertureAngle(39189804)),0,Math.cos(SealSceneMesh.apertureAngle(39189804)));
        var finalLight=closure(260);
        test("closureUsesSameRoofSlit",!finalLight.isEmpty()&&span(finalLight,new Vec3(3,84,-7),across)<=.73
                &&finalLight.stream().filter(Face::lit).allMatch(f->(f.color>>>24)<=175));
        test("closureKeepsVisibleCoreWhileTheSameLipStitches",finalLight.stream().anyMatch(f->!f.lit&&f.mat==SealSceneMesh.EDGE&&(f.color>>>24)>231));
        test("closureFullQuietBeat",closure(239.9).isEmpty()&&closure(330).isEmpty()&&closure(399).isEmpty());
        if(!misses.isEmpty())throw new AssertionError("ARENA_IV_POSTLUDE_RED "+misses+" glint="+span(finalLight,new Vec3(3,84,-7),across));
        System.out.println("ARENA_IV_POSTLUDE_PASS signed collision, visible shared closure and final quiet");
    }
}
