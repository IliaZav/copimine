package me.copimine.client;
import me.copimine.fabric.SealVictoryFrame;import net.minecraft.world.phys.Vec3;
/** Asynchronous, ground-connected dying echoes and a final return of corruption to the actual rupture. Additional world geometry only. */
final class FinaleCoda{
 static long last=-1,scene=Long.MIN_VALUE;static int mask;
 static double u(double n){return Math.clamp(n,0,1);}
 static double ease(double n){n=u(n);return n*n*(3-2*n);}
 static double rnd(long seed,int i){long x=seed+0x9E3779B97F4A7C15L*(i+19L);x=(x^(x>>>30))*0xBF58476D1CE4E5B9L;x=(x^(x>>>27))*0x94D049BB133111EBL;return ((x^(x>>>31))>>>11)*0x1.0p-53;}
 static int argb(int c,double amp){return (((int)Math.round(u(amp)*255))<<24)|(c&0xffffff);}
 static int mixRgb(int c0,int c1,double t){double q=u(t);int r0=(c0>>>16)&255,g0=(c0>>>8)&255,b0=c0&255,r1=(c1>>>16)&255,g1=(c1>>>8)&255,b1=c1&255;return (Math.clamp((int)Math.round(r0+(r1-r0)*q),0,255)<<16)|(Math.clamp((int)Math.round(g0+(g1-g0)*q),0,255)<<8)|Math.clamp((int)Math.round(b0+(b1-b0)*q),0,255);}
 static void ribbon(SealSceneMesh.Sink s,Vec3 a,Vec3 b,double w0,double w1,int color,int material){var t=b.subtract(a);if(t.lengthSqr()<1e-8||w0+w1<.001)return;t=t.normalize();var side=t.cross(Math.abs(t.y)<.82?new Vec3(0,1,0):new Vec3(1,0,0)).normalize();var vert=t.cross(side).normalize();s.face(a.add(side.scale(w0)),b.add(side.scale(w1)),b.subtract(side.scale(w1)),a.subtract(side.scale(w0)),material,color,true);s.face(a.add(vert.scale(w0*.62)),b.add(vert.scale(w1*.62)),b.subtract(vert.scale(w1*.62)),a.subtract(vert.scale(w0*.62)),material,color,true);}
 static Vec3 floorPoint(SealVictoryMesh.Floor floor,SealVictoryFrame f,double angle,double radius,double height){double x=f.bodyX()+Math.cos(angle)*radius,z=f.bodyZ()+Math.sin(angle)*radius,y=floor.at(x,z);if(!Double.isFinite(y)||Math.abs(y-f.bodyY())>6)return null;return new Vec3(x,y+height,z);}
 static void emit(SealSceneMesh.Sink s,SealVictoryFrame f,double t,SealVictoryMesh.Floor floor,int quality){
        // The original death scene, statues and real End opening still render. No extra overlay.
    }
 static Vec3 petal(SealVictoryFrame f,int i,double p,double side){double e=ease(p),r=(1-e)*(2.1+4*rnd(f.seed(),321+i))+.46*Math.sin(p*Math.PI),a=i*2.39996+side*(p*4.8+.35*Math.sin(5*p+i));return new Vec3(f.bodyX()+(f.fractureX()-f.bodyX())*e+Math.cos(a)*r,f.bodyY()+1.3+(f.ceilingY()-f.bodyY()-1.6)*Math.pow(p,.84),f.bodyZ()+(f.fractureZ()-f.bodyZ())*e+Math.sin(a)*r);}
}
