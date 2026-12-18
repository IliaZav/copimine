package me.copimine.client;

import java.util.HashMap;
import java.util.HashSet;

import static me.copimine.client.RiftProjectileMesh.*;

public final class RiftProjectileMeshTest {
    private static void check(boolean value,String what){if(!value)throw new AssertionError(what);}
    private static void close(double a,double b,String what){check(Math.abs(a-b)<1e-8,what+": "+a+" != "+b);}
    private static Point p(double x,double y,double z){return new Point(x,y,z);}
    private record Edge(int lo,int hi){}
    private static void checkMesh(Mesh mesh,boolean translucent) {
        var edgeVisits=new HashMap<Edge,Integer>();
        var edgeDirection=new HashMap<Edge,Integer>();
        var found=new HashSet<Integer>();
        double volume6=0;
        double rear=mesh.vertices().stream().mapToDouble(v->v.point().z()).min().orElseThrow();
        int maxAlpha=0;
        for(var v:mesh.vertices()){
            var q=v.point();
            var alpha=v.argb()>>>24;
            maxAlpha=Math.max(maxAlpha,alpha);
            check(q.finite() && Math.abs(q.x())<.39 && Math.abs(q.y())<.39 && Math.abs(q.z())<1.6,"bounded finite volume");
            if(translucent&&q.z()==rear)check(alpha==0,"rear cap vanishes completely, without collapsing geometry");
            if(!translucent)check(alpha==255,"solid hull never transparent");
        }
        check(maxAlpha==(translucent?196:255),"intended opacity");
        check(mesh.faces().size()<=60,"mesh stays frame-budget friendly");
        for(var f:mesh.faces()){
            var ids=new int[]{f.a(),f.b(),f.c(),f.d()};
            check(ids[0]!=ids[1]&&ids[0]!=ids[2]&&ids[0]!=ids[3]&&ids[1]!=ids[2]&&ids[1]!=ids[3]&&ids[2]!=ids[3],"strict quad faces");
            var a=mesh.vertices().get(ids[0]).point();
            var b=mesh.vertices().get(ids[1]).point();
            var c=mesh.vertices().get(ids[2]).point();
            var d=mesh.vertices().get(ids[3]).point();
            var f1=b.sub(a).cross(c.sub(a));
            var f2=c.sub(a).cross(d.sub(a));
            check(f1.lengthSquared()>1e-11 && f2.lengthSquared()>1e-11,"non-degenerate triangles within each quad");
            check(f1.dot(f.normal())>0 && f2.dot(f.normal())>0,"same-facing triangles in each quad");
            check(f.normal().finite(),"finite normal");
            close(f.normal().lengthSquared(),1,"unit normal");
            check(f.tone()>=.65 && f.tone()<=1.00001,"bounded face shading");
            volume6+=a.dot(b.cross(c))+a.dot(c.cross(d));
            for(int i=0;i<4;i++){
                int from=ids[i],to=ids[(i+1)%4];
                found.add(from);
                var edge=new Edge(Math.min(from,to),Math.max(from,to));
                edgeVisits.merge(edge,1,Integer::sum);
                edgeDirection.merge(edge,from<to?1:-1,Integer::sum);
            }
        }
        check(edgeVisits.values().stream().allMatch(n->n==2),"every edge shared by precisely two faces");
        check(edgeDirection.values().stream().allMatch(n->n==0),"outward consistent winding twins");
        check(found.size()==mesh.vertices().size(),"every vertex belongs to the closed surface");
        check(found.size()-edgeVisits.size()+mesh.faces().size()==2,"closed genus zero");
        check(volume6>0,"non-zero signed volume");
    }
    private static void checkBasis(Basis basis,Point heading) {
        check(basis.forward().finite()&&basis.right().finite()&&basis.up().finite(),"finite orthonormal basis axes");
        close(basis.forward().dot(heading.unit()),1,"tracks movement direction");
        close(basis.forward().dot(basis.right()),0,"forward perpendicular to right");
        close(basis.forward().dot(basis.up()),0,"forward perpendicular to up");
        close(basis.right().dot(basis.up()),0,"right perpendicular to up");
        close(basis.right().cross(basis.up()).dot(basis.forward()),1,"right handed");
        close(basis.transform(p(0,0,-1.3)).unit().dot(heading.unit()),-1,"wake extends straight behind heading");
        close(basis.transform(p(0,0,1.3)).unit().dot(heading.unit()),1,"tip extends into flight direction");
    }

    public static void main(String[] args) {
        var hulls=new HashSet<String>();
        int quads=0;
        for(var style:Kind.values()){
            checkMesh(style.hull,false);
            checkMesh(style.trail,true);
            quads+=style.hull.faces().size()+style.trail.faces().size();
            var shape=style.hull.vertices().stream().map(v->v.point().toString()).toList().toString();
            check(hulls.add(shape),"five distinct silhouettes, not just tints");
            for(var ring:style.trail.vertices()){
                var result=light(ring.argb(),.9,1.075);
                check((result>>>24)==(ring.argb()>>>24),"lighting cannot introduce alpha into rear wake");
            }
        }
        check(identify(21,8,p(.47,0,0),null,null,null)==Kind.OBELISK,"outbound obelisk");
        check(identify(21,21,p(.61,0,0),null,null,Kind.OBELISK)==Kind.REFLECTED,"reflection reuses synchronized owner/target");
        check(identify(21,0,p(.61,0,0),null,null,null)==Kind.SPEAR,"Archmage spear");
        check(identify(21,-1,p(.44,0,0),null,null,null)==Kind.FAN,"Guardian fan exact packet speed");
        check(identify(21,-1,p(.55,0,0),null,null,null)==Kind.CHEST,"Guardian chest exact packet speed");
        check(identify(21,-1,p(.3,0,0),null,Kind.CHEST,null)==Kind.CHEST,"early guardian cast fallback");
        check(identify(21,-1,p(.44,0,0),null,Kind.FAN,Kind.CHEST)==Kind.CHEST,"owner's later cast cannot repaint existing shot");
        check(identify(-1,-1,p(.44,0,0),null,Kind.FAN,null)==null,"no wrong style before entity metadata");
        check(identify(21,-1,p(Double.POSITIVE_INFINITY,0,0),p(0,.44,0),null,null)==Kind.FAN,"reject non-finite packet; read actual motion");
        check(identify(21,-1,p(.49,0,0),null,null,null)==null,"ambiguous movement is not mislabelled");
        for(var heading:java.util.List.of(p(1,0,0),p(-1,0,0),p(0,1,0),p(0,-1,0),p(0,0,1),p(0,0,-1),p(.21,.32,-.34))){
            checkBasis(basis(heading,null,null,null),heading);
            checkBasis(basis(p(Double.NaN,0,0),heading,null,null),heading);
        }
        checkBasis(basis(p(0,0,.47),p(.47,0,0),null,null),p(1,0,0));
        checkBasis(basis(p(0,0,.47),p(0,0,.47),p(0,0,-16),null),p(0,0,-1));
        var last=basis(p(0,0,.47),null,null,null);
        check(basis(p(0,0,0),p(888,0,0),null,last)==last,"ignore packet gap/teleport without reversing wake");
        var steep=basis(p(.03,.46,.17),null,null,last);
        var vertical=basis(p(.01,.47,.02),null,null,steep);
        checkBasis(vertical,p(.01,.47,.02));
        check(steep.right().dot(vertical.right())>.95,"no visible roll snap through the pole threshold");
        var reverse=basis(p(-.01,-.47,-.02),null,null,vertical);
        close(reverse.right().dot(vertical.right()),1,"instant reflection preserves rolled facets");
        check(basis(p(Double.NaN,0,0),p(0,0,0),null,null)==null,"do not draw until finite movement exists");
        System.out.println("Rift projectile mesh PASS: "+Kind.values().length+" hulls, "+quads+" closed hull/wake quads; manifold, shape, palette, flight, reflect, zero-alpha rear.");
    }
}
