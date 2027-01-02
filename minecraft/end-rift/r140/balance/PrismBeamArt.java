package me.copimine.client.finalrift;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.RiftMobs.Guardian;
import me.copimine.fabric.finalrift.FractureFrame;

/** A coherent, clipped, chest-origin prism. Phase IV and all other renderers are untouched. */
@SuppressWarnings({"rawtypes","unchecked"})
public final class PrismBeamArt {
 static Vec3 radial(Vec3 p,Vec3 u,Vec3 v,double angle,double radius){return p.add(u.scale(Math.cos(angle)*radius)).add(v.scale(Math.sin(angle)*radius));}
 static double radius(double fraction,double blocks){return (1.02+.32*Math.sin(Math.PI*fraction))*Math.min(1,.17+blocks/1.4);}
 static double ease(double f){f=Math.clamp(f,0,1);return f*f*(3-2*f);}
 public static void replace(List faces,Entity e,FractureFrame frame,Vec3 a,Vec3 b,double age){
  if(!(e instanceof Guardian g)||g.phase()!=0)return;
  geometry(faces,FractureClient.chestFaces,frame.kind(),a,b,age);
 }
 public static void geometry(List faces,int chest,int kind,Vec3 a,Vec3 b,double age){
  if(kind!=1&&kind!=2)return;
  Vec3 axis=b.subtract(a);double len=axis.length();if(!Double.isFinite(len)||len<.1)return;
  faces.subList(chest,faces.size()).clear();
  Vec3 dir=axis.scale(1/len);Vec3 up=Math.abs(dir.y)>.94?new Vec3(1,0,0):new Vec3(0,1,0);
  Vec3 u=dir.cross(up).normalize(),v=dir.cross(u).normalize();
  if(kind==1){
   double q=ease(age/40); // thin, readable warm outline (NOT live damage)
   FractureClient.tube(faces,a,b,.018,.036+q*.029,6,FractureClient.rgb(0xffaf86,.62+q*.28),0);
   int n=Math.max(2,Math.min(7,(int)(len/4)));
   for(int k=1;k<=n;k++){double f=k/(n+1.);double rr=radius(f,len*f);FractureClient.ring(faces,a.lerp(b,f),u,v,rr,.025,12,0,FractureClient.rgb(0xe46c6e,.43+q*.20));}
   FractureClient.ring(faces,a.add(dir.scale(Math.min(.31,len*.35))),u,v,.19+q*.51,.035,14,age*.04,FractureClient.rgb(0xffba9b,.82));
   return;
  }
  double ignite=.75+.25*ease((age-39)/6);
  int n=Math.max(3,Math.min(36,(int)Math.ceil(len/1.65)));
  for(int k=0;k<n;k++){
   double f=k/(double)n,h=(k+1)/(double)n;
   Vec3 p=a.lerp(b,f),q=a.lerp(b,h);
   double r=radius(f,len*f)*ignite,s=radius(h,len*h)*ignite;
   // Same envelope as physical contact; deep translucent sheath, saturated plasma, hot axial core.
   FractureClient.tube(faces,p,q,r,s,12,FractureClient.rgb(0x9b3bde,.29),0);
   FractureClient.tube(faces,p,q,r*.62,s*.62,10,FractureClient.rgb(0xd953d7,.78),0);
   FractureClient.tube(faces,p,q,r*.29,s*.29,8,FractureClient.rgb(0xffeff2,1),0);
   for(int i=0;i<2;i++){
    double phase=i*Math.PI+f*Math.PI*8-age*.115, next=i*Math.PI+h*Math.PI*8-age*.115;
    Vec3 p1=radial(p,u,v,phase,r*.82),q1=radial(q,u,v,next,s*.82);
    FractureClient.tube(faces,p1,q1,.035,.035,4,FractureClient.rgb(i==0?0xff89bd:0xc2a2ff,.8),phase);
   }
  }
  for(int i=0;i<4;i++){double f=((age*.014+i*.25)%1+1)%1;
   double rr=radius(f,len*f)*ignite;FractureClient.ring(faces,a.lerp(b,f),u,v,rr,.035,14,age*.025,FractureClient.rgb(0xf7a5ed,.68));}
  // Closed clipped end plane, no fog/rays projected beyond authoritative endpoint.
  FractureClient.ring(faces,b,u,v,radius(1,len)*ignite,.055,16,0,FractureClient.rgb(0xffd5ec,.88));
 }
}
