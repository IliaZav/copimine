package me.copimine.client;
import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.SealTentacleStrikeFrame;
import me.copimine.fabric.SealTentacleStrikePose;
import net.minecraft.world.phys.Vec3;

public final class ArtistRigContract {
    static void need(boolean b,String m){if(!b)throw new AssertionError(m);}
    static LastSealLimbMesh.Input input(int role, double bend, Vec3 grip){
        return new LastSealLimbMesh.Input(role,1,bend,5,4,6,grip,20,900);
    }
    static SealTentacleStrikeFrame frame(long id,long start){
        return new SealTentacleStrikeFrame(1,id,start,1,SealTentacleStrikeFrame.START,"minecraft:overworld",10,70,-3,.41,16.75);
    }
    public static void main(String[] args) {
        need(KaguneArtistClips.count()==12&&SealSceneKaguneMesh.faces().size()==56,"not the artist pack");
        double a=1e-4;var k=KaguneArtistClips.motion("idle","3layer",.5).rotation();
        need(KaguneArtistClips.motion("idle","3layer",.5+a).rotation().distanceTo(k)/a<.05,"idle jerk at authored apex");
        need(KaguneArtistClips.motion("idle","3layer",.5-a).rotation().distanceTo(k)/a<.05,"idle jerk before apex");
        for(int role=20;role<=23;role++){
            var source=input(role,.79,new Vec3(3.2,2.38,1.96));
            var rig=ArtistTentacleRig.ordinary(source,3,36,9);
            need(rig.bones().size()==8&&rig.bones().getFirst().p().equals(Vec3.ZERO),"missing anchored bone chain");
            need(rig.socket().equals(LastSealLimbMesh.endpoint(source))&&rig.bones().getLast().p().equals(rig.socket()),"native contact moved");
            var first=rig.bones().getFirst();
            Vec3 t=rig.bones().get(1).p().subtract(first.p()).normalize();
            need(first.n().cross(t).dot(first.side())>.89,"artist arm transformed into its mirror; backface culling would show its interior");
            var uv=new ArrayList<List<Float>>();
            ArtistTentacleRig.emit(rig,false,(v,w,x,y)->uv.add(List.of(v.u(),v.v(),w.u(),w.v(),x.u(),x.v(),y.u(),y.v())));
            need(uv.size()==56,"far LOD lost original mesh");
            for(int i=0;i<56;i++){
                var sg=SealSceneKaguneMesh.faces().get(i).vertices();
                for(int j=0;j<4;j++)need(uv.get(i).get(j*2)==sg.get(j).u()&&uv.get(i).get(j*2+1)==sg.get(j).v(),"author face UV rotated or rescaled");
            }
        }
        need(ArtistTentacleRig.bodyClip(21,3,40,5,1,.92).name().equals("hold"),"hold not bound to native state");
        need(ArtistTentacleRig.bodyClip(21,0,20,20,1,0).name().equals("telegraph_grab"),"grip warning is late");
        need(ArtistTentacleRig.bodyClip(21,1,0,0,1,.92).name().equals("grab_success"),"grip displays a tell after native contact");
        need(ArtistTentacleRig.bodyClip(21,4,0,0,1,.92).progress()>=.60,"visual release trails native release");
        need(ArtistTentacleRig.bodyClip(21,4,50,5,1,.92).name().equals("trow"),"throw not bound to native state");
        int max=0;
        var f=frame(5,100);
        for(double age:new double[]{0,17,28,30.5,35.9,36,47,53}){
            var fk=SealTentacleStrikePose.sample(f,age);
            var rig=ArtistTentacleRig.giant(f,age);
            need(rig.bones().size()==SealTentacleStrikePose.JOINTS,"giant isn't the server chain");
            for(int i=0;i<fk.size();i++){
                var joint=fk.get(i);var bone=rig.bones().get(i);
                need(bone.p().equals(new Vec3(joint.x(),joint.y(),joint.z()))&&bone.radius()==joint.radius(),"retarget changes the giant hull");
            }
            var vertices=new ArrayList<Vec3>();
            ArtistTentacleRig.emit(rig,true,(p,q,r,s)->vertices.addAll(List.of(p.p(),q.p(),r.p(),s.p())));
            max=Math.max(max,vertices.size()/4);
            need(vertices.size()>=224&&vertices.size()<=1000,"unsafe giant face budget");
            for(var p:vertices){
                var box=new SealTentacleStrikePose.Box(p.x,p.y,p.z,p.x,p.y,p.z);boolean inside=false;
                for(int i=1;i<fk.size();i++)inside|=SealTentacleStrikePose.touches(fk.get(i-1),fk.get(i),box,1e-7);
                need(inside,"art escaped the server collision hull");
            }
        }
        var lease=new SealTentacleStrikeClient.Lease();
        lease.accept(f,101);lease.accept(frame(5,109),110);
        need(lease.current(126).startTick()==100,"duplicate START retimed the visual");
        lease.accept(frame(4,100).clear(),126);need(lease.current(126)!=null,"wrong CLEAR cancelled active strike");
        lease.accept(f.clear(),128);lease.accept(f,128);need(lease.current(128)==null,"CLEAR allowed stale replay");
        lease.accept(frame(6,130).clear(),131);lease.accept(frame(6,130),131);
        need(lease.current(131)==null,"CLEAR-before-START allowed replay");
        lease.accept(frame(7,130),131);
        need(lease.current(183.9)!=null&&lease.current(184)==null,"wrong expiry");
        var ground=SealTentacleStrikePose.grounded(f);
        var outline=SealTentacleStrikeClient.warningOutline(ground,70);
        need(outline.stream().filter(m->m.joint()==0).count()>8&&outline.stream().filter(m->m.joint()==ground.size()-1).count()>8,
             "unsafe invisible warning endcap");
        for(var mark:outline){
            var joint=ground.get(mark.joint());
            need(Math.abs(Math.hypot(joint.x()-mark.p().x,joint.z()-mark.p().z)-joint.radius())<1.e-10,
                 "floor outline does not cover the full signed hit radius");
        }
        System.out.println("ARTIST_RIG_PASS faces=56 bones=8 giantJoints=12 giantFaces="+max+" exactUV=true socket=true sweptHull=true idempotent=true");
    }
}
