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
            double shock=bell(u,0,7)+.62*bell(age,340,9);
            jewel(s,hub,.58+shock,1.08+shock,0xff8421,a);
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
