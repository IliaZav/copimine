package me.copimine.client;

import net.minecraft.world.phys.Vec3;
import me.copimine.client.SealSceneMesh.Sink;
import static me.copimine.client.AstralVault.*;

/** Eight counterweighted arms span the vault. The middle stays open for the real attack lanes. */
final class Meridian {
    static double response(int family,double a,double t,int n){
        return switch(family){
            case 1 -> Math.pow(.5+.5*Math.cos(a-t*.061),4);
            case 2 -> .5+.5*Math.sin(t*.109);
            case 3 -> .5+.5*Math.sin(t*.081-(n%2)*Math.PI);
            case 4 -> .5+.5*Math.cos(3*a+t*.084);
            case 5 -> Math.pow(Math.cos(a+t*.018),6);
            case 6 -> Math.pow(Math.sin(a),8);
            default -> 0;
        };
    }
    static void emit(Sink s,Vec3 c,double r,double h,double clock,double reveal,double alpha,int family,double power){
        if(alpha<.015||reveal<=0||r<32)return;
        for(int i=0;i<8;i++){
            double a=TAU*i/8,open=ease((reveal-.044*(i%4))/.86),opacity=alpha*open;
            if(opacity<.015)continue;
            double drive=power*response(family,a,clock,i);
            var d=spoke(a);var side=spoke(a+TAU/4);
            var pivot=c.add(d.scale(r*.949)).add(0,16.0+3*(i%2),0);
            var joint=pivot.subtract(d.scale(.17*r*open)).add(0,.27*h*open,0);
            double spread=(.16+.14*drive)*r*open;
            var fang=joint.subtract(d.scale(spread)).add(side.scale(1.7*Math.sin(clock*.023+i)))
                    .add(0,open*(.13*h-6*drive+.83*Math.cos(clock*.036+i)),0);
            for(int sign:new int[]{-1,1}){
                var root=pivot.add(side.scale(1.14*sign));
                var hinge=joint.add(side.scale(2.4*sign));
                facet(s,root,hinge,.35,1.08,0x231535,opacity);
                facet(s,hinge,fang,.97,.04,0x482455,opacity);
                var edge=hinge.add(0,-1.06,0);
                line(s,root,edge,.035,.15,rgba(0xd097ff,opacity*(.44+.4*drive)));
                line(s,edge,fang,.15,.025,rgba(0xffcb82,opacity*(.55+.4*drive)));
            }
            jewel(s,fang,.5+.28*drive,1.32+drive,0xffcb8d,opacity);
            var tail=fang.add(0,-open*(2.5+5*drive),0);
            facet(s,fang,tail,.39,.01,0x853daa,opacity*.88);
            // Capture and release along a hanging cable. No floor hit markers here.
            Vec3 prev=null;
            for(int k=0;k<=8;k++){
                double q=k/8.;
                var node=joint.lerp(pivot,q).add(0,-(4+3*drive)*Math.sin(Math.PI*q),0);
                if(prev!=null)line(s,prev,node,.067,.067,rgba(0x9861ba,opacity*.77));
                if(k==4)jewel(s,node,.25,.69,0xb96eef,opacity);
                prev=node;
            }
        }
    }
}
