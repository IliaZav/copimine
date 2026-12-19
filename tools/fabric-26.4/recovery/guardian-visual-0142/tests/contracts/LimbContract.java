package me.copimine.client;
import net.minecraft.world.phys.Vec3;
public final class LimbContract{
  static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
  public static void main(String[] args) {
    for(int r=-3;r<42;r++)check(LastSealLimbMesh.phaseIV(r)==(r>=20&&r<=23),"role "+r);
    var grip=new Vec3(3.21,4.62,-2.16);
    for(int role=20;role<=23;role++)for(double growth:new double[]{.12,.51,1})
      for(double bend:new double[]{0,.39,1})for(double angle:new double[]{0,.8,2.1,3.8})for(double dist:new double[]{9,425,1200}){
      double dx=Math.cos(angle)*(role==20?9:1.3),dz=Math.sin(angle)*(role==20?9:1.3);
      var p=new LastSealLimbMesh.Input(role,growth,bend,dx,dz,role==20?6.4-5.73*bend:role==22?6.8:4.9,grip,113.7,dist);
      var rs=LastSealLimbMesh.rings(p);
      check(rs.length==1+LastSealLimbMesh.JOINTS*(dist<=324?4:dist<=1024?3:2),"six-section LOD");
      check(rs[0].center().equals(Vec3.ZERO)&&rs[rs.length-1].center().equals(LastSealLimbMesh.endpoint(p)),"root/authoritative endpoint");
      if(role==21&&growth==1)check(rs[rs.length-1].center().equals(grip),"grip displacement drift");
      if(role==22&&growth==1)check(rs[0].radius()>=1.10&&rs[rs.length-1].center().y>7.5,"taller/chunkier eruption");
      int[] n={0}; int id=role;
      LastSealLimbMesh.emit(p,(a,b,c,d,u,v,uu,vv,color)->{
        n[0]++;
        for(Vec3 x:new Vec3[]{a,b,c,d}){
          check(Double.isFinite(x.lengthSqr())&&x.y>=0,"finite above floor");
          if(id==20)check(x.horizontalDistance()<=9.00001,"sweep radially outside server sweep reach");
        }
        check(Math.abs(b.subtract(a).cross(c.subtract(a)).lengthSqr())>1e-14,"collapsed primary face");
        check(u>=0&&uu<=1&&v>0&&vv<1,"atlas UV");
        if(id==21&&n[0]<=((rs.length-1)/5)*(rs.length>=25?10:8))
          for(Vec3 x:new Vec3[]{a,b,c,d})check(x.horizontalDistance()<=.701&&x.y<=1.5501,"targetable collar overshoot");
      });
      check(n[0]<=250&&n[0]>=100,"LOD budget: "+n[0]);
      for(int i=1;i<rs.length;i++){
          check(Math.abs(rs[i].normal().dot(rs[i].tangent()))<1e-8,"frame orthogonal");
          check(rs[i].normal().dot(rs[i-1].normal())>-.01,"frame flips");
      }
    }
    check(LastSealLimbMesh.rings(new LastSealLimbMesh.Input(21,Double.NaN,0,0,0,1.55,grip,0,0)).length==0,"NaN");
    check(Math.abs(LastSealLimbMesh.filmWidth(.9)-1.152)<1e-9,"scene only width");
    System.out.println("IV_TENTACLE_GEOMETRY_PASS six=6 sweep_exact=true grip_exact=true floor=true collar=true lod_max=250");
  }
}
