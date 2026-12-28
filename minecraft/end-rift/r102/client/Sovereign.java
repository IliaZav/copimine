package me.copimine.client;

import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.*;
import me.copimine.client.SealSceneMesh.Sink;
import static me.copimine.client.AstralVault.*;

/** The articulated mantle never owns collision. Real ground carriers remain separate. */
final class Sovereign {
    static double power(SealClock q,double dt){
        double t=q.age()+dt;
        return ease(t/Math.max(1,q.wind()))*(1-ease((t-q.wind()-q.active())/Math.max(1,q.recover())));
    }
    static void mantle(Sink s,Vec3 base,double yaw,double h,double time,double emerge,int family,
                        SealClock q,double dt,double alpha){
        // A server stage has four actual sockets. SealBodySweepClient and its owner-backed
        // rails render each once with the artist mesh. Drawing six overlay blades here
        // placed unrelated geometry over the authentic limbs, disconnected from hits.
    }
    static double bell(double t,double peak,double width){
        double f=(t-peak)/width;
        return Math.exp(-f*f);
    }
    static void sectors(Sink sink,ArenaFrame f,double dt,double fade){
        double t=VaultSector.age(f.engaged())+dt;
        if(t<VaultSector.WIND||t>VaultSector.END)return;
        double k=ease((t-VaultSector.WIND)/10)*(1-ease((t-VaultSector.HIT)/34));
        double alpha=k*fade;
        if(alpha<.01)return;
        double r=f.radius(),rise=bell(t,VaultSector.HIT,7),charge=ease((t-VaultSector.WIND)/76);
        double near=VaultSector.INNER*r,far=VaultSector.OUTER*r;
        Vec3 floor=f.center().add(0,.126,0);
        int hue=0xaf79cb; // same fissure in all clients; no teal shortcut or cancelled state
        for(int i=0;i<3;i++){
            double a=VaultSector.bearing(f.generation(),f.engaged(),i);
            Vec3 prev=null,prevRim=null;
            for(int j=0;j<=8;j++){
                var d=spoke(a+VaultSector.ARC*(j/4.-1));
                var inner=floor.add(d.scale(near));var outer=floor.add(d.scale(far));
                if(j>0){
                    line(sink,prev,inner,.074,.074,rgba(hue,alpha));
                    line(sink,prevRim,outer,.114,.114,rgba(hue,alpha));
                    sink.face(prev,inner,outer,prevRim,0,rgba(hue,alpha*(.07+.07*charge+.18*rise)),true);
                    line(sink,prevRim.lerp(prev,charge),outer.lerp(inner,charge),.14,.14,rgba(0xc5a1dd,alpha));
                }
                if(j==0||j==8)line(sink,inner,outer,.117,.117,rgba(hue,alpha));
                var hinge=outer.add(0,12+2*Math.cos(j*.78),0);
                var point=outer.lerp(inner,.33).add(0,7-6.95*rise,0);
                facet(sink,hinge,point,.55,.013,0x4a163e,alpha);
                line(sink,hinge.add(0,1,0),point,.21,.036,rgba(hue,alpha));
                if(rise>.035)line(sink,inner,outer.add(0,5*rise,0),.09,.29,rgba(0xe4c6ee,alpha*rise));
                prev=inner;prevRim=outer;
            }
        }
    }
}
