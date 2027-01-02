package me.copimine.client.finalrift;
import java.util.*;
import net.minecraft.world.phys.Vec3;
import me.copimine.client.FirstPrismRig;

public final class PrismArtTrial {
 static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  int frames=0,verts=0,maxLive=0,maxWarn=0;double radius=0,min=0,maxBeyond=0;
  Object keep=new Object(),old=new Object();
  for(double yaw:new double[]{0,.71,2.1,3.8,5.7})for(int kind:new int[]{1,2})for(double len:new double[]{2,8,26,68,126})for(double rise:new double[]{-.995,-.45,0,.7,.995})for(int age:new int[]{1,20,39,40,41,79,215,439}){
   if(kind==1&&age>39||kind==2&&age<40)continue;
   Vec3 a=FirstPrismRig.socket(new Vec3(.5,63,.5),yaw,age,age+20);
   ok(a.distanceTo(new Vec3(.5,63,.5))>1.3&&a.distanceTo(new Vec3(.5,63,.5))<7,"native chest socket");
   Vec3 dir=new Vec3(Math.sin(yaw)*Math.sqrt(1-rise*rise),rise,Math.cos(yaw)*Math.sqrt(1-rise*rise));
   Vec3 b=a.add(dir.scale(len));var faces=new ArrayList<Object>(List.of(keep,old));
   PrismBeamArt.geometry(faces,1,kind,a,b,age);
   ok(faces.getFirst()==keep&&!faces.contains(old)&&faces.size()>4,"prefix/old mesh");
   int n=faces.size()-1;if(kind==1)maxWarn=Math.max(maxWarn,n);else maxLive=Math.max(maxLive,n);
   ok(n<(kind==1?480:3200),"unbounded mesh kind="+kind+" n="+n);
   for(var f:faces.subList(1,faces.size()))for(String k:List.of("a","b","c","d")){
    var m=f.getClass().getDeclaredMethod(k);m.setAccessible(true);Vec3 p=(Vec3)m.invoke(f);
    Vec3 d=p.subtract(a);double l=d.dot(dir),r=d.subtract(dir.scale(l)).length();
    ok(Double.isFinite(l)&&Double.isFinite(r)&&l>=-.06&&l<=len+.06&&r<=1.46,"out of clipped envelope "+l+"/"+len+" radius="+r);
    radius=Math.max(radius,r);min=Math.min(min,l);maxBeyond=Math.max(maxBeyond,l-len);verts++;
   }frames++;
  }
  System.out.println("PRISM_ART_PASS frames="+frames+" vertices="+verts+" maxWarningFaces="+maxWarn+" maxLiveFaces="+maxLive+" radius="+radius+" startOverhang="+min+" endpointOverhang="+maxBeyond);
 }
}
