package me.copimine.client;
import me.copimine.fabric.*;import net.minecraft.world.phys.Vec3;
final class VictoryCinemaPath {
 record Shot(Vec3 eye,Vec3 target){}
 static Shot sample(SealVictoryFrame f,double t,Vec3 direction){Vec3 fore=SealVictoryTimeline.forward(f),side=new Vec3(fore.z,0,-fore.x),a=VictoryConsume.anchor(f),ball=VictoryConsume.center(f,t),hole=VictorySkyVortex.hole(f);
 double l=Devour.e(15,76,t),p=Devour.e(97,172,t),w=Devour.e(170,224,t),follow=Devour.e(211,268,t),out=Devour.e(271,308,t),end=Devour.e(350,392,t);
 Vec3 tight=fore.scale(.91).add(side.scale(.43)).normalize().yRot((float)(-.28*l+.45*p));double d=8.75-1.10*l+.68*p+6.6*w;
 Vec3 low=a.add(tight.scale(d)).add(0,-1.34+.42*l-1.1*w,0);
 Vec3 shot=ball.add(tight.scale(10.2+16.8*out)).add(0,-9.6-10.6*out,0);shot=new Vec3(shot.x,Math.clamp(shot.y,f.bodyY()+1.6,f.ceilingY()-3),shot.z);
 Vec3 eye=low.lerp(shot,follow),aim=ball.add(0, .28+.95*l*(1-p),0).lerp(hole,out);
 eye=eye.lerp(a.add(fore.scale(12.2)).add(side.scale(4.4)).add(0,1.8,0),end);aim=aim.lerp(a.add(0,.35,0),end);return new Shot(eye,aim);}
}
