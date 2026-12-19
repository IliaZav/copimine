package me.copimine.client;

import me.copimine.fabric.waves12.FocusMaterial;
import net.minecraft.world.phys.Vec3;

/** Continuous thin quartz/fabric prism in world space; no sectors, billboard or text. */
public final class CarrierThreadMesh {
    private CarrierThreadMesh(){}
    public static void emit(Vec3 from,Vec3 to,int rgb,double age,int ticks,int detail,RiftSpellGeometry.Sink sink){
        var delta=to.subtract(from);
        double length=delta.length();
        if(!(length>.10&&length<=72)||!Double.isFinite(age)||ticks<1||age<0||age>ticks)return;
        int stage=FocusMaterial.decode(rgb);
        var axis=delta.scale(1/length);
        var ref=Math.abs(axis.y)>.84?new Vec3(1,0,0):new Vec3(0,1,0);
        var u=axis.cross(ref).normalize();var v=axis.cross(u);
        int segments=Math.max(2,Math.min(detail<=0?9:18,(int)Math.ceil(length/1.35)));
        double fade=1-.33*Math.pow(age/ticks,4);
        int center=shade(rgb,stage==0?83*fade:109*fade);
        Vec3[] last=ring(from, u,v, .008,0);
        for(int i=1;i<=segments;i++){
            double t=i/(double)segments;
            double radius=(stage==0?.016:.024)*(.44+.56*Math.sin(Math.PI*t));
            Vec3[] next=ring(from.add(delta.scale(t)),u,v,radius,t*2.35);
            quads(last,next,RiftSpellGeometry.Material.CURRENT,center,sink);
            last=next;
        }
        // Exactly the server-confirmed stage, not predicted charge UI. Never an extra screen overlay.
        if(stage>0){
            for(int i=0;i<stage;i++){
                double t=.18+i*.185;
                Vec3 middle=from.add(delta.scale(t));
                double n=.042+.008*stage;
                Vec3 a=middle.subtract(axis.scale(.046)),b=middle.add(axis.scale(.046));
                var outer=ring(middle,u,v,n,.74+i*.62);
                quads(ring(a,u,v,.004,.74+i*.62),outer,RiftSpellGeometry.Material.CRYSTAL,shade(0xcfbfae,124*fade),sink);
                quads(outer,ring(b,u,v,.004,.74+i*.62),RiftSpellGeometry.Material.CRYSTAL,shade(rgb,121*fade),sink);
            }
        }
    }
    private static int shade(int rgb,double alpha){return (int)Math.max(0,Math.min(255,alpha))<<24|rgb&0xffffff;}
    private static Vec3[] ring(Vec3 mid,Vec3 u,Vec3 v,double radius,double spin){
        var a=u.scale(Math.cos(spin)*radius).add(v.scale(Math.sin(spin)*radius));
        var b=u.scale(-Math.sin(spin)*radius).add(v.scale(Math.cos(spin)*radius));
        return new Vec3[]{mid.add(a),mid.add(b),mid.subtract(a),mid.subtract(b)};
    }
    private static void quads(Vec3[] a,Vec3[] b,RiftSpellGeometry.Material mat,int color,RiftSpellGeometry.Sink sink){
        for(int k=0;k<4;k++){int next=(k+1)%4;sink.face(a[k],a[next],b[next],b[k],mat,color);}
    }
}
