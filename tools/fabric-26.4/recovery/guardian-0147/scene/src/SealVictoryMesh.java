package me.copimine.client;

import me.copimine.fabric.SealVictoryFrame;
import me.copimine.fabric.SealVictoryTimeline;
import net.minecraft.world.phys.Vec3;

import static me.copimine.client.SealSceneMesh.*;
import static me.copimine.fabric.SealSceneTimeline.ease;

/** Deterministic solid meshes. Coordinates and floor support are presentation data, never blocks. */
final class SealVictoryMesh {
    interface Floor { double at(double x,double z); }
    private static double r(long seed,int i){
        return (me.copimine.fabric.SealSceneTimeline.seed(seed,i+661)>>>11)*0x1.0p-53;
    }
    private static int tint(int rgb,double alpha){return Math.clamp((int)Math.round(255*alpha),0,255)<<24|rgb;}
    private static Vec3 yaw(double theta){return new Vec3(Math.cos(theta),0,Math.sin(theta));}
    private static Vec3 rotate(Vec3 p,double angle){
        double c=Math.cos(angle),s=Math.sin(angle);return new Vec3(c*p.x-s*p.z,p.y,s*p.x+c*p.z);
    }
    private static void pad(Sink sink,Vec3 a,Vec3 b,Vec3 c,int material,int color,boolean light){
        sink.face(a,b,c,c,material,color,light);
    }
    static void render(Sink sink,SealVictoryFrame f,double age,Floor floor,int lod){
        if(!Double.isFinite(age)||age<0||age>=SealVictoryTimeline.Cue.QUIET.start)return;
        if(age>=SealVictoryTimeline.Cue.IMPACT.start&&age<165)impact(sink,f,age,floor,lod);
        if(age>=SealVictoryTimeline.Cue.RELEASE.start&&age<325)imprint(sink,f,age);
        if(SealVictoryTimeline.overhead(f)&&age>=234&&age<330)closure(sink,f,age,lod);
    }

    /** Thin heavy pieces of projected seal material land on the sampled terrain and sink into its shadow. */
    private static void impact(Sink sink,SealVictoryFrame f,double age,Floor floor,int lod){
        var origin=SealVictoryTimeline.impact(f);
        double dt=age-SealVictoryTimeline.Cue.IMPACT.start;
        int n=(f.compact()?9:14)+(lod>=2?4:0);
        for(int i=0;i<n;i++){
            int k=i*23;
            double rise=dt-2*r(f.seed(),k);
            if(rise<0)continue;
            double flight=18+18*r(f.seed(),k+1),t=sat(rise/flight);
            double distance=.20+(1.35+2.42*r(f.seed(),k+2))*ease(t);
            var line=yaw(i*GOLD+r(f.seed(),k+3)*.6); Vec3 p=origin.add(line.scale(distance));
            double floorY=floor.at(p.x,p.z); if(!Double.isFinite(floorY))continue;
            double hop=1.35*Math.sin(Math.PI*t)*(.32+.68*r(f.seed(),k+4))*(.8+.2*(1-t));
            double size=(.19+.45*r(f.seed(),k+5))*(1-ease((rise-43)/26));
            if(size<.012)continue;
            var at=new Vec3(p.x,floorY+.022+hop,p.z);
            double twist=angleOnLanding(i,t,r(f.seed(),k+6));
            slab(sink,at,twist,size,size*2.35,.20+Math.sin(Math.PI*t)*.81,0xff76607d);
        }
        int grains=lod==0?10:lod==1?23:37;
        if(dt>=36)return;
        for(int i=0;i<grains;i++){
            int k=500+i*13;double t=sat((dt-r(f.seed(),k)*9)/(12+15*r(f.seed(),k+1)));
            if(t<=0||t>=1)continue;
            var line=yaw(i*GOLD);
            var pos=origin.add(line.scale(.36+3.46*t*(.3+r(f.seed(),k+2))));
            double y=floor.at(pos.x,pos.z);if(!Double.isFinite(y))continue;
            double width=(.033+r(f.seed(),k+4)*.068)*(1-t*.55);
            var p=new Vec3(pos.x,y+.019+width*1.6+.82*Math.sin(Math.PI*t)*(.35+r(f.seed(),k+3)),pos.z);
            var right=rotate(line,1.3).scale(width);var up=new Vec3(0,width*1.6,0).add(line.scale(width*.21));
            sink.face(p.subtract(right),p.add(up),p.add(right),p.subtract(up),EDGE,tint(0xd7b5cf,(1-t)*.65),true);
        }
    }
    private static double angleOnLanding(int i,double t,double spin){return i*GOLD+spin*(Math.PI+.8)*ease(t);}

    /** The hand-built eight broken seal fragments are opaque and thick; bands trace their actual edges. */
    private static void imprint(Sink sink,SealVictoryFrame f,double age){
        var origin=SealVictoryTimeline.imprint(f,age);
        double born=ease((age-160)/21), gone=ease((age-278)/44);
        double scale=born*(1-gone);
        if(scale<.013)return;
        double rotate=(age-160)*.013+Math.toRadians(f.yaw());
        double pitch=.70*(1-ease((age-183)/62));
        var across=yaw(rotate);
        var up=new Vec3(-across.z*Math.sin(pitch),Math.cos(pitch),across.x*Math.sin(pitch));
        var normal=across.cross(up).normalize();
        for(int i=0;i<8;i++){
            double a0=(i/8d)*Math.PI*2+.09;
            double a1=((i+1)/8d)*Math.PI*2-.11-.13*r(f.seed(),900+i);
            double drawIn=1-.31*ease((age-233)/77);
            double radius=(i%2==0?1.39:1.13)*scale*drawIn;
            double gap=(.09+.30*gone)*scale;
            var away=inPlane(across,up,(a0+a1)*.5,gap);
            var mid=origin.add(away).add(normal.scale(scale*.13*Math.sin(age*.04+i)));
            Vec3 a=mid.add(inPlane(across,up,a0,radius));
            Vec3 b=mid.add(inPlane(across,up,a1,radius*.98));
            Vec3 c=mid.add(inPlane(across,up,a1-.06,radius*.55));
            Vec3 d=mid.add(inPlane(across,up,a0+.06,radius*.61));
            var inset=normal.scale(radius*.22);
            extrude(sink,a,b,c,d,inset,i%2==0?0xffba956c:0xff9a7789);
            var n=inset.add(normal.scale(.014));
            sink.face(a.add(n),b.add(n),b.lerp(c,.22).add(n),a.lerp(d,.22).add(n),EDGE,tint(0xf4c59b,scale*.79),true);
            // The dark bronze inlay repeats the signed floor motif; preserve the
            // same solid fragments, rotation, pose, roof and 70-tick quiet.
            if(i%2==0){
                Vec3 rimA=a.lerp(b,.74),rimB=a.lerp(b,.90);
                Vec3 innerA=d.lerp(c,.74),innerB=d.lerp(c,.90);
                sink.face(rimA.lerp(innerA,.30).add(n),rimB.lerp(innerB,.35).add(n),
                        rimB.lerp(innerB,.68).add(n),rimA.lerp(innerA,.58).add(n),
                        EDGE,tint(0xd0a780,scale*.68),true);
            }
        }
        // Three grounded, visible fracture pieces part company, then fit through the closing roof cut.
        for(int i=0;i<3;i++){
            double angle=rotate+GOLD*i;
            Vec3 p=origin.add(yaw(angle).scale((1.13+.16*i)*scale)).add(0,scale*(.27*Math.sin(age*.055+i)),0);
            slab(sink,p,angle,scale*(.1+.03*i),scale*(.31+.1*i),.43,0xffa38693);
        }
    }
    private static Vec3 inPlane(Vec3 a,Vec3 b,double t,double radius){return a.scale(radius*Math.cos(t)).add(b.scale(radius*Math.sin(t)));}

    record Aperture(double along,double across,double depth) {}

    static Aperture closureAperture(double age){
        if(!Double.isFinite(age))return new Aperture(0,0,0);
        // First pinch two edges into a slit, then shorten the slit. Retain the
        // original timing of the 240th-tick close and 330th-tick clear.
        double along=SealVictoryTimeline.aperture(age);
        double across=along*(1-.80*ease((age-240)/54));
        double depth=Math.sqrt(along)*(1-.53*ease((age-251)/67));
        return new Aperture(along,across,depth);
    }

    /** Brief glints move inward along the two lips as the imprint reaches the original cut. */
    private static void closure(Sink sink,SealVictoryFrame f,double age,int lod){
        if(age<SealVictoryTimeline.Cue.CLOSE.start||age>=SealVictoryTimeline.Cue.QUIET.start)return;
        double strength=ease((age-240)/16)*(1-ease((age-302)/27));
        if(strength<=.005)return;
        var aperture=closureAperture(age);
        int n=lod>=2?15:lod==1?10:6;
        var roof=new Vec3(f.fractureX(),f.ceilingY(),f.fractureZ());
        Vec3 along=yaw(SealSceneMesh.apertureAngle(f.seed()));
        Vec3 across=new Vec3(-along.z,0,along.x);
        // Faint copper ties cross the original two lips, outer ones first. Keep all geometry
        // in the true roof's depth-tested surface; simply zooming an aperture out isn't a repair.
        int ties=lod>=2?11:lod==1?7:4;
        for(int i=0;i<ties;i++){
            double t=.85*(2*(i+.5)/ties-1);
            double stitchAge=age-(253+22*(1-Math.abs(t)));
            double opacity=ease((stitchAge+2)/6)*(1-ease((stitchAge-3)/10))*strength;
            if(opacity<.028)continue;
            var left=SealCeilingRift.closingGlint(roof,f.seed(),f.radius(),t,-1,
                    aperture.along(),aperture.across(),aperture.depth());
            var right=SealCeilingRift.closingGlint(roof,f.seed(),f.radius(),t,1,
                    aperture.along(),aperture.across(),aperture.depth());
            // The stroke first reaches toward the opposing lip and then shrinks into the seam.
            double expose=ease((stitchAge+3.0)/7);
            var start=(i%2==0?left:right).add(0,-.021,0);
            var end=start.lerp((i%2==0?right:left).add(0,-.025,0),expose);
            var width=along.scale((.020+.038*aperture.depth())*(.62+.38*r(f.seed(),2030+i)));
            sink.face(start.subtract(width),start.add(width),end.add(width.scale(.6)),end.subtract(width.scale(.6)),
                    EDGE,tint(i%3==1?0xc2b0d1:0xd9b78e,opacity*.72),true);
        }
        for(int i=0;i<n;i++){
            int k=1700+i*13;
            double offset=.91*(2*(i+.22+.47*r(f.seed(),k))/(double)n-1);
            double distance=Math.abs(offset);
            double side=i%2==0?1:-1;
            double stitch=ease((age-(251+34*distance+3*r(f.seed(),k+1)))/27);
            var p=SealCeilingRift.closingGlint(roof,f.seed(),f.radius(),offset,side>0?1:-1,
                    aperture.along(),aperture.across()*(1-.59*stitch),aperture.depth());
            double size=(.025+.055*r(f.seed(),k+3))*(.50+.50*aperture.depth());
            double weight=(.42+.47*Math.sin(stitch*Math.PI))*strength;
            var a=p.add(along.scale(-size*1.6));var b=p.add(across.scale(size));
            var c=p.add(along.scale(size*1.6));var d=p.add(across.scale(-size));
            sink.face(a,b,c,d,EDGE,tint(i%5==0?0xcbb796:0xb1a8bc,weight*.70),true);
            if(i%3==0&&weight>.22){
                // A few points survive the alpha falloff; the roof occludes them like any other cutout.
                var bead=p.add(0,-.013,0);
                var alongCore=along.scale(size*.87);var acrossCore=across.scale(size*.52);
                sink.face(bead.subtract(alongCore),bead.add(acrossCore),bead.add(alongCore),bead.subtract(acrossCore),
                        EDGE,i%5==0?0xffffe6c6:0xffe6dcfc,false);
            }
        }
    }

    private static void slab(Sink sink,Vec3 ground,double theta,double width,double length,double tilt,int color){
        Vec3 axis=yaw(theta), side=yaw(theta+Math.PI*.5);
        var p=ground.add(axis.scale(-length*.50)).add(side.scale(-width*.64));
        var q=ground.add(axis.scale(length*.32)).add(side.scale(-width*.55)).add(0,width*tilt*.36,0);
        var r=ground.add(axis.scale(length*.55)).add(side.scale(width*.40)).add(0,width*tilt*.77,0);
        var s=ground.add(axis.scale(-length*.33)).add(side.scale(width*.61)).add(0,width*tilt*.28,0);
        extrude(sink,p,q,r,s,new Vec3(0,width*.30,0),color);
    }
    private static void extrude(Sink sink,Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 step,int color){
        var aa=a.add(step);var bb=b.add(step);var cc=c.add(step);var dd=d.add(step);
        pad(sink,aa,bb,cc,ARMOR,color,false);pad(sink,aa,cc,dd,ARMOR,color,false);
        sink.face(b,a,d,c,CUT,0xff5d4d70,false);
        sink.face(a,b,bb,aa,CUT,0xff816782,false);sink.face(b,c,cc,bb,CUT,0xff635172,false);
        sink.face(c,d,dd,cc,STONE,0xff73557b,false);sink.face(d,a,aa,dd,STONE,0xff635173,false);
    }
    private SealVictoryMesh(){}
}
