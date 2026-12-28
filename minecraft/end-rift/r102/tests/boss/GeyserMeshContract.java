package me.copimine.client;
import java.util.*;
import me.copimine.fabric.GuardianGeyserFrame;
public final class GeyserMeshContract{
 static void require(boolean v,String s){if(!v)throw new AssertionError(s);}
 public static void main(String[] args){
  int tested=0,faces=0;
  for(double angle:new double[]{-5.2,-1.,-.01,0,.001,.02,.4,3.8,6.27})for(boolean major:new boolean[]{false,true})for(boolean low:new boolean[]{false,true})for(int seed:new int[]{0,14,-81,2026}){
   var v=new VolcanicGeyserMesh.Vent(new GuardianGeyserFrame.Cell(0,0,72,5,0,0),seed,13,1,1);
   var p=new GuardianGeyserMesh.P(101.5,72.,-77.5);var out=new ArrayList<GuardianGeyserMesh.Face>();
   VolcanicGeyserOverhaul.emitColumn(out,7500,v,p,5,angle,major,low);require(out.size()>=16,"missing heading "+angle);faces+=out.size();tested++;
   int sides=major?(low?6:8):(low?4:5), levels=major?(low?3:5):2;
   for(var f:out){require(!f.translucent()&&(f.color()>>>24)==255,"transparent geometry");require(f.tile()>=8&&f.tile()<=12,"invalid texture");require(f.normal().y()==f.normal().y(),"NaN face");}
   for(int i=0;i<sides;i++){var f=out.get(i);var n=f.normal();var c=f.center();require(n.x()*(c.x()-p.x())+n.z()*(c.z()-p.z())>0,"backfacing side");require(out.get(levels*sides+2*i).normal().y()>.3,"open/backwards top");}
   for(int cap=0;cap<70;cap++){var clipped=new ArrayList<GuardianGeyserMesh.Face>();VolcanicGeyserOverhaul.emitColumn(clipped,cap,v,p,4,angle,major,low);require(clipped.size()<=cap,"budget overflow");}
  }
  System.out.println("GEYSER_CONTRACT_PASS headings/form/LOD/seed="+tested+" opaque outward caps+sides validated; submittedFaces="+faces+" budgets0..69 each.");
 }
}
