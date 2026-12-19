package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.SealTentacleStrikeFrame;
import me.copimine.fabric.SealTentacleStrikePose;
import me.copimine.fabric.SealBodySweepPose;
import net.minecraft.world.phys.Vec3;

/** Continuous artist skin on one ordered, rotation-minimizing backbone. */
final class ArtistTentacleRig {
    static final int BONES=8;
    private static final Vec3 UP=new Vec3(0,1,0), EAST=new Vec3(1,0,0), SOUTH=new Vec3(0,0,1);
    private static final String[] ART={"1layer","1layer2","2layer","2layer2","3layer","3layer2"};
    private static final List<SealSceneKaguneMesh.Face> MODEL=SealSceneKaguneMesh.faces();
    private static final double BOTTOM=MODEL.stream().flatMap(f->f.vertices().stream()).mapToDouble(v->v.source().y).min().orElse(0);
    private static final double TOP=MODEL.stream().flatMap(f->f.vertices().stream()).mapToDouble(v->v.source().y).max().orElse(1);
    record Clip(String name,double progress) {}
    record Bone(Vec3 p, Vec3 n, Vec3 side, double radius, double twist) {}
    record Rig(List<Bone> bones,Vec3 socket,double width,double floor,double reach,boolean giant) {}
    record Corner(Vec3 p,float u,float v) {}
    @FunctionalInterface interface Sink { void quad(Corner a,Corner b,Corner c,Corner d); }

    static Clip bodyClip(int role,int stage,double age,double stageAge,double growth,double bend) {
        if(role==21){
            return switch(stage){
                // Stage 1 is installed by the server only after the actual contact.
                case 1->new Clip("grab_success",sat(stageAge/32));
                case 2,5->new Clip("grab_miss",sat(stageAge/16));
                case 3->new Clip("hold",.42*(1-Math.cos(2*Math.PI*stageAge/24)));
                // Stage 4 is first sent AFTER the actual release; play its follow-through.
                case 4->stageAge<7?new Clip("trow",.64+.36*sat(stageAge/7)):new Clip("retract",sat((stageAge-7)/19));
                default->growth<.97?new Clip("emerge",growth):new Clip("telegraph_grab",sat((age-10)/20));
            };
        }
        if(role==20){
            if(age>89)return new Clip("retract",sat((age-89)/20));
            if(growth<.97)return new Clip("emerge",growth);
            if(age<me.copimine.fabric.GuardianArc.WARNING)return new Clip("telegraph_grab",sat(age/me.copimine.fabric.GuardianArc.WARNING));
            return new Clip("trow",bend);
        }
        if(age>40)return new Clip("retract",sat((age-40)/18));
        if(age<20)return new Clip("emerge",growth);
        if(age<29)return new Clip("telegraph_grab",sat((age-20)/9));
        if(age<37)return new Clip(role==22?"spawn_under_player":"grab_success",sat((age-29)/7));
        return new Clip("idle",loop(age,80));
    }

    static Rig ordinary(LastSealLimbMesh.Input input,int stage,double age,double stageAge) {
        if(!LastSealLimbMesh.phaseIV(input.role())||input.growth()<=.001)return null;
        Vec3 end=LastSealLimbMesh.endpoint(input);
        if(!finite(end)||end.lengthSqr()<1.e-7)return null;
        double g=sat(input.growth()),b=sat(input.bend());
        Clip clip=bodyClip(input.role(),stage,age,stageAge,g,b);
        Vec3 forward=new Vec3(input.dx(),0,input.dz());
        if(end.horizontalDistanceSqr()>.001)forward=new Vec3(end.x,0,end.z);
        if(forward.lengthSqr()<1.e-7)forward=EAST;
        forward=forward.normalize();
        Vec3 ix=new Vec3(-forward.z,0,forward.x);
        var points=new ArrayList<Vec3>();
        var radii=new ArrayList<Double>();
        var twists=new ArrayList<Double>();
        for(int i=0;i<BONES;i++){
            double t=i/(double)(BONES-1), inside=Math.sin(Math.PI*t);
            var motion=at(clip,t);
            double forwardLobe=0;
            double offset=inside*g*(input.role()==20?1-b*.93:1);
            double zLead=t;
            if(input.role()==21) zLead=t*t*(2.45-1.45*t);
            if(input.role()==20) forwardLobe=(1-b)*.19;
            double x=end.x*zLead,z=end.z*zLead,y=end.y*t;
            if(input.role()==20)y+=offset*.40;
            if(input.role()==21)y+=offset*.23;
            double pitch=Math.toRadians(motion.rotation().x), roll=Math.toRadians(motion.rotation().z);
            Vec3 delta=ix.scale(offset*(.28*Math.sin(roll)+.14*motion.shift().x))
                .add(forward.scale(offset*(forwardLobe-.31*Math.sin(pitch)+.12*motion.shift().z)))
                .add(0,offset*.10*motion.shift().y,0);
            points.add(i==0?Vec3.ZERO:i==BONES-1?end:new Vec3(x,Math.max(0,y),z).add(delta));
            twists.add(Math.clamp(Math.toRadians(motion.rotation().y+motion.rotation().z*.45),-.74,.74));
            double base=switch(input.role()){case 21->.70;case 23->.98;default->1.12;};
            radii.add((base*(1-.58*t)+.06)*(.53+.47*Math.sqrt(g)));
        }
        double reach=input.role()==20?Math.max(.12,Math.hypot(input.dx(),input.dz())):Double.POSITIVE_INFINITY;
        return compile(points,radii,twists,ix,end,(.57+.22*Math.sqrt(g))*(input.role()==21?.84:1),0,reach,false);
    }

    static Rig giant(SealTentacleStrikeFrame f,double age) {
        var path=SealTentacleStrikePose.sample(f,age);
        Clip clip=age<SealTentacleStrikePose.WARN?
            new Clip("telegraph_grab",sat(age/SealTentacleStrikePose.WARN)):
            age<SealTentacleStrikePose.WARN+SealTentacleStrikePose.DROP?
              new Clip("trow",sat((age-SealTentacleStrikePose.WARN)/SealTentacleStrikePose.DROP)):
              new Clip("retract",sat((age-SealTentacleStrikePose.WARN-SealTentacleStrikePose.DROP)/SealTentacleStrikePose.RECOVER));
        var points=new ArrayList<Vec3>();var radii=new ArrayList<Double>();var twists=new ArrayList<Double>();
        for(int i=0;i<path.size();i++){
            var j=path.get(i);points.add(new Vec3(j.x(),j.y(),j.z()));radii.add(j.radius());
            var move=at(clip,i/(double)(path.size()-1));
            twists.add(Math.clamp(Math.toRadians(move.rotation().y+move.rotation().z*.35),-.66,.66));
        }
        double width=.83*(1-.37*smooth((age-(SealTentacleStrikePose.LIFE-9))/9));
        return compile(points,radii,twists,new Vec3(-Math.sin(f.yaw()),0,Math.cos(f.yaw())),
                points.getLast(),width,f.y(),Double.POSITIVE_INFINITY,true);
    }

    /** World-space authored skin over the shared short body-attack rails. */
    static Rig bodySweep(List<SealTentacleStrikePose.Joint> rails,double heading,int side,double age) {
        Clip clip=age<0?new Clip("idle",loop(-age,80)):
            age<SealBodySweepPose.WINDUP?new Clip("telegraph_grab",sat(age/SealBodySweepPose.WINDUP)):
            age<SealBodySweepPose.WINDUP+SealBodySweepPose.SWING?new Clip("trow",sat((age-SealBodySweepPose.WINDUP)/SealBodySweepPose.SWING)):
            new Clip("retract",sat((age-SealBodySweepPose.WINDUP-SealBodySweepPose.SWING)/SealBodySweepPose.RECOVER));
        var points=new ArrayList<Vec3>(rails.size());var radius=new ArrayList<Double>(rails.size());var twist=new ArrayList<Double>(rails.size());
        for(int i=0;i<rails.size();i++){
            var joint=rails.get(i);points.add(new Vec3(joint.x(),joint.y(),joint.z()));radius.add(joint.radius());
            var motion=at(clip,i/(double)(rails.size()-1));
            twist.add(Math.clamp(Math.toRadians(side*(motion.rotation().y+motion.rotation().z*.45)),-.60,.60));
        }
        return compile(points,radius,twist,new Vec3(-Math.sin(heading)*side,0,Math.cos(heading)*side),
            points.getLast(),.87,points.getFirst().y,Double.POSITIVE_INFINITY,true);
    }

    private static Rig compile(List<Vec3> points,List<Double> radii,List<Double> twists,Vec3 seed,
                               Vec3 socket,double width,double floor,double reach,boolean giant) {
        var bones=new ArrayList<Bone>(points.size());Vec3 normal=seed;
        for(int i=0;i<points.size();i++){
            Vec3 t=points.get(Math.min(points.size()-1,i+1)).subtract(points.get(Math.max(0,i-1))).normalize();
            if(t.lengthSqr()<.9)t=UP;
            normal=normal.subtract(t.scale(normal.dot(t))).normalize();
            if(normal.lengthSqr()<.9)normal=t.cross(Math.abs(t.y)>.8?SOUTH:UP).normalize();
            bones.add(new Bone(points.get(i),normal,normal.cross(t).normalize(),radii.get(i),twists.get(i)));
        }
        return new Rig(List.copyOf(bones),socket,width,floor,reach,giant);
    }

    static Corner warp(Rig rig,Vec3 p,float u,float v) {
        double f=along(p)*(rig.bones.size()-1);
        int i=Math.min(rig.bones.size()-2,(int)f);
        double t=f-i;
        var a=rig.bones.get(i);var b=rig.bones.get(i+1);
        var center=a.p.lerp(b.p,t);
        var tangent=b.p.subtract(a.p).normalize();
        if(tangent.lengthSqr()<.9)tangent=UP;
        var n=a.n.lerp(b.n,t);n=n.subtract(tangent.scale(n.dot(tangent))).normalize();
        if(n.lengthSqr()<.9)n=tangent.cross(Math.abs(tangent.y)>.8?SOUTH:UP).normalize();
        var side=n.cross(tangent).normalize();
        double twist=a.twist+(b.twist-a.twist)*t;
        double x=p.x*rig.width,z=p.z*rig.width;
        double d=Math.hypot(x,z), limit=a.radius+(b.radius-a.radius)*t;
        if(d>limit){x*=limit/d;z*=limit/d;}
        double co=Math.cos(twist),si=Math.sin(twist);
        Vec3 result=center.add(n.scale(x*co-z*si)).add(side.scale(x*si+z*co));
        if(!rig.giant){
            double h=result.horizontalDistance();
            if(h>rig.reach)result=new Vec3(result.x*rig.reach/h,result.y,result.z*rig.reach/h);
            result=new Vec3(result.x,Math.max(rig.floor,result.y),result.z);
        }
        return new Corner(result,u,v);
    }

    static void emit(Rig rig,boolean subdivide,Sink sink) {
        if(rig==null)return;
        // Intersect each bind face with bone slabs. An interpolated vertex
        // keeps the original per-face UV, never a repeated replacement texture.
        int bands=rig.giant||subdivide?rig.bones.size()-1:1;
        for(var face:MODEL){
            List<Corner> poly=face.vertices().stream().map(v->new Corner(v.source(),v.u(),v.v())).toList();
            double min=poly.stream().mapToDouble(v->along(v.p)).min().orElse(0);
            double max=poly.stream().mapToDouble(v->along(v.p)).max().orElse(0);
            int first=Math.min(bands-1,(int)Math.floor(min*bands));
            int last=Math.min(bands-1,(int)Math.floor(max*bands-1e-10));
            for(int i=first;i<=Math.max(first,last);i++){
                List<Corner> part=bands==1?poly:clip(clip(poly,i/(double)bands,true),(i+1)/(double)bands,false);
                if(part.size()<3)continue;
                part=part.stream().map(v->warp(rig,v.p,v.u,v.v)).toList();
                if(part.size()==4)sink.quad(part.get(0),part.get(1),part.get(2),part.get(3));
                else for(int j=1;j+1<part.size();j++)sink.quad(part.get(0),part.get(j),part.get(j+1),part.get(j+1));
            }
        }
    }

    private static List<Corner> clip(List<Corner> in,double level,boolean above) {
        if(in.isEmpty())return in;
        var out=new ArrayList<Corner>(6);
        Corner a=in.getLast();double av=along(a.p);
        for(var b:in){
            double bv=along(b.p);boolean ak=above?av>=level:av<=level,bk=above?bv>=level:bv<=level;
            if(ak!=bk&&Math.abs(av-bv)>1e-10){
                double k=(level-av)/(bv-av);
                if(k>1e-9&&k<1-1e-9)out.add(new Corner(a.p.lerp(b.p,k),(float)(a.u+(b.u-a.u)*k),(float)(a.v+(b.v-a.v)*k)));
            }
            if(bk)out.add(b);a=b;av=bv;
        }
        return out;
    }
    private static KaguneArtistClips.Motion at(Clip c,double s) {
        double t=s*(ART.length-1);int i=Math.min(ART.length-2,(int)t);
        return KaguneArtistClips.motion(c.name,ART[i],c.progress).blend(KaguneArtistClips.motion(c.name,ART[i+1],c.progress),smooth(t-i));
    }
    private static double along(Vec3 p){return sat((p.y-BOTTOM)/(TOP-BOTTOM));}
    private static double sat(double x){return Math.clamp(x,0,1);}
    private static double smooth(double x){x=sat(x);return x*x*(3-2*x);}
    private static double loop(double x,double period){return (x-Math.floor(x/period)*period)/period;}
    private static boolean finite(Vec3 x){return Double.isFinite(x.x+x.y+x.z);}
    private ArtistTentacleRig(){}
}
