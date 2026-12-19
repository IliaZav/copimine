package me.copimine.client;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
public final class DirectorVisualContract {
    record Face(List<Vec3> v, int mat, int color, boolean glow) {}
    static SealArenaRevealMesh.Sink take(ArrayList<Face> out){return (a,b,c,d,m,t,g)->out.add(new Face(List.of(a,b,c,d),m,t,g));}
    static void need(boolean b,String label){if(!b)throw new AssertionError(label);}
    public static void main(String[] args){
        var from=new Vec3(9,88,-12);
        var piece=SealArenaRevealMesh.fragment(from,new Vec3(0,70,0),new Vec3(14,72,-15),new Vec3(1,.5,.5),1,23,true);
        var faces=new ArrayList<Face>();
        SealArenaRevealMesh.fragment(take(faces),piece,9,2);
        need(faces.stream().filter(f->!f.glow).count()==12,"one unbroken cuboid: need two plates from the same signed hull");
        need(faces.size()<=16,"fragment exceeds face budget");
        var detail=List.copyOf(faces);
        faces.clear();
        SealArenaRevealMesh.fragment(take(faces),piece,9,0);
        need(faces.size()==6,"far client must retain simple mesh");
        var corners=faces.stream().flatMap(f->f.v.stream()).distinct().toList();
        var center=corners.stream().reduce(Vec3.ZERO,Vec3::add).scale(1.0/corners.size());
        for(var f:faces){
            Vec3 a=f.v.get(0);
            Vec3 n=f.v.get(1).subtract(a).cross(f.v.get(2).subtract(a)).normalize();
            if(n.dot(center.subtract(a))>0)n=n.scale(-1);
            for(var high:detail)if(!high.glow)for(var v:high.v)
                need(n.dot(v.subtract(a))<=1e-8,"split geometry left the original collision-checked slab");
        }
        faces.clear();
        SealArenaRevealMesh.fragment(take(faces),piece,60,2);
        need(faces.isEmpty(),"fragment survived cleanup");
        var ceiling=new ArrayList<Face>(); Vec3 roof=new Vec3(4,92,8);
        SealCeilingRift.rupture((a,b,c,d,m,t,g)->ceiling.add(new Face(List.of(a,b,c,d),m,t,g)),1924,
            roof.x,roof.z,roof.y,30,22,78,false,8,100,2);
        double reach=ceiling.stream().flatMap(f->f.v.stream()).mapToDouble(p->Math.sqrt(p.subtract(roof).horizontalDistanceSqr())).max().orElse(0);
        need(reach>=17&&reach<22,"ceiling reach outside newly intended narrow, readable arena scale: "+reach);
        need(ceiling.stream().allMatch(f->f.v.stream().allMatch(p->p.y<roof.y&&p.y>roof.y-1)),"slit crossed ceiling or hung too far");
        need(ceiling.size()<530,"ceiling triage budget exceeded");
        ceiling.clear();
        Vec3 high=new Vec3(4,112,8);
        SealCeilingRift.rupture((a,b,c,d,m,t,g)->ceiling.add(new Face(List.of(a,b,c,d),m,t,g)),1924,
            high.x,high.z,high.y,34,41,78,false,8,100,2);
        double highReach=ceiling.stream().flatMap(f->f.v.stream()).mapToDouble(p->Math.sqrt(p.subtract(high).horizontalDistanceSqr())).max().orElse(0);
        need(highReach>=20&&highReach<=22.1,"Y112 roof/R34 tear has invalid length");
        need(ceiling.stream().allMatch(f->f.v.stream().allMatch(p->p.y<112&&p.y>111)),"Y112 mesh must stay directly below the roof");
        var ruins=new ArrayList<Face>();
        SealArenaRevealMesh.ruin(take(ruins),new SealArenaRevealMesh.Ruin(new Vec3(0,70,0),.64,3,111),1,2);
        need(ruins.stream().filter(f->!f.glow && f.mat==SealArenaRevealMesh.METAL)
            .anyMatch(f-> (f.color&0x00ffffff)==0x00edb37e),"the signed inlay needs a distinct warm copper course");
        need(ruins.stream().filter(f->f.glow && f.mat==SealArenaRevealMesh.STONE)
            .anyMatch(f->f.v.stream().allMatch(v->v.y>72)&&(f.color>>>24)>=112),"upper ghost courses too faint");
        need(ruins.stream().filter(f->!f.glow).flatMap(f->f.v.stream())
            .allMatch(p->p.y<70.147&&p.horizontalDistanceSqr()<.249),"visible inlay left the signed floor cell");
        var distant=new ArrayList<Face>();
        SealArenaRevealMesh.ruin(take(distant),new SealArenaRevealMesh.Ruin(new Vec3(0,70,0),.64,3,111),1,0);
        need(distant.size()<ruins.size()&&ruins.size()<=100,"inlay LOD or local decoration budget invalid");
        System.out.println("DIRECTOR_VISUAL_GREEN split=12 far=6 cleaned=true ceiling="+reach+" highRoof="+highReach+" ceilingFaces="+ceiling.size());
    }
}
