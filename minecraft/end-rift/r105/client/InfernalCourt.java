package me.copimine.client;

import me.copimine.fabric.event.ArenaFrame;
import me.copimine.fabric.SealSceneTimeline;
import net.minecraft.world.phys.Vec3;
import static me.copimine.client.AstralVault.*;
import me.copimine.client.SealSceneMesh.Sink;

/** Cosmetic meshes only. No replacement floor and no imaginary damage circles. */
final class InfernalCourt {
    static double bell(double t,double peak,double spread){
        double x=(t-peak)/spread;
        return Math.exp(-x*x);
    }
    // Each corner receives one shackle. Link pitch is measured in world space.
    static void shackles(Sink s,ArenaFrame f,Vec3 boss,double yaw,double t,double alpha){
        double age=t*720/Math.max(1,f.duration());
        if(age<24||age>=412)return;
        // The server already renders the four real ropes. Draw the forged sockets
        // and their fracture fronts at the same wall coordinates and contact ticks.
        for(int i=0;i<4;i++){
            int side=(i&1)==0?-1:1;
            double impact=i<2?251:268;
            double u=age-impact;
            double r=Math.clamp(f.radius()-1.5,14.,33.);
            Vec3 out=i<2?new Vec3(side,0,0):new Vec3(0,0,side);
            Vec3 tangent=out.cross(UP);
            Vec3 hub=new Vec3(f.center().x,boss.y+(i<2?5.8:6.2),f.center().z).add(out.scale(r));

            double a=alpha*ease((u+26)/26)*(1-ease((age-355)/57));
            if(a<.006)continue;
            double shock=bell(u,0,7)+.68*bell(age,340,9);
            jewel(s,hub,.64+shock,1.18+shock,0xff8421,a);
            // Forged anchor collar & hot tension shock ring radiating along the wall face
            double collarR=1.35+0.45*shock;
            for(int c=0;c<8;c++){
                double a0=c*TAU/8,a1=(c+1)*TAU/8;
                Vec3 p0=hub.subtract(out.scale(.14)).add(tangent.scale(Math.cos(a0)*collarR)).add(0,Math.sin(a0)*collarR,0);
                Vec3 p1=hub.subtract(out.scale(.14)).add(tangent.scale(Math.cos(a1)*collarR)).add(0,Math.sin(a1)*collarR,0);
                line(s,p0,p1,.16,.16,rgba(c%2==0?0xffcf6a:0xff591b,a*.92));
            }
            if(shock>.12){
                double ringR=2.2+6.2*shock;
                for(int c=0;c<12;c++){
                    double a0=c*TAU/12,a1=(c+1)*TAU/12;
                    Vec3 p0=hub.subtract(out.scale(.20)).add(tangent.scale(Math.cos(a0)*ringR)).add(0,Math.sin(a0)*ringR,0);
                    Vec3 p1=hub.subtract(out.scale(.20)).add(tangent.scale(Math.cos(a1)*ringR)).add(0,Math.sin(a1)*ringR,0);
                    line(s,p0,p1,.13*shock,.13*shock,rgba(0xffdf8f,a*shock*.88));
                }
            }
            for(int j=0;j<10;j++){
                double angle=j*TAU/10;
                Vec3 d=tangent.scale(Math.cos(angle)).add(0,Math.sin(angle),0);
                Vec3 last=hub.subtract(out.scale(.16));
                for(int k=0;k<4;k++){
                    double span=(.6+k*(1.06+.29*Math.sin(j*31)))*(1+.31*shock);
                    var next=hub.add(d.scale(span)).subtract(out.scale(.14+.13*k))
                        .add(tangent.scale(.27*Math.sin(j*7+k*4)));
                    double grow=ease((u+12-3*k)/10);
                    if(k==0)facet(s,last,next,.39,.61,0x442123,a);
                    line(s,last,next,.17-.03*k,.14-.032*k,rgba(k<2?0xffdc87:0xff591b,a*grow));
                    last=next;
                }
                var ejected=last.subtract(out.scale(2.4*shock));
                facet(s,last,ejected.add(d.scale(.78)),.48,.014,0x652921,a);
            }
            // Molten drip ribbons running downward from locked anchor
            for(int m=-1;m<=1;m++){
                Vec3 topDrip=hub.subtract(out.scale(.22)).add(tangent.scale(m*.65));
                double drop=1.4+1.6*ease((age-251)/85.)+0.4*Math.sin(age*.25+m*2+i);
                line(s,topDrip,topDrip.add(0,-drop,0),.09,.02,rgba(0xff922e,a*.75));
            }
        }
    }

    static void coronation(Sink s,ArenaFrame f,double elapsed,double alpha){
        // Kept only for old renderer bindings. This visual layer is not part of the encounter.
    }

    static void furnace(Sink sink,ArenaFrame f,double dt,double alpha){
        // Kept only for old renderer bindings. This visual layer is not part of the encounter.
    }

    static void cast(Sink s,ArenaFrame f,Vec3 boss,double yaw,double height,double dt,double opacity){
        // Kept only for old renderer bindings. This visual layer is not part of the encounter.
    }

    static void eclipse(Sink s,Vec3 roof,double radius,double height,double age,double alpha){
        // Kept only for old renderer bindings. This visual layer is not part of the encounter.
    }
}
