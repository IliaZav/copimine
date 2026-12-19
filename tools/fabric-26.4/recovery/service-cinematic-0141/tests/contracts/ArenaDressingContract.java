package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import me.copimine.fabric.SealVictoryFrame;

public final class ArenaDressingContract {
    record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int mat,int color,boolean lit){
        List<Vec3> vertices(){return List.of(a,b,c,d);}
    }
    private static final List<String> misses=new ArrayList<>();
    private static void test(String name,boolean pass){System.out.println("ARENA_IV_DRESSING "+name+"="+pass);if(!pass)misses.add(name);}
    private static double minY(List<Face> fs){return fs.stream().flatMap(f->f.vertices().stream()).mapToDouble(Vec3::y).min().orElseThrow();}
    private static double maxY(List<Face> fs){return fs.stream().flatMap(f->f.vertices().stream()).mapToDouble(Vec3::y).max().orElseThrow();}
    private static double span(List<Face> fs,Vec3 relativeTo,Vec3 axis){return fs.stream().flatMap(f->f.vertices().stream()).mapToDouble(x->Math.abs(x.subtract(relativeTo).dot(axis))).max().orElse(0);}
    private static List<Face> ruin(int style,int detail,double phase){
        var fs=new ArrayList<Face>();
        SealArenaRevealMesh.ruin((a,b,c,d,m,t,l)->fs.add(new Face(a,b,c,d,m,t,l)),
            new SealArenaRevealMesh.Ruin(new Vec3(0,65,0),.9,style,211+style),phase,detail);
        return fs;
    }
    private static List<Face> closure(double age)throws Exception{
        var fs=new ArrayList<Face>();
        SealSceneMesh.Sink sink=(a,b,c,d,m,t,l)->fs.add(new Face(a,b,c,d,m,t,l));
        var f=new SealVictoryFrame(12,5,2200,0,SealVictoryFrame.ACTIVE,39189804,14,9,65,-13,30,3,-7,84,26,false);
        var method=SealVictoryMesh.class.getDeclaredMethod("closure",SealSceneMesh.Sink.class,SealVictoryFrame.class,double.class,int.class);
        method.setAccessible(true);method.invoke(null,sink,f,age,2); return fs;
    }
    private static boolean groundedMasonry(List<Face> faces){
        var stones=new ArrayList<AABB>();
        for(int i=0;i<faces.size();i+=6){
            // Every tapered slab emits exactly six quads, in authored order.
            var vs=faces.subList(i,i+6).stream().flatMap(f->f.vertices().stream()).toList();
            AABB b=new AABB(vs.getFirst(),vs.getFirst());
            for(var p:vs)b=b.minmax(new AABB(p,p));stones.add(b);
        }
        var supported=new boolean[stones.size()];int reach=0;
        for(int i=0;i<stones.size();i++)if(stones.get(i).minY<=65.052){supported[i]=true;reach++;}
        boolean changed=true;
        while(changed){
            changed=false;
            for(int i=0;i<stones.size();i++)if(!supported[i])for(int j=0;j<stones.size();j++)if(supported[j]&&
                stones.get(i).inflate(.024).intersects(stones.get(j))){supported[i]=true;reach++;changed=true;break;}
        }
        return reach==stones.size();
    }
    public static void main(String[] args)throws Exception{
        boolean floorBand=true,bounded=true,staticMatte=true;
        for(int style=0;style<6;style++)for(int detail=0;detail<=2;detail++)for(double phase:new double[]{.18,.5,1}){
            var faces=ruin(style,detail,phase);
            floorBand &= minY(faces)>=65-.015;
            bounded &= maxY(faces)<=70.89 && faces.size()<=110 &&
                faces.stream().flatMap(f->f.vertices().stream()).allMatch(p->p.horizontalDistanceSqr()<5.15);
            staticMatte &= faces.stream().noneMatch(Face::lit);
        }
        test("plinthDoesNotBleedThroughFloor",floorBand);
        test("distinctArenaSilhouettes",maxY(ruin(0,2,1))>69.3 && maxY(ruin(2,2,1))<67.0);
        test("boundedSignedOutskirts",bounded&&staticMatte);
        var unsupported=new ArrayList<Integer>();
        for(int i=0;i<6;i++)if(!groundedMasonry(ruin(i,2,1)))unsupported.add(i);
        test("capsRemainJoinedToSupports",unsupported.isEmpty());
        if(!unsupported.isEmpty())System.out.println("UNSUPPORTED_MASONRY_STYLES "+unsupported);
        var pulse=new ArrayList<Face>();
        SealArenaRevealMesh.pulse((a,b,c,d,m,t,l)->pulse.add(new Face(a,b,c,d,m,t,l)),new Vec3(0,84,0),new Vec3(19,70,0),8,2);
        test("narrowDimPulseNotHazard",!pulse.isEmpty()&&pulse.size()<=28&&pulse.stream().allMatch(f->(f.color>>>24)<=158));
        Vec3 across=new Vec3(-Math.sin(SealSceneMesh.apertureAngle(39189804)),0,Math.cos(SealSceneMesh.apertureAngle(39189804)));
        var finalLight=closure(260);
        test("closureUsesSameRoofSlit",!finalLight.isEmpty()&&span(finalLight,new Vec3(3,84,-7),across)<=.73
                &&finalLight.stream().filter(Face::lit).allMatch(f->(f.color>>>24)<=175));
        test("closureKeepsVisibleCoreWhileTheSameLipStitches",finalLight.stream().anyMatch(f->!f.lit&&f.mat==SealSceneMesh.EDGE&&(f.color>>>24)>231));
        test("closureFullQuietBeat",closure(239.9).isEmpty()&&closure(330).isEmpty()&&closure(399).isEmpty());
        if(!misses.isEmpty())throw new AssertionError("ARENA_IV_DRESSING_RED "+misses+" floor="+minY(ruin(0,2,1))+" glint="+span(finalLight,new Vec3(3,84,-7),across));
        System.out.println("ARENA_IV_DRESSING_PASS 6 silhouettes, above-floor plinth, dim signed pulse, shared close profile");
    }
}
