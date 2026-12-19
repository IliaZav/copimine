package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;

/** Exercises real released and candidate mesh producers; no renderer/window is opened. */
public final class ArenaRiftContract {
    static final long SEED=0x77ddacbL;
    record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int mat,int rgba,boolean light) {
        List<Vec3> vertices(){return List.of(a,b,c,d);}
    }
    private static final List<String> misses=new ArrayList<>();
    private static Class<?> producer;
    private static List<Face> emit(Vec3 origin,double radius,double room,double age,boolean held,int detail)throws Exception {
        return emit(origin,radius,room,age,held,0,0d,detail);
    }
    private static List<Face> emit(Vec3 origin,double radius,double room,double age,boolean held,int integrity,double reactionAge,int detail)throws Exception {
        var f=new ArrayList<Face>();
        SealSceneMesh.Sink sink=(a,b,c,d,m,t,light)->f.add(new Face(a,b,c,d,m,t,light));
        var method=producer.getDeclaredMethod("rupture",SealSceneMesh.Sink.class,long.class,
                double.class,double.class,double.class,double.class,double.class,double.class,
                boolean.class,int.class,double.class,int.class);
        method.setAccessible(true);
        method.invoke(null,sink,SEED,origin.x,origin.z,origin.y,radius,room,age,held,integrity,reactionAge,detail);
        return f;
    }
    private static void check(String name,boolean ok){
        System.out.printf("ARENA_IV_CONTRACT %s=%s%n",name,ok);
        if(!ok)misses.add(name);
    }
    private static double span(List<Face> faces,Vec3 dir){
        double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY;
        for(var face:faces)for(var v:face.vertices()){double p=v.dot(dir);lo=Math.min(lo,p);hi=Math.max(hi,p);}
        return faces.isEmpty()?0:hi-lo;
    }
    private static boolean eq(Vec3 a,Vec3 b){return a.distanceToSqr(b)<1e-14;}
    private static long alpha(List<Face> faces){return faces.stream().filter(Face::light).mapToLong(f->f.rgba>>>24).sum();}
    public static void main(String[] args)throws Exception{
        producer=Class.forName(args[0]);
        double a=SealSceneMesh.apertureAngle(SEED);
        Vec3 along=new Vec3(Math.cos(a),0,Math.sin(a)); Vec3 across=new Vec3(-along.z,0,along.x);
        Vec3 roof=new Vec3(0,84,0);
        var dormant=emit(roof,32,18,0,false,2); var warning=emit(roof,32,18,21,false,2);
        var open=emit(roof,32,18,68,false,2);
        var depth=EntityRenderPipelineVariant.TRANSLUCENT_EMISSIVE.nonOitDepthStencilState();
        check("noStaticFillAtFocusStart",dormant.isEmpty());
        check("focusFissureBeforeOpen",!warning.isEmpty()&&span(warning,across)<.42&&span(warning,along)>4.8);
        check("longNarrowAbyss",span(open.stream().filter(f->f.mat==SealSceneMesh.ABYSS).toList(),along)>12
                &&span(open.stream().filter(f->f.mat==SealSceneMesh.ABYSS).toList(),across)<=1.53);
        check("actualDepthTestBehindOpaqueWorld",depth.depthTest()==CompareOp.GREATER_THAN_OR_EQUAL&&
                com.mojang.renderpearl.api.pipeline.DepthStencilState.DEFAULT.depthTest()==depth.depthTest());
        check("opaqueMouthWithRestrainedLight",open.stream().anyMatch(f->!f.light&&f.mat==SealSceneMesh.ABYSS)
                &&open.stream().filter(Face::light).allMatch(f->(f.rgba>>>24)<=190));
        check("noDetachedPortalUnderCeiling",open.stream().flatMap(f->f.vertices().stream()).allMatch(v->v.y<=84.003&&v.y>=83.12));
        var low=emit(roof,32,18,76,true,0);var high=emit(roof,32,18,76,true,2);
        check("conservativeLod",low.size()>=36&&low.size()<=165&&high.size()>low.size()&&high.size()<=345);
        check("finiteThinWorldGeometry",high.stream().allMatch(f->f.mat>=0&&f.mat<8&&
                f.vertices().stream().allMatch(v->Double.isFinite(v.x+v.y+v.z))&&
                f.b.subtract(f.a).cross(f.c.subtract(f.a)).lengthSqr()>1e-12));
        Vec3 shift=new Vec3(8192,0,-4096);var shifted=emit(roof.add(shift),32,18,76,true,2);
        check("translationDoesNotChangeComposition",shifted.size()==high.size()&&
            eq(high.getFirst().a.add(shift),shifted.getFirst().a)&&eq(high.getLast().d.add(shift),shifted.getLast().d));
        check("absoluteNoNaNOrLowRoof",emit(roof,32,18,Double.NaN,false,2).isEmpty()&&emit(roof,32,2.4,68,false,2).isEmpty());
        var compact=emit(roof,6.0,12,76,true,2);
        check("minimumLegalArenaStaysInsideLocalCeilingEnvelope",!compact.isEmpty()&&
                compact.stream().flatMap(f->f.vertices().stream()).allMatch(v->v.subtract(roof).horizontalDistanceSqr()<=36));
        var heldQuiet=emit(roof,32,18,240,true,0,5,2);
        var heldPulse=emit(roof,32,18,240,true,1,5,2);
        var heldSettles=emit(roof,32,18,240,true,1,55,2);
        check("signedDamageReactedThenSettledWithoutMovingGeometry",alpha(heldPulse)>alpha(heldQuiet)&&
                alpha(heldSettles)<alpha(heldPulse)&&heldQuiet.size()==heldPulse.size()&&
                eq(heldQuiet.getLast().d,heldPulse.getLast().d));
        check("narrowLaminateReflectsWithoutNeon",high.stream().filter(f->f.light&&f.mat==SealSceneMesh.CUT).count()>=8
                &&high.stream().filter(f->f.light).allMatch(f->(f.rgba>>>24)<=190));
        check("commonTimeline272And400",me.copimine.fabric.SealSceneTimeline.TICKS==272&&me.copimine.fabric.SealVictoryTimeline.TICKS==400);
        if(!misses.isEmpty())throw new AssertionError("ARENA_IV_RED "+misses+" fullFaces="+open.size()+" abyssWidth="+span(open.stream().filter(f->f.mat==SealSceneMesh.ABYSS).toList(),across));
        System.out.println("ARENA_IV_RIFT_CONTRACT_PASS low="+low.size()+" high="+high.size());
    }
}
