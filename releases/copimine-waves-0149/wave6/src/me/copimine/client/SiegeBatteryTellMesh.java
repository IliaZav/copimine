package me.copimine.client;

import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegeBatteryWarning;
import net.minecraft.world.phys.Vec3;
import static me.copimine.client.RiftSpellGeometry.Material.*;
import static me.copimine.client.RiftSpellGeometry.*;

/** Replaces only the mortar/cannon impact preview, not any other stock client render path. */
final class SiegeBatteryTellMesh {
    private static final double TAU=2*Math.PI;
    private static final int IVORY=0xEBD2A7, OXIDE=0x583D35;
    private SiegeBatteryTellMesh() {}
    static void draw(Sink out,Vec3 at,Vec3 normal,double r,double legacyProgress,int detail,int color,
                     Protocol.Fx frame,double age){
        // Refresh at launch changes TTL, but not the time still remaining.
        double remaining=Math.max(0,frame.ticks()-age);
        double full=Math.max(frame.ticks(),Math.max(1,frame.c())+SiegeBatteryWarning.WINDUP);
        double progress=1-Math.clamp(remaining/full,0,1);
        target(out,at,normal,r,progress,detail,color,color==SiegeBatteryWarning.CANNON_COLOR);
    }

    private static void target(Sink out,Vec3 at,Vec3 normal,double r,double t,int detail,int color,boolean cannon){
        // Counter-clockwise from outside the struck face, also on ceilings/walls.
        var u=RiftSpellGeometry.orthogonal(normal);var w=normal.cross(u).normalize();
        var base=at.add(normal.scale(.042));
        int sides=detail==0?16:24;
        double thickness=Math.min(r*.20,cannon?.16:.23);
        double lip=cannon?.055:.073;
        for(int i=0;i<sides;i++){
            double a=TAU*i/sides,b=TAU*(i+1)/sides;
            var p=plane(base,u,w,r,a);var q=plane(base,u,w,r,b);
            var ip=plane(base.add(normal.scale(lip*.4)),u,w,r-thickness,a);
            var iq=plane(base.add(normal.scale(lip*.4)),u,w,r-thickness,b);
            var kp=plane(base.add(normal.scale(lip)),u,w,r-thickness*.37,a);
            var kq=plane(base.add(normal.scale(lip)),u,w,r-thickness*.37,b);
            out.face(ip,p,q,iq,STONE,tint(OXIDE,201));
            // Bound the entire contact outline to the same radius as damage.
            out.face(ip,kp,kq,iq,i%3==0?STONE:CRYSTAL,tint(color,129+78*t));
        }
        int count=cannon?4:6;
        for(int i=0;i<count;i++){
            double a=TAU*i/count+(cannon?0:(i%2==0?.14:-.12));
            var dir=u.scale(Math.cos(a)).add(w.scale(Math.sin(a)));
            var tangent=normal.cross(dir);
            var root=base.add(dir.scale(r*(cannon?.67:.78)));
            var tip=base.add(dir.scale(r*(cannon?.45+.08*(1-t):.70-.06*t)))
                    .add(normal.scale(cannon?.09+.18*t:.074+.09*t));
            double width=r*(cannon?.057:.035);
            var l=root.subtract(tangent.scale(width));var rr=root.add(tangent.scale(width));
            var tl=tip.subtract(tangent.scale(width*.24));var tr=tip.add(tangent.scale(width*.24));
            out.face(tl,l,rr,tr,cannon?STONE:CRYSTAL,tint(color,161+51*t));
            out.face(l,l.add(normal.scale(.039)),tl.add(normal.scale(.035)),tl,STONE,tint(OXIDE,204));
            if(detail>0)out.face(tr,tr.add(normal.scale(.035)),rr.add(normal.scale(.039)),rr,
                    STONE,tint(OXIDE,196));
            if(cannon){
                var bevel=tip.add(normal.scale(.047));
                out.face(tl.add(normal.scale(.035)),tr.add(normal.scale(.035)),
                        bevel.add(tangent.scale(width*.14)).subtract(dir.scale(.075)),
                        bevel.subtract(tangent.scale(width*.14)).subtract(dir.scale(.075)),
                        CRYSTAL,tint(IVORY,144+54*t));
            }
        }
    }
    private static Vec3 plane(Vec3 p,Vec3 x,Vec3 z,double r,double a){
        return p.add(x.scale(r*Math.cos(a))).add(z.scale(r*Math.sin(a)));
    }
}
