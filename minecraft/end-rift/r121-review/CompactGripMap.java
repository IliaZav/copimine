package me.copimine.fabric.event;
import java.util.*;import net.minecraft.world.phys.Vec3;
/** Slot selection only; target, eligibility, range, hold, and damage are server-authoritative and unchanged. */
final class CompactGripMap{
 static List<Integer> key=List.of();static int[] assignment=new int[0];static double best;static int[] result;
 static List<ArenaFrame.Grip> assign(List<ArenaFrame.Grip> in){if(in.isEmpty()){key=List.of();return in;}var boss=RiftService.get().bossMob();if(boss==null||in.size()>4)return in;
 var ids=in.stream().map(ArenaFrame.Grip::carrier).toList();if(!ids.equals(key)){double a=Math.toRadians(boss.getYRot());double[][] v=new double[in.size()][3];
 for(int i=0;i<v.length;i++){Vec3 d=in.get(i).anchor().subtract(boss.position());v[i][0]= d.x*Math.cos(a)+d.z*Math.sin(a);v[i][1]=d.y;v[i][2]= -d.x*Math.sin(a)+d.z*Math.cos(a);}
 assignment=choose(v);key=ids;}
 var out=new ArrayList<ArenaFrame.Grip>();for(int i=0;i<in.size();i++){var g=in.get(i);out.add(new ArenaFrame.Grip(assignment[i],g.carrier(),g.target(),g.anchor(),g.stage(),g.elapsed()));}return out;}
 // At yaw 0 high left/right sockets face outward, lower sockets outward and back. Find global minimum over 24 possible assignments.
 static int[] choose(double[][] v){best=Double.POSITIVE_INFINITY;result=new int[v.length];solve(v,0,0,new int[v.length],0);return result;}
 static void solve(double[][] v,int i,int mask,int[] p,double score){if(i==v.length){if(score<best){best=score;result=p.clone();}return;}for(int k=0;k<4;k++)if((mask&(1<<k))==0){double h=Math.max(.1,Math.hypot(v[i][0],v[i][2])),side=(k%2==0?-1:1),f=k<2?.55:-.55;double ax=v[i][0]/h,az=v[i][2]/h;double s=score-(.83*ax*side+f*az)-Math.clamp(v[i][1]/8.,-1,1)*(k<2?.14:-.14);
 // Penalize crossings of projected arches between well-separated targets. Use distinct outgoing paths even when targets share one side.
 for(int j=0;j<i;j++){double x1=side*2.7,z1=f*2.5,x2=(p[j]%2==0?-1:1)*2.7,z2=(p[j]<2?.55:-.55)*2.5;if(cross(x1,z1,v[i][0],v[i][2],x2,z2,v[j][0],v[j][2]))s+=4;}
 p[i]=k;solve(v,i+1,mask|1<<k,p,s);}}
 static double orient(double ax,double az,double bx,double bz,double x,double z){return (bx-ax)*(z-az)-(bz-az)*(x-ax);}
 static boolean cross(double a,double b,double c,double d,double e,double f,double g,double h){return orient(a,b,c,d,e,f)*orient(a,b,c,d,g,h)<-.000001&&orient(e,f,g,h,a,b)*orient(e,f,g,h,c,d)<-.000001;}
}
