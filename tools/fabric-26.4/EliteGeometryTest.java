package me.copimine.client;

import java.util.ArrayList;
import java.util.List;

/** Standalone math/contract test; no game, NBT, renderer or display starts. */
public final class EliteGeometryTest {
    private static final String[] LABELS={
        "elite_carrier_drop","elite_hunt_leap","elite_portal_guard","elite_portal_open",
        "elite_portal_pulse","elite_portal_close","elite_obelisk_charge","elite_obelisk_break",
        "elite_obelisk_reflect","elite_fog_shelter","elite_shade_contact","elite_fangs_warn",
        "elite_fangs_hit","elite_spears_warn","elite_spear_launch","elite_spear_impact",
        "elite_step_warn","elite_step_in","elite_step_out"
    };
    private record Face(EliteGeometry.P a,EliteGeometry.P b,EliteGeometry.P c,EliteGeometry.P d,int color){
        List<EliteGeometry.P> points(){return List.of(a,b,c,d);}
    }
    private static List<Face> emit(String label,EliteGeometry.P fields,double progress){
        List<Face> out=new ArrayList<>();
        EliteGeometry.emit(label,fields,progress,0xCE91F8,(a,b,c,d,color)->out.add(new Face(a,b,c,d,color)));
        return out;
    }
    private static EliteGeometry.P fields(String label){
        if(label.equals("elite_fog_shelter"))return new EliteGeometry.P(3.75,0,0);
        if(label.startsWith("elite_portal_"))return new EliteGeometry.P(1,.5,0);
        if(label.startsWith("elite_fangs")||label.equals("elite_spears_warn"))return new EliteGeometry.P(8,0,6);
        if(label.equals("elite_spear_launch"))return new EliteGeometry.P(.85,.25,.85);
        if(label.equals("elite_hunt_leap"))return new EliteGeometry.P(.5,0,.2);
        return EliteGeometry.ZERO;
    }
    private static void want(boolean condition,String name){if(!condition)throw new AssertionError(name);}
    private static List<EliteGeometry.P> vertices(List<Face> faces){
        return faces.stream().flatMap(f->f.points().stream()).toList();
    }
    private static double width(List<EliteGeometry.P> points,java.util.function.ToDoubleFunction<EliteGeometry.P> axis){
        return points.stream().mapToDouble(axis).max().orElseThrow()-points.stream().mapToDouble(axis).min().orElseThrow();
    }
    private static boolean spansVolume(List<EliteGeometry.P> points){
        var a=points.getFirst();
        var e=points.stream().map(v->v.sub(a)).filter(v->v.norm()>.03).findFirst().orElseThrow();
        var n=points.stream().map(v->e.cross(v.sub(a))).filter(v->v.norm()>1e-4).findFirst().orElseThrow().unit();
        return points.stream().anyMatch(v->Math.abs(v.sub(a).x()*n.x()+v.sub(a).y()*n.y()+v.sub(a).z()*n.z())>.012);
    }
    public static void main(String[] args){
        int max=0;
        for(var label:LABELS){
            want(EliteGeometry.supported(label),label+" claimed");
            for(double phase:new double[]{0,.11,.44,.78,.96}){
                var mesh=emit(label,fields(label),phase);
                want(!mesh.isEmpty()&&mesh.size()<=500,label+" bounded facet budget");
                want(mesh.equals(emit(label,fields(label),phase)),label+" deterministic");
                max=Math.max(max,mesh.size());
                for(var face:mesh){
                    var normal=face.b.sub(face.a).cross(face.c.sub(face.a));
                    want(normal.finite()&&normal.norm()>1e-7,label+" nondegenerate face");
                    want((face.color>>>24)>0,label+" visible before expiry");
                    for(var v:face.points())want(v.finite()&&v.norm()<=15,label+" finite bounded coordinates");
                }
                want(spansVolume(vertices(mesh)),label+" genuine 3D geometry");
            }
            want(emit(label,fields(label),1).isEmpty(),label+" expired");
            want(emit(label,fields(label),-.1).isEmpty(),label+" not yet started");
            want(emit(label,new EliteGeometry.P(Double.POSITIVE_INFINITY,0,0),.5).isEmpty(),label+" rejects invalid input");
        }
        want(!EliteGeometry.supported("trial_warning")&&!EliteGeometry.supported("guardian_beam_live")
             &&!EliteGeometry.supported("siege_warning"),"other trial/boss/siege cues untouched");
        var xPortal=vertices(emit("elite_portal_open",new EliteGeometry.P(1,1,0),.4));
        var zPortal=vertices(emit("elite_portal_open",new EliteGeometry.P(0,1,0),.4));
        want(width(xPortal,EliteGeometry.P::x)>6.5&&width(xPortal,EliteGeometry.P::z)>.7&&width(xPortal,EliteGeometry.P::z)<1.9,"X arch fills opening with two depth faces");
        want(Math.abs(width(zPortal,EliteGeometry.P::z)-width(xPortal,EliteGeometry.P::x))<.2,"Z arch follows actual orientation");
        want(width(vertices(emit("elite_portal_close",new EliteGeometry.P(1,1,0),.9)),EliteGeometry.P::y)<
             width(xPortal,EliteGeometry.P::y)*.35,"close contracts during peel");
        var shelter=vertices(emit("elite_fog_shelter",new EliteGeometry.P(3.75,0,0),.4));
        for(int x:new int[]{-1,1})for(int z:new int[]{-1,1}){
            want(shelter.stream().anyMatch(p->Math.abs(p.x()-x*3.75)<.07&&Math.abs(p.z()-z*3.75)<.07&&Math.abs(p.y()-(2.35))<.07),"safe cube has exact upper corner");
            want(shelter.stream().anyMatch(p->Math.abs(p.x()-x*3.75)<.07&&Math.abs(p.z()-z*3.75)<.07&&Math.abs(p.y()+.60)<.07),"safe cube has exact lower corner");
        }
        var bite=vertices(emit("elite_fangs_hit",new EliteGeometry.P(3.72,0,0),.48));
        want(bite.stream().allMatch(p->p.x()>=-.07&&p.x()<=3.77),"fang rails and teeth remain within clipped lane");
        want(bite.stream().anyMatch(p->p.y()>.19),"fang rises from floor to the real contact elevation");
        want(emit("elite_fangs_hit",EliteGeometry.ZERO,.5).isEmpty(),"no fake fangs when the lane is completely blocked");
        want(emit("elite_spears_warn",new EliteGeometry.P(10000,0,0),.5).isEmpty(),"reject malicious/unbounded apparent endpoints");
        System.out.println("EliteGeometryTest PASS effects="+LABELS.length+" maxQuads="+max+
            " finite oriented clipped 3D geometry with live expiry");
    }
}
