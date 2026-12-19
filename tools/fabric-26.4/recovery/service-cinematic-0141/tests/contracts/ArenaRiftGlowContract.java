package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Does not mistake faint alpha quads for a bright depth-tested core. GPU A/B supplements this test. */
public final class ArenaRiftGlowContract {
    private record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int mat,int color,boolean lit){
        List<Vec3> vertices(){return List.of(a,b,c,d);}
        boolean tier(){return !lit && (color>>>24)>231 && (color>>>16&255)>210;}
    }
    private static double width(List<Face> fs,Vec3 axis){
        var d=fs.stream().flatMap(f->f.vertices().stream()).mapToDouble(v->v.dot(axis)).summaryStatistics();
        return d.getCount()==0?0:d.getMax()-d.getMin();
    }
    private static List<Face> trace(double age,int detail){
        var faces=new ArrayList<Face>();
        SealCeilingRift.rupture((a,b,c,d,m,col,lit)->faces.add(new Face(a,b,c,d,m,col,lit)),
                0x77ddacbL,0,0,84,29,15,age,false,0,0,detail);
        return faces;
    }
    private static void must(boolean yes,String name,List<String> misses){System.out.println("ARENA_IV_GLOW "+name+"="+yes);if(!yes)misses.add(name);}
    public static void main(String[] args){
        var out=trace(72,2); var warning=trace(21,2);
        var edge=out.stream().filter(f->f.tier()&&f.mat==SealSceneMesh.EDGE).toList();
        var stars=out.stream().filter(f->f.tier()&&f.mat==SealSceneMesh.STAR).toList();
        var misses=new ArrayList<String>();
        must(edge.size()>=26 && edge.size()<=95,"subtleBrokenOpaqueCoreNotOnlyAlpha",misses);
        must(warning.stream().filter(f->f.tier()&&f.mat==SealSceneMesh.EDGE).count()>=8,"earlyVisibleSeamBeforeRupture",misses);
        must(stars.size()>=10 && width(stars,new Vec3(0,1,0))>.12,"depthOnRareStarFacets",misses);
        must(width(edge,new Vec3(0,1,0))>.14&&width(edge,new Vec3(0,1,0))<.70,"verticalRiftNotStraightPaintedLine",misses);
        must(out.stream().filter(Face::lit).allMatch(f->(f.color>>>24)<=190),"veilRemainsRestrained",misses);
        if(!misses.isEmpty())throw new AssertionError("ARENA_IV_GLOW_RED "+misses+" core="+edge.size()+" stars="+stars.size());
        System.out.println("ARENA_IV_GLOW_CONTRACT_PASS core="+edge.size()+" stars="+stars.size()+" outlineDepth="+width(edge,new Vec3(0,1,0)));
    }
}
