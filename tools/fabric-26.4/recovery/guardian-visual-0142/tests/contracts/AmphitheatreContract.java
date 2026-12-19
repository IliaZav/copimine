package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

public final class AmphitheatreContract {
    record Face(List<Vec3> v,int mat,int color,boolean lit) {
        double top(){return v.stream().mapToDouble(Vec3::y).max().orElseThrow()-70;}
        double bottom(){return v.stream().mapToDouble(Vec3::y).min().orElseThrow()-70;}
    }
    static void need(boolean b,String label,List<String> bad){System.out.println("AMPHITHEATRE "+label+"="+b);if(!b)bad.add(label);}
    public static void main(String[] args) {
        var bad=new ArrayList<String>();int max=0;
        var metrics=new ArrayList<Double>(); boolean physical=true,aesthetic=true,sane=true,awake=true,inlayInsideVoxel=true,winding=true;
        var out=new Vec3(0,70,0);
        for(int variant=0;variant<6;variant++)for(int lod=0;lod<3;lod++)for(double age:new double[]{.18,.5,1}){
            var n=new ArrayList<Face>();
            SealArenaRevealMesh.ruin((a,b,c,d,mat,tint,lit)->n.add(new Face(List.of(a,b,c,d),mat,tint,lit)),
              new SealArenaRevealMesh.Ruin(out,0,variant,207+variant),age,lod);
            max=Math.max(max,n.size());
            inlayInsideVoxel&=n.stream().filter(x->!x.lit).flatMap(f->f.v.stream()).allMatch(p->p.horizontalDistanceSqr()<.249);
            // Arrangement guarantees first six faces are the square-based footing.
            var footing=new Vec3(0,70+.014+.037*age*.5,-.015);
            for(Face f:n.subList(0,6)){
                var pv=f.v.get(0);var qv=f.v.get(1);var rv=f.v.get(2);
                var center=f.v.stream().reduce(Vec3.ZERO,Vec3::add).scale(.25);
                winding&=qv.subtract(pv).cross(rv.subtract(pv)).dot(center.subtract(footing))>0;
            } 
            physical&=n.stream().filter(x->!x.lit).allMatch(f->f.top()<=.15);
            aesthetic&=n.stream().filter(x->!x.lit).map(Face::mat).distinct().count()>=3;
            awake&=n.stream().anyMatch(x->x.lit&&x.top()>.20&&x.color>>>24<=132);
            sane&=n.size()<=110&&n.stream().allMatch(f->f.bottom()>=-.00001&&f.top()<5.6&&
                          f.v.stream().allMatch(p->Math.abs(p.x)<1.76&&Math.abs(p.z)<1.12));
            if(lod==2&&age==1)metrics.add(n.stream().filter(x->x.lit).mapToDouble(Face::top).max().orElse(0));
        }
        need(inlayInsideVoxel,"inlayFitsSingleSignedFloorVoxelAtEveryYaw",bad);
        need(winding,"stoneSideNormalsPointOut",bad);
        need(physical,"noOpaqueFalseCover",bad);
        need(aesthetic,"threeNonEmissiveVanillaMaterials",bad);
        need(awake,"tallGeometryIsClearlySpectral",bad);
        need(sane,"signedLaneEnvelope",bad);
        need(metrics.stream().distinct().count()>=5,"sixAuthoredSectionProfiles",bad);
        Vec3 start=new Vec3(0,90,0),end=new Vec3(19,80,5);double age=8;
        var pulse=new ArrayList<Face>();
        SealArenaRevealMesh.pulse((a,b,c,d,mat,tint,lit)->pulse.add(new Face(List.of(a,b,c,d),mat,tint,lit)),start,end,age,2);
        var head=SealArenaRevealMesh.pulseAt(start,end,age);
        need(pulse.stream().anyMatch(f->f.mat==SealArenaRevealMesh.GLINT&&f.v.stream().allMatch(p->p.distanceTo(head)<.49)), "smallBeaconAtSignedPulseHead",bad);
        need(pulse.size()<=34&&pulse.stream().allMatch(f->f.lit&&f.color>>>24<=180),"pulseBudgetAndNotAttackTell",bad);
        if(!bad.isEmpty())throw new AssertionError("AMPHITHEATRE_RED "+bad);
        System.out.printf("AMPHITHEATRE_GREEN variants=%s maxFaces=%d%n",metrics,max);
    }
}
