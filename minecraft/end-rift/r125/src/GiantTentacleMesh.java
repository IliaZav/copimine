package me.copimine.client;
import java.util.*;
import net.minecraft.world.phys.Vec3;
/** Candidate: a segmented, asymmetric, chitin-like void lash. Author's original atlas, physical bone samples unchanged by mesh. */
final class GiantTentacleMesh {
 static final int SIDES=8;
 static final double[] LATERAL={0,.73,1,.62,0,-.52,-.96,-.62};
 static final double[] DEPTH={.98,.56,0,-.47,-.60,-.40,0,.49};
 static ArtistTentacleRig.Corner point(ArtistTentacleRig.Bone a,ArtistTentacleRig.Bone b,int joint,int count,double t,int side,double profile,double edge,float u,float v){
  int k=Math.floorMod(side,SIDES); Vec3 p=a.p().lerp(b.p(),t),n=a.n().lerp(b.n(),t).normalize(),s=a.side().lerp(b.side(),t).normalize();
  double radius=a.radius()*(1-t)+b.radius()*t,progress=(joint+t)/(count-1.0);
  double tip=1-.92*Math.pow(Math.max(0,(progress-.72)/.28),1.5);
  double left=LATERAL[k]*(.72+.08*Math.sin(joint*.9)); double depth=DEPTH[k]*(k==0?edge:.70);
  Vec3 vertex=p.add(n.scale(radius*tip*profile*left)).add(s.scale(radius*tip*profile*depth));
  return new ArtistTentacleRig.Corner(vertex,u,v);
 }
 static void emit(ArtistTentacleRig.Rig rig,ArtistTentacleRig.Sink sink){
  var bones=rig.bones();int count=bones.size();
  for(int j=0;j<count-1;j++){
   var a=bones.get(j);var b=bones.get(j+1);
   double[] part={0,.26,.70,1.};double[] profile={.66,.94,.79,.66};double[] ridge={.86,1.0,.90,.86};
   for(int f=0;f<3;f++)for(int k=0;k<SIDES;k++){
    // All UVs lie in opaque regions of the hand-painted source texture; alternating edges give distinct scales.
    float u0=(float)((72+(k%4)*10)/256.),u1=u0+9/256f;
    float v0=(float)((76+f*10)/256.),v1=v0+9/256f;
    var p=point(a,b,j,count,part[f],k,profile[f],ridge[f],u0,v0);
    var q=point(a,b,j,count,part[f],k+1,profile[f],ridge[f],u1,v0);
    var r=point(a,b,j,count,part[f+1],k+1,profile[f+1],ridge[f+1],u1,v1);
    var s=point(a,b,j,count,part[f+1],k,profile[f+1],ridge[f+1],u0,v1);
    sink.quad(p,q,r,s);
   }
  }
  var a=bones.get(count-2);var b=bones.getLast();var tip=new ArtistTentacleRig.Corner(b.p(),.45f,.37f);
  for(int k=0;k<SIDES;k++){
   var x=point(a,b,count-2,count,1,k,.66,.86,.37f,.37f);var y=point(a,b,count-2,count,1,k+1,.66,.86,.41f,.37f);sink.quad(x,y,tip,tip);
  }
 }
}
